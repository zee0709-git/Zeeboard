package vn.zeeboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Android 8.0 / 8.1 / 9 (minSdk 26): mở cài đặt, mở bàn phím, tạo ảnh sticker từ ảnh không cần API mới */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 27, 28])
class OldAndroidTest {
    @Test fun opensOnOldAndroid() {
        val ctrl = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        ctrl.destroy()
        val s = Robolectric.buildService(ZeeboardService::class.java).create()
        val svc = s.get()
        svc.onCreateInputView()
        svc.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false)
        svc.onFinishInputView(true)
        s.destroy()
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [26, 27, 28, 34])
    fun decodesPhotoForSticker() {
        val app = RuntimeEnvironment.getApplication()
        val f = java.io.File(app.cacheDir, "in.png")
        val b = android.graphics.Bitmap.createBitmap(3000, 2000, android.graphics.Bitmap.Config.ARGB_8888)
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        assertNotNull(vn.zeeboard.sticker.StickerStore.decodeToCache(app, android.net.Uri.fromFile(f), 512))
    }
}
