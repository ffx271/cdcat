package io.github.ffx271.cdcat.logic

/**
 * CD barcodes are UPC-A (12 digits, mostly US) or EAN-13 (13 digits, mostly UK/EU).
 * A UPC-A code is an EAN-13 code with a leading zero, so we store everything as 13 digits.
 */
object Barcodes {

    /** Returns the 13-digit canonical form, or null if this isn't a valid UPC-A/EAN-13 code. */
    fun canonical(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        val ean = when (digits.length) {
            12 -> "0$digits"
            13 -> digits
            else -> return null
        }
        return if (isValidEan13(ean)) ean else null
    }

    fun isValidEan13(code: String): Boolean {
        if (code.length != 13 || !code.all { it.isDigit() }) return false
        var sum = 0
        for (i in 0 until 12) {
            val d = code[i] - '0'
            sum += if (i % 2 == 0) d else d * 3
        }
        val check = (10 - sum % 10) % 10
        return check == code[12] - '0'
    }

    /** The forms a database might have stored this code under (13-digit and, if applicable, 12-digit). */
    fun variants(canonical: String): List<String> =
        if (canonical.length == 13 && canonical.startsWith("0")) listOf(canonical, canonical.drop(1))
        else listOf(canonical)

    /** True if two barcodes are the same code, ignoring leading zeros and non-digits. */
    fun same(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        val x = a.filter { it.isDigit() }.trimStart('0')
        val y = b.filter { it.isDigit() }.trimStart('0')
        return x.isNotEmpty() && x == y
    }

    /** Human-friendly display: show the 12-digit UPC form for US codes. */
    fun display(canonical: String): String =
        if (canonical.length == 13 && canonical.startsWith("0")) canonical.drop(1) else canonical
}
