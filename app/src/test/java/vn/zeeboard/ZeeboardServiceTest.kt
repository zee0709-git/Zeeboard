package vn.zeeboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mở bàn phím với từng giao diện trên máy tính: bắt lỗi làm bàn phím không hiện. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZeeboardServiceTest {
    @Test fun keyboardStartsInEveryTheme() {
        for (theme in listOf("system", "light", "dark")) {
            val ctrl = Robolectric.buildService(ZeeboardService::class.java)
            val svc = ctrl.get()
            svc.getSharedPreferences("zeeboard", 0).edit().putString("kbTheme", theme).commit()
            ctrl.create()
            svc.onCreateInputView()
            val info = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
            svc.onStartInputView(info, false)
            svc.onFinishInputView(true)
            ctrl.destroy()
        }
    }

    /** máy tính bảng để ngang: bàn phím tự tách đôi, vẽ được, phím hai nửa không đè lên nhau */
    @Test @Config(qualifiers = "sw800dp-w1280dp-h800dp-land")
    fun tabletLandscapeSplits() {
        for (mode in listOf("auto", "on", "off")) {
            val ctrl = Robolectric.buildService(ZeeboardService::class.java)
            val svc = ctrl.get()
            svc.getSharedPreferences("zeeboard", 0).edit().putString("splitMode", mode).commit()
            ctrl.create()
            val v = svc.onCreateInputView()
            svc.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            val kv = findKeyboard(v)!!
            kv.measure(android.view.View.MeasureSpec.makeMeasureSpec(1280, android.view.View.MeasureSpec.EXACTLY), 0)
            kv.layout(0, 0, 1280, kv.measuredHeight)
            kv.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1280, kv.measuredHeight.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)))
            val f = vn.zeeboard.ui.KeyboardView::class.java.getDeclaredField("options").apply { isAccessible = true }
            val split = (f.get(kv) as vn.zeeboard.ui.KeyboardView.Options).split
            org.junit.Assert.assertEquals(mode, mode != "off", split)
            svc.onFinishInputView(true)
            ctrl.destroy()
        }
    }

    /** bố cục Gboard và iOS, tách đôi hay không: mọi trang vẽ được, phím cùng hàng không đè nhau, không lọt ra ngoài */
    @Test @Config(qualifiers = "sw800dp-w1280dp-h800dp-land")
    fun gboardLayoutDrawsEveryPage() {
        for (gb in listOf(true, false)) for (split in listOf("on", "off")) {
            val ctrl = Robolectric.buildService(ZeeboardService::class.java)
            val svc = ctrl.get()
            svc.getSharedPreferences("zeeboard", 0).edit().putString("splitMode", split).putBoolean("gboardLayout", gb).commit()
            ctrl.create()
            val v = svc.onCreateInputView()
            svc.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
            val kv = findKeyboard(v)!!
            for (page in listOf(vn.zeeboard.ui.Page.LETTERS, vn.zeeboard.ui.Page.NUMBERS, vn.zeeboard.ui.Page.SYMBOLS)) {
                kv.setPage(page)
                kv.measure(android.view.View.MeasureSpec.makeMeasureSpec(1280, android.view.View.MeasureSpec.EXACTLY), 0)
                kv.layout(0, 0, 1280, kv.measuredHeight)
                kv.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1280, kv.measuredHeight.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)))
                val keys = vn.zeeboard.ui.KeyboardView::class.java.getDeclaredField("keys").apply { isAccessible = true }.get(kv) as List<*>
                val want = vn.zeeboard.ui.KeyboardLayout.rows(page, true, "vi", false, gb).flatten().size
                org.junit.Assert.assertEquals("gb=$gb $split $page", want, keys.size)
                val rects = keys.map { k -> k!!.javaClass.getDeclaredField("draw").apply { isAccessible = true }.get(k) as android.graphics.RectF }
                for (r in rects) org.junit.Assert.assertTrue("gb=$gb $split $page $r", r.left >= 0f && r.right <= 1280f && r.width() > 0f)
                for (i in rects.indices) for (j in i + 1 until rects.size)
                    org.junit.Assert.assertFalse("gb=$gb $split $page ${rects[i]} ${rects[j]}", android.graphics.RectF.intersects(rects[i], rects[j]))
            }
            val opts = vn.zeeboard.ui.KeyboardView::class.java.getDeclaredField("options").apply { isAccessible = true }.get(kv) as vn.zeeboard.ui.KeyboardView.Options
            org.junit.Assert.assertEquals(gb, opts.gboardLayout)
            svc.onFinishInputView(true)
            ctrl.destroy()
        }
    }

    /** mọi theme (cả theme tự chọn có ảnh nền) mở được, vẽ được bàn phím chữ, bàn phím số và khung emoji */
    @Test fun everyThemeDraws() {
        val ids = listOf("system") + vn.zeeboard.ui.KbThemes.all().map { it.id } + listOf("custom", "custom-image")
        for (id in ids) {
            val ctrl = Robolectric.buildService(ZeeboardService::class.java)
            val svc = ctrl.get()
            val e = svc.getSharedPreferences("zeeboard", 0).edit().putString("kbTheme", id.removeSuffix("-image"))
            if (id == "custom-image") {
                val b = android.graphics.Bitmap.createBitmap(300, 200, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
                vn.zeeboard.ui.KbThemes.imageFile(svc).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                e.putBoolean("themeImage", true).putInt("themeDim", 30)
            }
            e.commit()
            ctrl.create()
            val v = svc.onCreateInputView()
            for (type in listOf(InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_NUMBER)) {
                svc.onStartInputView(EditorInfo().apply { inputType = type }, false)
                val kv = findKeyboard(v)!!
                kv.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY), 0)
                kv.layout(0, 0, 1080, kv.measuredHeight)
                kv.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1080, kv.measuredHeight.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)))
                val opts = vn.zeeboard.ui.KeyboardView::class.java.getDeclaredField("options").apply { isAccessible = true }.get(kv) as vn.zeeboard.ui.KeyboardView.Options
                if (id == "custom-image") org.junit.Assert.assertNotNull(id, opts.theme.image)
                else if (id != "system") org.junit.Assert.assertEquals(id, opts.theme.id)
            }
            svc.onEmoji()
            svc.onFinishInputView(true)
            ctrl.destroy()
            vn.zeeboard.ui.KbThemes.removeImage(svc)
        }
    }

    /** nút bánh răng mở khung chỉnh nhanh; bấm công tắc / đổi giao diện thì khung vẫn mở và cài đặt được lưu */
    @Test fun quickPanelChangesSettingsInPlace() {
        val ctrl = Robolectric.buildService(ZeeboardService::class.java)
        val svc = ctrl.get()
        ctrl.create()
        val root = svc.onCreateInputView() as android.view.ViewGroup
        svc.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
        svc.onSettings()
        fun quick() = (0 until root.childCount).map { root.getChildAt(it) }.filterIsInstance<vn.zeeboard.ui.QuickPanel>().singleOrNull()
        fun tap(label: String) {
            val all = ArrayList<android.view.View>()
            quick()!!.findViewsWithText(all, label, android.view.View.FIND_VIEWS_WITH_TEXT)
            all.first().performClick()
        }
        org.junit.Assert.assertNotNull(quick())
        val sp = svc.getSharedPreferences("zeeboard", 0)
        tap("Tiếng bấm")
        org.junit.Assert.assertTrue(sp.getBoolean("sound", false))
        org.junit.Assert.assertNotNull(quick())
        tap("Tối")
        org.junit.Assert.assertEquals("dark", sp.getString("kbTheme", ""))
        org.junit.Assert.assertNotNull(quick())
        tap("Bật")
        org.junit.Assert.assertEquals("on", sp.getString("splitMode", ""))
        tap("Xong")
        org.junit.Assert.assertNull(quick())
        ctrl.destroy()
    }

    @Test fun photoFromLibraryOpensStickerMaker() {
        val ctrl = Robolectric.buildService(ZeeboardService::class.java)
        val svc = ctrl.get()
        ctrl.create()
        val root = svc.onCreateInputView() as android.view.ViewGroup
        // ảnh vừa chọn từ Ảnh máy / Google Photos (đã chép vào thư mục tạm)
        val f = java.io.File(svc.cacheDir, "pick.png")
        val bmp = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888)
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        vn.zeeboard.sticker.StickerImportActivity.pendingMake = android.net.Uri.fromFile(f)
        // quay lại app chat: bàn phím hiện lên trên ô nhập của Messenger
        svc.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT; packageName = "com.facebook.orca" }, false)
        fun make() = (0 until root.childCount).map { root.getChildAt(it) }.filterIsInstance<vn.zeeboard.sticker.StickerMakePanel>().singleOrNull()
        org.junit.Assert.assertNotNull("khung tạo sticker phải mở", make())
        org.junit.Assert.assertNull(vn.zeeboard.sticker.StickerImportActivity.pendingMake)
        // app chat nạp lại ô nhập ngay sau đó: khung vẫn còn
        svc.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT; packageName = "com.facebook.orca" }, true)
        org.junit.Assert.assertNotNull("khung tạo sticker không bị đóng", make())
        ctrl.destroy()
    }

    private fun findKeyboard(v: android.view.View): vn.zeeboard.ui.KeyboardView? {
        if (v is vn.zeeboard.ui.KeyboardView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findKeyboard(v.getChildAt(i))?.let { return it }
        return null
    }
}
