package vn.zeeboard

/**
 * Nhận ra ô OTP / Smart OTP / mã PIN mà app khai báo là ô chữ thường: Android không báo cho bàn phím biết
 * đó là ô số, nên dựa vào chữ gợi ý trong ô. Ô khai báo đúng kiểu số thì không cần tới đây.
 */
object NumericField {
    // (?<!\p{L}) ... (?!\p{L}): đứng riêng thành từ, để "hotpot" không bị coi là "otp"
    private val PATTERN = Regex(
        "(?<!\\p{L})(?:" + listOf(
            "otp",
            "(?:mã|số|nhập|enter|your)\\s+pin", "pin\\s+(?:code|number)",
            "mã\\s+xác\\s+(?:thực|nhận|minh)",
            "(?:verification|security|one[- ]time)\\s+(?:code|password|passcode)", "passcode",
            "mật\\s+khẩu\\s+(?:dạng\\s+)?số", "mật\\s+khẩu\\s+(?:gồm\\s+)?\\d+\\s+(?:chữ\\s+)?số",
        ).joinToString("|") + ")(?!\\p{L})|\\d+\\s+chữ\\s+số|\\d+[- ]digits?|^\\s*pin\\s*$",
    )

    fun looksNumeric(hint: CharSequence?, fieldName: String?): Boolean =
        listOf(hint?.toString(), fieldName).any { s ->
            !s.isNullOrBlank() && PATTERN.containsMatchIn(
                java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).lowercase(),
            )
        }
}
