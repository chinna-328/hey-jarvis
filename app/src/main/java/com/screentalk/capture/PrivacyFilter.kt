package com.screentalk.capture

/**
 * Keeps sensitive things away from the cloud AI: private apps (banking, UPI, password managers)
 * are never read, and codes and ID numbers in any text are replaced with [HIDDEN].
 */
object PrivacyFilter {
    const val HIDDEN = "[hidden]"

    /** Banking, payment, password and authenticator apps that are never read or sent. */
    val PRIVATE_APPS = setOf(
        "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "net.one97.paytm",
        "in.org.npci.upiapp", // BHIM
        "com.mobikwik_new",
        "com.dreamplug.androidapp", // CRED
        "in.amazon.mShop.android.shopping.pay",
        "com.sbi.lotusintouch", // YONO SBI
        "com.sbi.SBIFreedomPlus",
        "com.csam.icici.bank.imobile",
        "com.snapwork.hdfc",
        "com.hdfcbank.payzapp",
        "com.axis.mobile",
        "com.msf.kbank.mobile", // Kotak
        "com.fss.pnbpsp",
        "com.bankofbaroda.mconnect",
        "com.infrasofttech.indianbank",
        "com.canarabank.mobility",
        "com.x8bit.bitwarden",
        "com.lastpass.lpandroid",
        "com.agilebits.onepassword",
        "keepass2android.keepass2android",
        "com.dashlane",
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.authy.authy"
    )

    private val BANK_HINTS = listOf("bank", "banking", ".upi", "wallet", "authenticator", "password")

    /** True if [pkg] is a built-in private app, looks like a bank/wallet/password app, or is in [userApps]. */
    fun isPrivateApp(pkg: String, userApps: Set<String> = emptySet()): Boolean {
        if (pkg.isEmpty()) return false
        if (pkg in PRIVATE_APPS || pkg in userApps) return true
        val p = pkg.lowercase()
        return BANK_HINTS.any { p.contains(it) }
    }

    private const val OTP_WORDS = "otp|one[- ]time|verification|passcode|security code|login code|auth(?:entication)? code|pin|code"
    private val OTP_BEFORE = Regex("""(?i)\b($OTP_WORDS)\b([^\d\n]{0,25})(\d[\d ]{2,8}\d)""")
    private val OTP_AFTER = Regex(
        """(?i)\b(\d{4,8})\b(?=[^\d\n]{0,25}\b(?:is|as)\b[^\d\n]{0,25}\b(?:otp|code|pin|passcode)\b)"""
    )
    private val CVV = Regex("""(?i)\b(cvv|cvc|cvv2)\b(\W{0,5})(\d{3,4})\b""")
    private val DIGIT_RUN = Regex("""(?<![\d.,:/])\d(?:[ -]?\d){11,18}(?![\d.,:/])""")
    private val PAN = Regex("""\b[A-Z]{5}\d{4}[A-Z]\b""")
    private val UPI_ID = Regex("""(?<![\w.@-])[\w.-]{2,64}@[A-Za-z]{2,32}\b(?![.\w@-])""")

    /** [text] with OTPs, card numbers, CVVs, Aadhaar numbers, PANs and UPI IDs replaced by [HIDDEN]. */
    fun mask(text: String): String {
        var t = OTP_BEFORE.replace(text) { m -> m.groupValues[1] + m.groupValues[2] + HIDDEN }
        t = OTP_AFTER.replace(t, HIDDEN)
        t = CVV.replace(t) { m -> m.groupValues[1] + m.groupValues[2] + HIDDEN }
        t = DIGIT_RUN.replace(t) { m ->
            val digits = m.value.filter(Char::isDigit)
            val card = digits.length in CARD_LENGTHS && luhn(digits)
            val aadhaar = digits.length == AADHAAR_LENGTH && digits[0] in '2'..'9' && verhoeff(digits)
            if (card || aadhaar) HIDDEN else m.value
        }
        t = PAN.replace(t, HIDDEN)
        t = UPI_ID.replace(t, HIDDEN)
        return t
    }

    private val CARD_LENGTHS = 13..19
    private const val AADHAAR_LENGTH = 12
    private const val LUHN_MAX = 9
    private const val VERHOEFF_TABLE_SIZE = 10
    private const val VERHOEFF_PERM_ROWS = 8

    /** The card-number checksum. */
    fun luhn(digits: String): Boolean {
        var sum = 0
        digits.reversed().forEachIndexed { i, c ->
            var d = c - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > LUHN_MAX) d -= LUHN_MAX
            }
            sum += d
        }
        return sum % VERHOEFF_TABLE_SIZE == 0
    }

    // Verhoeff checksum tables (Aadhaar's check digit).
    private val D = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
        intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
        intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6),
        intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
        intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8),
        intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
        intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2),
        intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
        intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4),
        intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0)
    )
    private val P = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
        intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
        intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2),
        intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7),
        intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0),
        intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
        intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5),
        intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8)
    )

    fun verhoeff(digits: String): Boolean {
        var c = 0
        digits.reversed().forEachIndexed { i, ch -> c = D[c][P[i % VERHOEFF_PERM_ROWS][ch - '0']] }
        return c == 0
    }
}
