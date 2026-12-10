package vn.zeeboard

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Mở màn hình cài đặt và từng trang con trên máy tính: bắt lỗi làm app không mở được. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsActivityTest {

    private fun texts(v: View, out: MutableList<TextView> = ArrayList()): List<TextView> {
        if (v is TextView) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    private fun clickTitle(root: View, title: String) {
        val tv = texts(root).first { it.text.toString() == title }
        var p: View? = tv
        while (p != null && !p.hasOnClickListeners()) p = p.parent as? View
        p!!.performClick()
    }

    @Test fun opensHomeAndEveryPage() {
        for (theme in listOf("system", "light", "dark")) {
            val ctrl = Robolectric.buildActivity(SettingsActivity::class.java)
            val act = ctrl.get()
            act.getSharedPreferences("zeeboard", 0).edit().putString("appTheme", theme).commit()
            ctrl.setup()
            val root = act.window.decorView
            assertTrue(texts(root).any { it.text.toString() == "Zeeboard" })
            val titles = listOf("Gõ tiếng Việt", "Độ chính xác và tự sửa", "Giao diện", "Kích thước và vị trí",
                "Rung và âm thanh", "Thao tác", "Emoji", "Sticker và GIF", "Bảng nhớ tạm", "Mẹo sử dụng",
                "Quyền riêng tư và giới thiệu")
            for (t in titles) {
                clickTitle(root, t)
                @Suppress("DEPRECATION") act.onBackPressed()
            }
            ctrl.pause().stop().destroy()
        }
    }

    /** bật bố cục Gboard: công tắc phím , . mờ đi, hiện bật, không đổi cài đặt đã lưu; tắt Gboard thì trở lại như cũ */
    @Test fun gboardLocksPunctSwitch() {
        val ctrl = Robolectric.buildActivity(SettingsActivity::class.java)
        val act = ctrl.get()
        val sp = act.getSharedPreferences("zeeboard", 0)
        sp.edit().putBoolean("punctKeys", false).putBoolean("gboardLayout", false).commit()
        ctrl.setup()
        val root = act.window.decorView
        clickTitle(root, "Giao diện")
        fun sw(label: String) = texts(root).filterIsInstance<android.widget.Switch>().first { it.text.toString() == label }
        val gb = sw("Bố cục phím: bật = Gboard, tắt = iOS")
        val punct = sw("Phím , . cạnh phím cách: bật = Gboard, tắt = iOS")
        org.junit.Assert.assertFalse(punct.isChecked); assertTrue(punct.isEnabled)
        gb.performClick()
        assertTrue(sp.getBoolean("gboardLayout", false))
        assertTrue(punct.isChecked); org.junit.Assert.assertFalse(punct.isEnabled)
        org.junit.Assert.assertFalse(sp.getBoolean("punctKeys", true))
        gb.performClick()
        org.junit.Assert.assertFalse(punct.isChecked); assertTrue(punct.isEnabled)
        ctrl.destroy()
    }

    /** chọn theme có sẵn, chọn Tự chọn rồi đổi màu phím, màu nền */
    @Test fun pickThemes() {
        val ctrl = Robolectric.buildActivity(SettingsActivity::class.java)
        val act = ctrl.get()
        val sp = act.getSharedPreferences("zeeboard", 0)
        ctrl.setup()
        val root = act.window.decorView
        clickTitle(root, "Giao diện")
        fun tapDesc(d: String) {
            val all = ArrayList<View>(); root.findViewsWithText(all, d, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
            all.first().performClick()
        }
        tapDesc("Xanh dương")
        org.junit.Assert.assertEquals("blue", sp.getString("kbTheme", ""))
        org.junit.Assert.assertFalse(texts(root).any { it.text.toString() == "Màu phím" })
        tapDesc("Tự chọn")
        org.junit.Assert.assertEquals("custom", sp.getString("kbTheme", ""))
        assertTrue(texts(root).any { it.text.toString() == "Màu phím" })
        tapDesc("#F06292")
        org.junit.Assert.assertEquals(0xFFF06292.toInt(), sp.getInt("themeKey", 0))
        tapDesc("Đen")
        org.junit.Assert.assertEquals("black", sp.getString("kbTheme", ""))
        ctrl.destroy()
    }

    /** ảnh nền: mở khung chỉnh, kéo ảnh, Huỷ thì không lưu, Xong thì lưu */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun cropEditorSavesOnlyOnDone() {
        val ctrl = Robolectric.buildActivity(SettingsActivity::class.java)
        val act = ctrl.get()
        val sp = act.getSharedPreferences("zeeboard", 0)
        val b = android.graphics.Bitmap.createBitmap(2000, 1500, android.graphics.Bitmap.Config.ARGB_8888)
        vn.zeeboard.ui.KbThemes.imageFile(act).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        sp.edit().putString("kbTheme", "custom").putBoolean("themeImage", true).commit()
        ctrl.setup()
        val root = act.window.decorView
        clickTitle(root, "Giao diện")
        clickTitle(root, "Chỉnh khung ảnh (kéo, phóng to, thu nhỏ)")
        fun dialogRoot() = act.cropDialog!!.window!!.decorView
        fun crop(): vn.zeeboard.ui.CropView {
            fun find(v: View): vn.zeeboard.ui.CropView? = if (v is vn.zeeboard.ui.CropView) v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) } else null
            val r = dialogRoot(); r.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY)); r.layout(0, 0, 1080, 2000)
            return find(r)!!
        }
        crop().zoomBy(2f); crop().pan(-200f, 0f)
        clickTitle(dialogRoot(), "Huỷ")
        org.junit.Assert.assertEquals(1f, sp.getFloat("themeCropZoom", 1f), 0.001f)
        clickTitle(root, "Chỉnh khung ảnh (kéo, phóng to, thu nhỏ)")
        crop().zoomBy(2f); crop().pan(-200f, 0f)
        clickTitle(dialogRoot(), "Xong")
        org.junit.Assert.assertEquals(2f, sp.getFloat("themeCropZoom", 1f), 0.001f)
        assertTrue(sp.getFloat("themeCropX", 0.5f) > 0.5f)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        org.junit.Assert.assertNull(act.cropDialog)
        // đang mở khung chỉnh thì màn hình bị đóng (xoay máy, thoát): khung đóng theo
        clickTitle(root, "Chỉnh khung ảnh (kéo, phóng to, thu nhỏ)")
        val open = act.cropDialog!!
        ctrl.pause().stop().destroy()
        assertTrue(!open.isShowing)
        org.junit.Assert.assertNull(act.cropDialog)
        vn.zeeboard.ui.KbThemes.removeImage(act)
    }
}
