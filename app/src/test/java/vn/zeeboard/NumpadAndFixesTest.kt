package vn.zeeboard

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vn.zeeboard.sticker.StickerImportActivity
import vn.zeeboard.ui.EmojiPanel
import vn.zeeboard.ui.KeyboardView
import vn.zeeboard.ui.Page

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NumpadAndFixesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** một ô nhập thật nối với bàn phím, báo vị trí con trỏ về như Android */
    private inner class Field(type: Int, prefill: String = "", hint: String? = null, action: Int = 0) {
        val ctrl: ServiceController<ZeeboardService> = Robolectric.buildService(ZeeboardService::class.java).create()
        val svc: ZeeboardService = ctrl.get()
        val root = svc.onCreateInputView() as ViewGroup
        val kv = root.getChildAt(0) as KeyboardView
        val et = EditText(app).apply { setText(prefill); setSelection(prefill.length) }
        val info = EditorInfo().apply { inputType = type; hintText = hint; imeOptions = action }
        private var last = prefill.length

        init {
            val ic = et.onCreateInputConnection(info)
            info.inputType = type; info.hintText = hint; info.imeOptions = action
            info.initialSelStart = prefill.length; info.initialSelEnd = prefill.length
            val ims = android.inputmethodservice.InputMethodService::class.java
            ims.getDeclaredField("mStartedInputConnection").apply { isAccessible = true }.set(svc, ic)
            ims.getDeclaredField("mInputEditorInfo").apply { isAccessible = true }.set(svc, info)
            svc.onStartInputView(info, false)
            kv.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), 0)
            kv.layout(0, 0, 1233, kv.measuredHeight)
        }

        fun sync() {
            val now = et.selectionStart
            val a = android.view.inputmethod.BaseInputConnection.getComposingSpanStart(et.text)
            val b = android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(et.text)
            svc.onUpdateSelection(last, last, now, now, a, b)
            last = now
        }

        fun letters(s: String) { for (c in s) { svc.onLetter(c, c.lowercaseChar(), 0f, 0f); sync() } }

        private fun touch(action: Int, vararg pts: Pair<Float, Float>) {
            val props = Array(pts.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(pts.size) { i -> MotionEvent.PointerCoords().apply { x = pts[i].first; y = pts[i].second; pressure = 1f; size = 1f } }
            val e = MotionEvent.obtain(0, 0, action, pts.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
            kv.onTouchEvent(e); e.recycle()
        }

        private val density = app.resources.displayMetrics.density
        /** tâm ô ở hàng r, cột c của lưới [cols] cột */
        fun at(r: Int, c: Float, cols: Int) = (1233f * (c + 0.5f) / cols) to ((42 + 54 * (r + 0.5f)) * density)
        fun tap(p: Pair<Float, Float>) { touch(MotionEvent.ACTION_DOWN, p); touch(MotionEvent.ACTION_UP, p); sync() }
        fun pad(r: Int, c: Int) = tap(at(r, c.toFloat(), 4))
        fun toolbar(xDp: Float) = tap(xDp * density to 20f * density)

        /** giữ phím p, bấm và nhả q, rồi mới nhả p */
        fun nested(p: Pair<Float, Float>, q: Pair<Float, Float>) {
            val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            touch(MotionEvent.ACTION_DOWN, p)
            touch(MotionEvent.ACTION_POINTER_DOWN or second, p, q)
            touch(MotionEvent.ACTION_POINTER_UP or second, p, q)
            touch(MotionEvent.ACTION_UP, p)
            sync()
        }

        fun shot(name: String) {
            val b = Bitmap.createBitmap(kv.width, kv.height, Bitmap.Config.ARGB_8888)
            kv.draw(Canvas(b))
            val f = java.io.File("build/shots/$name.png").apply { parentFile!!.mkdirs() }
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private val sp get() = app.getSharedPreferences("zeeboard", 0)
    private val text = InputType.TYPE_CLASS_TEXT
    private val number = InputType.TYPE_CLASS_NUMBER

    @Test fun numpadOpensForNumbersPinAndOtp() {
        assertEquals(Page.NUMPAD, Field(number).kv.page)
        assertEquals(Page.NUMPAD, Field(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD).kv.page)
        assertEquals(Page.NUMPAD, Field(InputType.TYPE_CLASS_PHONE).kv.page)
        assertEquals(Page.NUMPAD, Field(text, hint = "Nhập mã Smart OTP").kv.page)
        assertEquals(Page.NUMPAD, Field(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, hint = "Mã PIN").kv.page)
        assertEquals(Page.NUMBERS, Field(InputType.TYPE_CLASS_DATETIME).kv.page)
        assertEquals(Page.LETTERS, Field(text, hint = "Nhắn tin").kv.page)
        assertEquals(Page.LETTERS, Field(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, hint = "Mật khẩu").kv.page)
        assertEquals(Page.LETTERS, Field(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE, hint = "Gửi mã OTP").kv.page)
    }

    @Test fun hints() {
        for (s in listOf("OTP", "Smart OTP", "otp_input", "Nhập mã xác thực", "Mật khẩu 6 số", "Mật khẩu số", "Enter PIN", "PIN", "6-digit code", "Verification code"))
            assertTrue(s, NumericField.looksNumeric(s, null))
        for (s in listOf("hotpot", "Dung lượng pin", "Tìm trên Pinterest", "Mật khẩu", "Password", "Tên đăng nhập", "Mã giảm giá", ""))
            assertFalse(s, NumericField.looksNumeric(s, null))
        assertFalse(NumericField.looksNumeric(null, null))
    }

    @Test fun numpadTypesAndSwitches() {
        val f = Field(text, hint = "Mã OTP", action = EditorInfo.IME_ACTION_NEXT)
        f.pad(0, 0); f.pad(1, 1); f.pad(2, 2); f.pad(3, 1); f.pad(0, 3); f.pad(3, 0); f.pad(3, 2)
        assertEquals("1590-,.", f.et.text.toString())
        f.pad(2, 3)
        assertEquals("1590-,", f.et.text.toString())
        f.pad(1, 3) // cách: không được nhảy sang bàn chữ
        assertEquals("1590-, ", f.et.text.toString())
        assertEquals(Page.NUMPAD, f.kv.page)
        f.toolbar(139f)
        assertEquals(Page.LETTERS, f.kv.page)
        f.svc.onStartInputView(f.info, true) // app nạp lại ô: giữ trang đã chọn
        assertEquals(Page.LETTERS, f.kv.page)
        f.toolbar(139f)
        assertEquals(Page.NUMPAD, f.kv.page)
    }

    @Test fun screenshots() {
        Field(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD, action = EditorInfo.IME_ACTION_NEXT).shot("numpad_light")
        Field(InputType.TYPE_CLASS_PHONE, action = EditorInfo.IME_ACTION_DONE).shot("phone_light")
        Field(text).shot("letters_light")
        sp.edit().putString("kbTheme", "dark").commit()
        Field(number, action = EditorInfo.IME_ACTION_DONE).shot("numpad_dark")
    }

    @Test fun vniWorksThroughNumberPage() {
        sp.edit().putString("method", "vni").commit()
        val f = Field(text)
        f.letters("viet")
        f.kv.setPage(Page.NUMBERS)
        f.svc.onText("6"); f.sync()
        assertEquals(Page.LETTERS, f.kv.page)
        f.svc.onText("5"); f.sync()
        assertEquals("việt", f.et.text.toString())
        f.svc.onSpace(); f.sync()
        f.svc.onText("2"); f.svc.onText("5"); f.sync()
        assertEquals("việt 25", f.et.text.toString())
        // số không phải phím dấu vẫn là số
        val g = Field(text)
        g.letters("bcd"); g.svc.onText("1"); g.sync()
        assertEquals("bcd1", g.et.text.toString())
    }

    @Test fun deletingKeepsEmojiPanelOpen() {
        val family = "👨‍👩‍👧‍👦"
        val f = Field(text, prefill = "a😀$family")
        f.svc.onEmoji()
        fun open() = (0 until f.root.childCount).any { f.root.getChildAt(it) is EmojiPanel }
        f.svc.onDelete(); f.sync()
        assertEquals("a😀", f.et.text.toString())
        assertTrue(open())
        f.svc.onDelete(); f.sync()
        assertEquals("a", f.et.text.toString())
        assertTrue(open())
    }

    @Test fun changingLanguageMidTextKeepsFirstLetter() {
        val f = Field(text)
        f.letters("xin"); f.svc.onSpace(); f.sync()
        f.svc.javaClass.getDeclaredMethod("setLanguage", String::class.java).apply { isAccessible = true }.let { it.invoke(f.svc, "en"); it.invoke(f.svc, "vi") }
        f.letters("ddi")
        assertEquals("xin đi", f.et.text.toString())
    }

    @Test fun tappingInsideWordStartsNewWord() {
        val f = Field(text)
        f.letters("nam")
        f.et.setSelection(1); f.sync()
        f.letters("h")
        assertEquals("nham", f.et.text.toString())
    }

    @Test fun overlappedSpaceComesBeforeNextLetter() {
        val f = Field(text)
        f.letters("a")
        f.nested(f.at(3, 4.5f, 10), f.at(0, 0f, 10))
        assertEquals("a q", f.et.text.toString())
    }

    @Test fun clearingLearnedTouchesIsNotUndone() {
        sp.edit().putString("touch_portrait", "a,0.1,0.1,0.1,0.1,50").commit()
        val f = Field(text)
        f.kv.learn('a', f.at(1, 0.5f, 10).first, f.at(1, 0.5f, 10).second)
        vn.zeeboard.touch.TouchModel.clearAll(sp)
        f.svc.onFinishInputView(true)
        assertEquals(0, vn.zeeboard.touch.TouchModel.totalSamples(sp))
    }

    /** xoá 1 chữ rồi gõ phím bên cạnh: học lần chạm cũ là phím mới; xoá 2 chữ trở lên thì không học gì từ đó */
    @Test fun retypeAfterDeleteLearnsOnlySingleDelete() {
        fun tap(f: Field, c: Char, col: Float) { val (x, y) = f.at(2, col, 10); f.svc.onLetter(c, c, x, y); f.sync() }
        vn.zeeboard.touch.TouchModel.clearAll(sp)
        val one = Field(text)
        tap(one, 'x', 3f); tap(one, 'c', 4f)
        one.svc.onDelete(); one.sync()
        tap(one, 'v', 5f)
        assertEquals(1, one.kv.touchModel!!.samples())
        one.svc.onFinishInputView(true)

        vn.zeeboard.touch.TouchModel.clearAll(sp)
        val two = Field(text)
        tap(two, 'x', 3f); tap(two, 'c', 4f)
        two.svc.onDelete(); two.sync(); two.svc.onDelete(); two.sync()
        // phím gõ lại thay cho x, nằm cạnh c: trước đây bị học nhầm lần chạm c là v
        tap(two, 'v', 5f)
        assertEquals(0, two.kv.touchModel!!.samples())
        two.svc.onFinishInputView(true)
    }

    /** bấm ngẫu nhiên hàng nghìn phím (chữ, xoá, cách, dấu câu, di con trỏ, đổi ngôn ngữ...) qua bàn phím thật: không được crash, xoá hết phải về rỗng */
    /** gõ ngẫu nhiên xen mở/đóng khung emoji, clipboard, tìm emoji, sticker, đổi ngôn ngữ, đổi giao diện, xoay khung */
    @Test fun randomPanelsAndPrefsNeverCrash() {
        val themes = listOf("system", "light", "dark", "blue", "black", "custom")
        for (seed in 1..4) {
            sp.edit().putString("method", if (seed % 2 == 0) "vni" else "telex").putString("languages", "vi,en,zh").commit()
            val f = Field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
            val rnd = java.util.Random(seed * 17L)
            try {
                repeat(1200) {
                    when (rnd.nextInt(100)) {
                        in 0..49 -> { val c = "abcdeghiklmnopqrstuvwxyz"[rnd.nextInt(24)]; f.svc.onLetter(c, c, rnd.nextFloat() * 1233f, 300f) }
                        in 50..57 -> f.svc.onDelete()
                        in 58..63 -> f.svc.onSpace()
                        64 -> f.svc.onEmoji()
                        65 -> f.svc.onClipboard()
                        66 -> f.svc.onStickerShortcut()
                        67 -> f.svc.onSearchPick("😀")
                        68 -> f.svc.onSearchClose()
                        69 -> f.svc.onLanguageToggle()
                        70 -> f.svc.onCandidate(rnd.nextInt(4))
                        71 -> sp.edit().putString("kbTheme", themes[rnd.nextInt(themes.size)]).commit()
                        72 -> sp.edit().putBoolean("gboardLayout", rnd.nextBoolean()).commit()
                        73 -> sp.edit().putString("splitMode", if (rnd.nextBoolean()) "on" else "off").commit()
                        74 -> { f.svc.onFinishInputView(false); f.svc.onStartInputView(f.info, rnd.nextBoolean()) }
                        75 -> f.svc.onCursorMove(rnd.nextInt(7) - 3, rnd.nextInt(3) - 1)
                        76 -> f.svc.onEnter()
                        77 -> f.svc.onText(listOf(".", "😀", "👍🏽", "ok ", "\n")[rnd.nextInt(5)])
                        78 -> f.svc.onDeleteWord()
                        79 -> { val n = f.et.text.length; if (n > 0) f.et.setSelection(rnd.nextInt(n + 1), rnd.nextInt(n + 1).coerceAtLeast(0).let { minOf(it, n) }) }
                        80 -> f.svc.onSuggestion()
                        else -> f.letters(listOf("tieengs", "vieejt", "masterise", "nihao", "ok")[rnd.nextInt(5)])
                    }
                    f.sync()
                    shadowOf(android.os.Looper.getMainLooper()).idle()
                    // bàn phím vẽ được ở mọi trạng thái
                    if (rnd.nextInt(20) == 0) {
                        f.kv.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), 0)
                        f.kv.layout(0, 0, 1233, f.kv.measuredHeight)
                        f.kv.draw(Canvas(Bitmap.createBitmap(1233, maxOf(1, f.kv.measuredHeight), Bitmap.Config.ARGB_8888)))
                    }
                }
            } finally { f.svc.onFinishInputView(true); f.ctrl.destroy() }
        }
    }

    /** đang cân chỉnh bàn phím: chạm ô chat (có hoặc không dời con trỏ) thì thoát, giữ cỡ đã chỉnh; gõ lại được ngay */
    @Test fun tapFieldLeavesResize() {
        val f = Field(InputType.TYPE_CLASS_TEXT, prefill = "abc")
        f.kv.startResize()
        assertTrue(f.kv.resizeMode)
        f.sync() // app báo lại đúng vị trí cũ: chưa thoát
        assertTrue(f.kv.resizeMode)
        f.kv.options.heightPct = 110
        @Suppress("DEPRECATION") f.svc.onViewClicked(false)
        assertFalse(f.kv.resizeMode)
        assertEquals(110, Prefs(app).heightPercent)
        f.kv.startResize()
        f.et.setSelection(1); f.sync()
        assertFalse(f.kv.resizeMode)
        f.letters("d")
        assertEquals("adbc", f.et.text.toString())
        f.svc.onFinishInputView(true); f.ctrl.destroy()
    }

    @Test fun randomTypingNeverCrashes() {
        for (method in listOf("telex", "vni")) for (seed in 1..6) {
            sp.edit().putString("method", method).putString("languages", "vi,en").commit()
            val f = Field(text)
            val rnd = java.util.Random(seed * 31L + method.length)
            val keys = "abcdefghijklmnopqrstuvwxyzaaeeoouuwwddssffrrjjxx0123456789"
            val words = listOf("tiếng", "việt", "test", "masterise", "đóooo", "chưaaaa", "off", "ok")
            try {
                repeat(1500) {
                    when (rnd.nextInt(100)) {
                        in 0..59 -> { val c = keys[rnd.nextInt(keys.length)]; val up = rnd.nextInt(12) == 0
                            f.svc.onLetter(if (up) c.uppercaseChar() else c, c, rnd.nextFloat() * 1233f, 300f + rnd.nextFloat() * 300f) }
                        in 60..69 -> f.svc.onDelete()
                        in 70..77 -> f.svc.onSpace()
                        78 -> f.svc.onDeleteWord()
                        79 -> f.svc.onEnter()
                        in 80..83 -> f.svc.onText(listOf(".", ",", "?", "!", "'", "😀")[rnd.nextInt(6)])
                        in 84..86 -> f.svc.onCursorMove(rnd.nextInt(5) - 2, 0)
                        87 -> f.svc.onShiftManual()
                        88 -> f.svc.onSuggestion()
                        89 -> f.svc.onLanguageToggle()
                        90 -> { val n = f.et.text.length; if (n > 0) f.et.setSelection(rnd.nextInt(n + 1)) }
                        else -> f.letters(words[rnd.nextInt(words.size)])
                    }
                    f.sync()
                }
                f.et.setSelection(f.et.text.length); f.sync()
                repeat(f.et.text.length + 50) { f.svc.onDelete(); f.sync() }
                assertEquals("$method/$seed", "", f.et.text.toString())
            } finally { f.svc.onFinishInputView(true) }
        }
    }

    // ---------------- chọn ảnh từ bong bóng chat ----------------
    private fun panelOf(f: Field) = (0 until f.root.childCount).map { f.root.getChildAt(it) }.firstOrNull { it !is KeyboardView }
    private fun editor(pkg: String, type: Int) = EditorInfo().apply { packageName = pkg; inputType = type; initialSelStart = 0; initialSelEnd = 0 }

    @Test fun pickedPhotoWaitsForTheChatItCameFrom() {
        val f = Field(text)
        try {
            StickerImportActivity.returnTo = "com.facebook.orca"
            StickerImportActivity.pendingMake = android.net.Uri.parse("content://test/1")
            // về màn hình chính: không có ô chữ, không được mở khung tạo sticker
            f.svc.onStartInputView(editor("com.android.launcher", InputType.TYPE_NULL), false)
            assertEquals(null, panelOf(f))
            // ô tìm kiếm của app khác cũng không
            f.svc.onStartInputView(editor("com.android.launcher", text), false)
            assertEquals(null, panelOf(f))
            assertNotNull(StickerImportActivity.pendingMake)
            // mở lại bong bóng, chạm ô chat
            f.svc.onStartInputView(editor("com.facebook.orca", text), false)
            assertTrue(panelOf(f) is vn.zeeboard.sticker.StickerMakePanel)
            assertEquals(null, StickerImportActivity.pendingMake)
        } finally { StickerImportActivity.pendingMake = null; StickerImportActivity.returnTo = null }
    }

    private fun button(v: View, label: String): View? = when {
        v is android.widget.TextView && v.text.toString() == label -> v
        v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { button(v.getChildAt(it), label) }
        else -> null
    }

    @Test fun deviceLibraryOpensInsideKeyboard() {
        shadowOf(app).grantPermissions(*vn.zeeboard.sticker.RecentPhotos.permissions())
        val f = Field(text)
        f.svc.javaClass.getDeclaredMethod("showPhotoPick").apply { isAccessible = true }.invoke(f.svc)
        val p = panelOf(f)!!
        val normal = p.layoutParams.height
        button(p, "Ảnh máy")!!.performClick()
        assertTrue(p.layoutParams.height > normal * 2)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        button(p, "‹ Thu gọn")!!.performClick()
        assertEquals(normal, p.layoutParams.height)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        assertEquals(null, button(p, "Mở app Ảnh"))
    }

    // ---------------- thư viện ảnh ----------------
    private fun install(pkg: String, intent: Intent, system: Boolean) {
        @Suppress("DEPRECATION")
        shadowOf(app.packageManager).addResolveInfoForIntent(intent, ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg; name = "$pkg.Main"; exported = true
                applicationInfo = ApplicationInfo().apply { packageName = pkg; flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0 }
            }
        })
    }

    private val pickImage get() = Intent(Intent.ACTION_PICK)
        .setDataAndType(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")

    private fun open(source: String): Intent {
        val a = Robolectric.buildActivity(StickerImportActivity::class.java,
            Intent(app, StickerImportActivity::class.java).putExtra(StickerImportActivity.EXTRA_FROM_KEYBOARD, true)
                .putExtra(StickerImportActivity.EXTRA_SOURCE, source)).create().get()
        return shadowOf(a).nextStartedActivityForResult.intent.also { assertNotNull(it) }
    }

    @Test fun deviceGalleryNeverOpensGooglePhotos() {
        install(StickerImportActivity.GPHOTOS_PKG, pickImage, true)
        install("com.example.editor", pickImage, false)
        install("com.coloros.gallery3d", pickImage, true)
        assertEquals("com.coloros.gallery3d", open(StickerImportActivity.SOURCE_GALLERY).component?.packageName)
        assertEquals(StickerImportActivity.GPHOTOS_PKG, open(StickerImportActivity.SOURCE_GPHOTOS).`package`)
    }

    @Test fun withoutGalleryAppOpensLocalImages() {
        install(StickerImportActivity.GPHOTOS_PKG, pickImage, true)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, open(StickerImportActivity.SOURCE_GALLERY).action)
    }
}
