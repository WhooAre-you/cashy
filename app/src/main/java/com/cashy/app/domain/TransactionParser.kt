package com.cashy.app.domain

import com.cashy.app.data.model.SmsDirection
import java.security.MessageDigest

data class ParsedMessage(
    val isFinancial: Boolean,
    val amount: Double? = null,
    val direction: SmsDirection = SmsDirection.UNKNOWN,
    val parsedBalance: Double? = null,
    val last4Digits: String = "",
    val counterparty: String = "",
    val referenceId: String = "",
    val isAtmWithdrawal: Boolean = false,
    val isBalanceInquiry: Boolean = false
)

object TransactionParser {

    private val knownSenders = listOf(
        "vf-cash", "vfcash", "vodafonecash", "vodafone cash",
        "etisalatcash", "etisalat cash", "etisalat-cash",
        "orangecash", "orange cash", "orange-cash",
        "wepay", "we-pay", "we pay",
        "banquemisr", "banque misr", "bm-alerts", "nbe", "alahly",
        "telda", "bdc", "banque du caire", "fawry", "fawrypay", "instapay",
        "cib", "qnb", "alexbank", "hsbc", "aaib"
    )

    private val ignoreKeywords = listOf(
        "otp", "كود", "رمز التحقق", "رمز التاكيد", "سري", "الرقم السري",
        "password", "verification", "باقه", "عرض", "اشترك", "ميجابايت",
        "ضريبه دمغه", "شحن خطك", "هديه الشحنه", "كوينز", "تويست", "twist",
        "دقائق", "وحدات", "فليكسات"
    )

    private val inKeywords = listOf(
        "استلام", "استلمت", "استقبال", "اضافه", "تم اضافه", "ايداع",
        "وارد", "حصلت", "الي حسابكم", "received", "credited", "added", "deposit", "incoming"
    )

    private val outKeywords = listOf(
        "خصم", "تم خصم", "سحب", "تحويل مبلغ", "تم تحويل", "تنفيذ تحويل",
        "من حسابكم", "دفع", "شراء", "صادر",
        "debited", "spent", "sent", "paid", "withdrawn", "purchase", "charged"
    )

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun normalizeArabicForMatch(input: String): String {
        return input.lowercase()
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
    }

    fun isKnownFinancialSender(sender: String): Boolean {
        val s = sender.lowercase()
        return knownSenders.any { s.contains(it) }
    }

    fun computeHash(sender: String, body: String, timestampMs: Long): String {
        val minuteBucket = timestampMs / 60_000L
        val raw = "${sender.lowercase().trim()}|${normalizeDigits(body).trim()}|$minuteBucket"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun parse(sender: String, rawBody: String): ParsedMessage {
        val text = normalizeDigits(rawBody)
        val norm = normalizeArabicForMatch(text)

        if (ignoreKeywords.any { norm.contains(it) }) {
            return ParsedMessage(isFinancial = false)
        }

        val amountRegex = Regex("""(\d[\d,]*(?:\.\d{1,2})?)\s*(?:ج\.?م|جم|جنيه|ج\b|egp|le|usd|\$)""", RegexOption.IGNORE_CASE)
        val prefixAmountRegex = Regex("""(?:مبلغ|بمبلغ|بقيمه|بقيمة|amount|egp|le|ج\.?م)\s*[:\-]?\s*(\d[\d,]*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

        val amountStr = amountRegex.find(text)?.groupValues?.get(1)
            ?: prefixAmountRegex.find(text)?.groupValues?.get(1)
        val amount = amountStr?.replace(",", "")?.toDoubleOrNull()

        val hasFinSender = isKnownFinancialSender(sender)
        val isIn = inKeywords.any { norm.contains(it) }
        val isOut = outKeywords.any { norm.contains(it) }

        val balanceRegex = Regex("""(?:رصيدك الحالي|رصيد محفظتك|الرصيد المتاح|المتاح الان|المتاح الآن|الرصيد|available balance|balance(?:\s+is)?)\s*[:\-]?\s*(?:egp|le|ج\.?م)?\s*(\d[\d,]*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        val parsedBalance = balanceRegex.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

        val hasBalanceText = norm.contains("رصيد") || norm.contains("balance") || norm.contains("استعلام")
        val hasTxVerb = inKeywords.any { norm.contains(it) } ||
            listOf("تم تحويل", "تنفيذ تحويل", "سحب", "شراء", "دفع", "charged", "spent", "sent", "withdrawn", "paid").any { norm.contains(it) }

        val isBalanceInquiry = hasFinSender && hasBalanceText && (norm.contains("استعلام") || !hasTxVerb) && parsedBalance != null

        if (amount == null || !hasFinSender || (!isIn && !isOut && !hasBalanceText)) {
            return ParsedMessage(isFinancial = false)
        }

        val direction = when {
            isBalanceInquiry -> SmsDirection.UNKNOWN
            isIn && !isOut -> SmsDirection.IN
            isOut && !isIn -> SmsDirection.OUT
            norm.contains("من رقم") || norm.contains("from ") || norm.contains("الي حسابكم") -> SmsDirection.IN
            norm.contains("من حسابكم") || norm.contains("الي ") || norm.contains("to ") || norm.contains("لدي ") -> SmsDirection.OUT
            else -> SmsDirection.UNKNOWN
        }

        val last4Regex = Regex("""(?:بطاقة|بطاقتك|كارت|حسابكم|حساب|card|\*{2,4}|xx)\s*(\d{4})\b""", RegexOption.IGNORE_CASE)
        val last4 = last4Regex.find(text)?.groupValues?.get(1) ?: ""

        val phoneRegex = Regex("""(?:من رقم|إلى رقم|الي رقم|إلى|الي|from|to)\s*(01\d{9})""", RegexOption.IGNORE_CASE)
        val bdcSenderRegex = Regex("""\bمن\s+([A-Za-z\u0600-\u06FF0-9@._\- ]{3,35}?)(?=\s+(?:في|يوم|رقم)\b|$)""")
        val merchantRegex = Regex("""(?:لدى|at)\s+([A-Za-z\u0600-\u06FF0-9@._\- ]{3,28})""")
        val counterparty = phoneRegex.find(text)?.groupValues?.get(1)
            ?: bdcSenderRegex.find(text)?.groupValues?.get(1)?.trim()
            ?: merchantRegex.find(text)?.groupValues?.get(1)?.trim()
            ?: ""

        val refRegex = Regex("""(?:رقم المعاملة|رقم العملية|رقم المرجع|مرجع|ref(?:erence)?)\s*[:#\-]?\s*([A-Za-z0-9\-]{5,20})""", RegexOption.IGNORE_CASE)
        val refId = refRegex.find(text)?.groupValues?.get(1) ?: ""

        val atmKeywords = listOf("سحب نقدي", "صراف", "ماكينه", "atm", "cash withdrawal")
        val isAtm = atmKeywords.any { norm.contains(it) }

        return ParsedMessage(
            isFinancial = true,
            amount = amount,
            direction = direction,
            parsedBalance = parsedBalance,
            last4Digits = last4,
            counterparty = counterparty,
            referenceId = refId,
            isAtmWithdrawal = isAtm,
            isBalanceInquiry = isBalanceInquiry
        )
    }
}
