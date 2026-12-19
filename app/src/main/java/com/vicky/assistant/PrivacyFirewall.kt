package com.vicky.assistant

object PrivacyFirewall {
    private val rules = listOf(
        "AADHAAR" to Regex("(?<!\\d)\\d{4}\\s?\\d{4}\\s?\\d{4}(?!\\d)"),
        "PAN" to Regex("\\b[A-Z]{5}[0-9]{4}[A-Z]\\b"),
        "EMAIL" to Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
        "PHONE" to Regex("(?<!\\d)(?:\\+91[\\s-]?|0)?[6-9]\\d{9}(?!\\d)"),
        "ACCOUNT" to Regex("(?<!\\d)\\d{9,18}(?!\\d)")
    )

    fun mask(text: String): String {
        var out = text
        for ((label, re) in rules) out = re.replace(out, "[$label]")
        return out
    }
}
