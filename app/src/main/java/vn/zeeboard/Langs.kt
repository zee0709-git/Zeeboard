package vn.zeeboard

/** Các ngôn ngữ soạn thảo của bàn phím. */
object Langs {
    val ALL = listOf("vi", "en", "zh", "de", "fr")

    fun name(code: String) = when (code) {
        "vi" -> "Tiếng Việt"; "en" -> "English"; "de" -> "Deutsch"; "fr" -> "Français"; "zh" -> "中文"; else -> code
    }

    fun short(code: String) = if (code == "zh") "中" else code.uppercase()

    /** mô tả ngắn trong trang cài đặt */
    fun hint(code: String) = when (code) {
        "vi" -> "Telex / VNI"
        "en" -> "QWERTY"
        "de" -> "QWERTZ, có ü ö ä, giữ s ra ß"
        "fr" -> "AZERTY, giữ e ra é è ê, giữ c ra ç"
        "zh" -> "Tiếng Trung: gõ pinyin, chọn chữ Hán giản thể"
        else -> ""
    }
}
