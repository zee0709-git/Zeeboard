package vn.zeeboard

import android.content.Context
import android.content.SharedPreferences

/** Toàn bộ tuỳ chọn, đọc lại mỗi lần bàn phím hiện ra nên đổi là có hiệu lực ngay. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("zeeboard", Context.MODE_PRIVATE)

    data class Toggle(val key: String, val label: String, val group: String, val def: Boolean, val available: Boolean = true)

    companion object {
        const val FAST_MIN = 80
        const val FAST_MAX = 600
        val TOGGLES = listOf(
            Toggle("suggestBar", "Hiện cách viết còn lại trên thanh công cụ khi đang gõ", "Gõ tiếng Việt", false),
            Toggle("bubble", "Bong bóng phím khi bấm", "Giao diện", true),
            Toggle("keyShadow", "Viền bóng dưới phím", "Giao diện", true),
            Toggle("animations", "Hiệu ứng chuyển động", "Giao diện", true),
            Toggle("gboardLayout", "Bố cục phím: bật = Gboard, tắt = iOS", "Giao diện", false),
            Toggle("punctKeys", "Phím , . cạnh phím cách: bật = Gboard, tắt = iOS", "Giao diện", true),
            Toggle("vibrate", "Rung khi bấm", "Phản hồi", true),
            Toggle("sound", "Tiếng bấm phím", "Phản hồi", false),
            Toggle("longPress", "Giữ lâu để chọn â, ă, ơ, ư và dấu", "Thao tác", true),
            Toggle("capsLock", "Bấm đúp shift để khoá viết hoa", "Thao tác", true),
            Toggle("autoCap", "Tự viết hoa đầu câu", "Thao tác", true),
            Toggle("doubleSpace", "Bấm cách 2 lần ra dấu chấm", "Thao tác", true),
            Toggle("spaceCursor", "Giữ phím cách để di con trỏ", "Thao tác", true),
            Toggle("autoReturn", "Tự quay về bàn chữ sau khi bấm cách", "Thao tác", true),
            Toggle("smartTouch", "Nhận phím thông minh (phóng vùng chạm)", "Độ chính xác", true),
            Toggle("learnTouch", "Học cách chạm theo tay người dùng", "Độ chính xác", true),
            Toggle("autocorrect", "Tự sửa từ gõ nhầm khi bấm cách", "Độ chính xác", true),
            Toggle("clipboard", "Lịch sử clipboard", "Tiện ích", true),
            Toggle("emojiSearch", "Tìm emoji bằng tiếng Việt và xem tên emoji", "Tiện ích", true),
            Toggle("stickers", "Sticker (nút Sticker trong khung emoji)", "Tiện ích", true),
            Toggle("stickerBtn", "Nút sticker nhanh trên thanh công cụ", "Tiện ích", true),
            Toggle("stickerQuick", "Tạo sticker nhanh: chọn ảnh là lưu luôn theo kiểu mặc định", "Tiện ích", false),
        )
    }

    /** danh sách từ (chữ thường) người dùng đã chọn, cách nhau bằng dấu cách, mới nhất trước */
    fun words(key: String): MutableSet<String> =
        (sp.getString(key, "") ?: "").split(' ').filter { it.isNotEmpty() }.toCollection(LinkedHashSet())

    fun addWord(key: String, w: String, removeFrom: String? = null) {
        val list = words(key).filter { it != w }.toMutableList()
        list.add(0, w)
        val e = sp.edit().putString(key, list.take(500).joinToString(" "))
        if (removeFrom != null) e.putString(removeFrom, words(removeFrom).filter { it != w }.joinToString(" "))
        e.apply()
    }

    fun on(key: String): Boolean {
        val t = TOGGLES.firstOrNull { it.key == key } ?: return false
        if (!t.available) return false
        return sp.getBoolean(key, t.def)
    }

    fun set(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()

    /** công tắc bị khoá ở trạng thái bật: bố cục Gboard luôn có phím , . nên công tắc này mờ đi và hiện bật */
    fun forcedOn(key: String): Boolean = key == "punctKeys" && on("gboardLayout")

    /** "telex" | "vni" */
    var method: String
        get() = sp.getString("method", "telex") ?: "telex"
        set(v) = sp.edit().putString("method", v).apply()

    /** true: hoà, thuỷ; false: hòa, thủy */
    var newToneStyle: Boolean
        get() = sp.getBoolean("newToneStyle", false)
        set(v) = sp.edit().putBoolean("newToneStyle", v).apply()

    /** "vi" | "en" */
    var language: String
        get() = (sp.getString("language", "vi") ?: "vi").let { if (it in Langs.ALL) it else "vi" }
        set(v) = sp.edit().putString("language", v).apply()

    /** các ngôn ngữ người dùng chọn dùng (thứ tự theo Langs.ALL) */
    var languages: List<String>
        get() = (sp.getString("languages", "vi,en") ?: "vi,en").split(',').filter { it in Langs.ALL }.ifEmpty { listOf("vi") }
        set(v) = sp.edit().putString("languages", v.joinToString(",")).apply()

    /** chiều cao phím, % so với mặc định (70..140) */
    var heightPercent: Int
        get() = sp.getInt("heightPercent", 100)
        set(v) = sp.edit().putInt("heightPercent", v).apply()

    /** độ rộng vùng phím, % màn hình (60..100) */
    var widthPercent: Int
        get() = sp.getInt("widthPercent", 100)
        set(v) = sp.edit().putInt("widthPercent", v).apply()

    /** vị trí ngang khi thu hẹp: -100 sát trái, 0 giữa, 100 sát phải */
    var shiftPercent: Int
        get() = sp.getInt("shiftPercent", 0)
        set(v) = sp.edit().putInt("shiftPercent", v).apply()

    /** các cài đặt mà khi đổi thì bàn phím đang mở phải áp dụng ngay */
    val liveKeys: Set<String> get() = TOGGLES.map { it.key }.toSet() + setOf(
        "method", "newToneStyle", "language", "heightPercent", "bottomPadDp", "widthPercent", "shiftPercent", "vibrateLevel",
        "emojiLevel", "kbTheme", "themeBg", "themeKey", "themeImage", "themeDim", "themeStamp", "themeCropX", "themeCropY", "themeCropZoom", "splitMode", "shortcuts", "languages", "fastMs",
    )

    /** tách đôi bàn phím: "auto" (máy tính bảng để ngang) | "on" | "off" */
    var splitMode: String
        get() = sp.getString("splitMode", "auto") ?: "auto"
        set(v) = sp.edit().putString("splitMode", v).apply()

    /** giao diện màn hình cài đặt: "system" | "light" | "dark" */
    var appTheme: String
        get() = sp.getString("appTheme", "system") ?: "system"
        set(v) = sp.edit().putString("appTheme", v).apply()

    /** giao diện bàn phím: "system" | "light" | "dark" | id theme có sẵn (KbThemes.PRESETS) | "custom" */
    var kbTheme: String
        get() = sp.getString("kbTheme", "system") ?: "system"
        set(v) = sp.edit().putString("kbTheme", v).apply()

    /** theme tự chọn: màu nền, màu phím, có dùng ảnh nền không (ảnh lưu trong app), độ làm tối ảnh 0..80 % */
    var themeBg: Int
        get() = sp.getInt("themeBg", 0xFF1C1C1E.toInt())
        set(v) = sp.edit().putInt("themeBg", v).apply()
    var themeKey: Int
        get() = sp.getInt("themeKey", 0xFF3A3A3C.toInt())
        set(v) = sp.edit().putInt("themeKey", v).apply()
    var themeImage: Boolean
        get() = sp.getBoolean("themeImage", false)
        set(v) = sp.edit().putBoolean("themeImage", v).apply()
    var themeDim: Int
        get() = sp.getInt("themeDim", 20)
        set(v) = sp.edit().putInt("themeDim", v).apply()

    /** khung cắt ảnh nền (xem vn.zeeboard.ui.BgCrop) */
    var themeCrop: vn.zeeboard.ui.BgCrop
        get() = vn.zeeboard.ui.BgCrop(sp.getFloat("themeCropX", 0.5f), sp.getFloat("themeCropY", 0.5f), sp.getFloat("themeCropZoom", 1f))
        set(v) = sp.edit().putFloat("themeCropX", v.cx).putFloat("themeCropY", v.cy).putFloat("themeCropZoom", v.zoom).apply()

    /** tỉ lệ rộng / cao của bàn phím đứng, bàn phím tự ghi lại khi hiện ra */
    val kbAspect: Float get() = sp.getFloat("kbAspect", vn.zeeboard.ui.KbThemes.DEFAULT_ASPECT)

    /** đẩy bàn phím lên cao, dp (0..160) */
    var bottomPadDp: Int
        get() = sp.getInt("bottomPadDp", 0)
        set(v) = sp.edit().putInt("bottomPadDp", v).apply()

    /** mức tương thích emoji với máy người nhận: 131 rộng nhất, 151 iOS 18 / Android 15, 160 mới nhất */
    var emojiLevel: Int
        get() = sp.getInt("emojiLevel", vn.zeeboard.ui.EmojiCompat.LATEST)
        set(v) = sp.edit().putInt("emojiLevel", v).apply()

    /** màu da emoji: 0 mặc định (vàng), 1..5 sáng -> tối */
    var skinTone: Int
        get() = sp.getInt("skinTone", 0)
        set(v) = sp.edit().putInt("skinTone", v).apply()

    /** kiểu sticker mặc định khi tạo: "original" | "outline" | "full" */
    var stickerStyle: String
        get() = sp.getString("stickerStyle", "outline") ?: "outline"
        set(v) = sp.edit().putString("stickerStyle", v).apply()

    /** 0 nhẹ, 1 vừa, 2 mạnh */
    var vibrateLevel: Int
        get() = sp.getInt("vibrateLevel", 0)
        set(v) = sp.edit().putInt("vibrateLevel", v).apply()

    /** gõ tắt "chỉ khi gõ nhanh": các phím cách nhau tối đa bấy nhiêu ms */
    var fastMs: Int
        get() = sp.getInt("fastMs", vn.zeeboard.engine.Shortcuts.FAST_MS.toInt()).coerceIn(FAST_MIN, FAST_MAX)
        set(v) = sp.edit().putInt("fastMs", v.coerceIn(FAST_MIN, FAST_MAX)).apply()
}
