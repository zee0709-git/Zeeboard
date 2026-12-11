package vn.zeeboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputContentInfo
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vn.zeeboard.sticker.StickerProvider
import vn.zeeboard.sticker.StickerStore

/** Gửi ảnh đã sao chép từ khung clipboard. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClipImageTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val src = Uri.parse("content://other.app/img/1")
    private val sent = ArrayList<InputContentInfo>()

    private fun copyImage() {
        val f = java.io.File(app.cacheDir, "src.png")
        f.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        shadowOf(app.contentResolver).registerInputStreamSupplier(src) { f.inputStream() }
        app.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData(ClipDescription("x", arrayOf("image/png")), ClipData.Item(src)))
    }

    private fun open(types: Array<String>?, type: Int = InputType.TYPE_CLASS_TEXT): Pair<ZeeboardService, ViewGroup> {
        val svc = Robolectric.buildService(ZeeboardService::class.java).create().get()
        val root = svc.onCreateInputView() as ViewGroup
        val info = EditorInfo()
        val ic = object : InputConnectionWrapper(EditText(app).onCreateInputConnection(info), true) {
            override fun commitContent(i: InputContentInfo, flags: Int, opts: android.os.Bundle?): Boolean { sent.add(i); return true }
        }
        info.inputType = type; info.packageName = "chat.app"; info.contentMimeTypes = types
        val ims = android.inputmethodservice.InputMethodService::class.java
        fun set(n: String, v: Any) = ims.getDeclaredField(n).apply { isAccessible = true }.set(svc, v)
        set("mStartedInputConnection", ic); set("mInputEditorInfo", info)
        svc.onStartInputView(info, false)
        set("mIsInputViewShown", true); set("mDecorViewVisible", true); set("mWindowVisible", true); set("mShowInputRequested", true)
        svc.onClipboard()
        return svc to root
    }

    private fun row(v: View): View? {
        if (v is TextView && v.text.startsWith("Ảnh vừa sao chép")) return v.parent as View
        if (v is ViewGroup) for (i in 0 until v.childCount) row(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun tapAndWait(root: ViewGroup, done: () -> Boolean) {
        row(root)!!.performClick()
        val end = System.currentTimeMillis() + 5000
        while (!done() && System.currentTimeMillis() < end) { Thread.sleep(20); shadowOf(android.os.Looper.getMainLooper()).idle() }
    }

    @Test fun goesStraightIntoFieldThatAcceptsImages() {
        copyImage()
        val (_, root) = open(arrayOf("image/*"))
        tapAndWait(root) { sent.isNotEmpty() }
        assertEquals(1, sent.size)
        assertEquals("image/png", sent[0].description.getMimeType(0))
        assertNull("gửi xong về bàn phím", row(root))
        // app nhận đọc được đúng ảnh qua provider
        val p = Robolectric.buildContentProvider(StickerProvider::class.java).create(StickerStore.AUTHORITY).get()
        val b = p.openFile(sent[0].contentUri, "r").use { android.graphics.BitmapFactory.decodeFileDescriptor(it.fileDescriptor) }
        assertEquals(40, b.width)
    }

    @Test fun convertsWhenFieldWantsOnlyJpeg() {
        copyImage()
        val (_, root) = open(arrayOf("image/jpeg"))
        tapAndWait(root) { sent.isNotEmpty() }
        assertEquals("image/jpeg", sent.single().description.getMimeType(0))
        assertTrue(sent[0].contentUri.path!!.endsWith(".jpg"))
    }

    @Test fun opensShareOfSameAppWhenFieldTakesTextOnly() {
        copyImage()
        val (_, root) = open(null)
        var i: Intent? = null
        tapAndWait(root) { i = shadowOf(app).peekNextStartedActivity(); i != null }
        assertNotNull(i)
        assertEquals(Intent.ACTION_SEND, i!!.action)
        assertEquals("chat.app", i!!.`package`)
        assertTrue(i!!.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(sent.isEmpty())
    }

    @Test fun noRowWithoutImageOrInPasswordField() {
        assertNull(row(open(arrayOf("image/*")).second))
        copyImage()
        assertNotNull(row(open(arrayOf("image/*")).second))
        assertNull(row(open(arrayOf("image/*"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD).second))
    }
}
