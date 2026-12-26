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
    val isAtmWithdrawal: Boolean = false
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
        "otp", "كود", "رمز التحقق", "رمز التأكيد", "سري", "الرقم السري",
        "password", "verification", "باقة", "عرض", "اشترك", "ميجابايت",
        "ضريبة دمغة", "شحن خطك", "هدية الشحنة", "كوينز", "تويست", "twist",
        "دقائق", "وحدات", "فليكسات"
    )

    private val inKeywords = listOf(
        "استلام", "استلمت", "إضافة", "تم اضافة", "تم إضافة", "إيداع", "ايداع",
        "وارد", "حصلت", "received", "credited", "added", "deposit", "incoming"
    )

    private val outKeywords = listOf(
        "خصم", "تم خصم", "سحب", "تحويل مبلغ", "تم تحويل", "دفع", "شراء",
        "صادر", "debited", "spent", "sent", "paid", "withdrawn", "purchase", "charged"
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
        val lower = text.lowercase()

        if (ignoreKeywords.any { lower.contains(it) }) {
            return ParsedMessage(isFinancial = false)
        }

        val amountRegex = Regex("""(\d[\d,]*(?:\.\d{1,2})?)\s*(?:ج\.?م|جم|جنيه|ج\b|egp|usd|\$)""", RegexOption.IGNORE_CASE)
        val fallbackAmountRegex = Regex("""(?:مبلغ|بقيمة|amount|egp)\s*[:\-]?\s*(\d[\d,]*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

        val amountStr = amountRegex.find(text)?.groupValues?.get(1)
            ?: fallbackAmountRegex.find(text)?.groupValues?.get(1)
        val amount = amountStr?.replace(",", "")?.toDoubleOrNull()

        val hasFinSender = isKnownFinancialSender(sender)
        val isIn = inKeywords.any { lower.contains(it) }
        val isOut = outKeywords.any { lower.contains(it) }

        if (amount == null || !hasFinSender || (!isIn && !isOut && !lower.contains("رصيد"))) {
            return ParsedMessage(isFinancial = false)
        }

        val direction = when {
            isIn && !isOut -> SmsDirection.IN
            isOut && !isIn -> SmsDirection.OUT
            lower.contains("من رقم") || lower.contains("from ") -> SmsDirection.IN
            lower.contains("إلى ") || lower.contains("الي ") || lower.contains("to ") || lower.contains("لدى ") -> SmsDirection.OUT
            else -> SmsDirection.UNKNOWN
        }

        val balanceRegex = Regex("""(?:رصيدك الحالي|الرصيد المتاح|المتاح الآن|الرصيد|balance(?:\s+is)?)\s*[:\-]?\s*(\d[\d,]*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        val parsedBalance = balanceRegex.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

        val last4Regex = Regex("""(?:بطاقة|بطاقتك|كارت|card|\*{2,4}|xx)\s*(\d{4})\b""", RegexOption.IGNORE_CASE)
        val last4 = last4Regex.find(text)?.groupValues?.get(1) ?: ""

        val phoneRegex = Regex("""(?:من رقم|إلى رقم|الي رقم|إلى|الي|from|to)\s*(01\d{9})""", RegexOption.IGNORE_CASE)
        val merchantRegex = Regex("""(?:لدى|من|at|from)\s+([A-Za-z\u0600-\u06FF0-9@._\- ]{3,28})""")
        val counterparty = phoneRegex.find(text)?.groupValues?.get(1)
            ?: merchantRegex.find(text)?.groupValues?.get(1)?.trim()
            ?: ""

        val refRegex = Regex("""(?:رقم العملية|رقم المرجع|مرجع|ref(?:erence)?)\s*[:#\-]?\s*([A-Za-z0-9\-]{5,20})""", RegexOption.IGNORE_CASE)
        val refId = refRegex.find(text)?.groupValues?.get(1) ?: ""

        val atmKeywords = listOf("سحب نقدي", "صراف", "ماكينة", "atm", "cash withdrawal")
        val isAtm = atmKeywords.any { lower.contains(it) }

        return ParsedMessage(
            isFinancial = true,
            amount = amount,
            direction = direction,
            parsedBalance = parsedBalance,
            last4Digits = last4,
            counterparty = counterparty,
            referenceId = refId,
            isAtmWithdrawal = isAtm
        )
    }
}
