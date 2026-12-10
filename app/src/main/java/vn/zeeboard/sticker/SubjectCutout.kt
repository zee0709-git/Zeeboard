package vn.zeeboard.sticker

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.util.concurrent.TimeUnit

/**
 * Tách người / vật khỏi nền giống Messenger, chạy ngay trên máy bằng mô hình của Google Play services.
 * Ảnh không gửi đi đâu; bàn phím không có quyền Internet (mô hình do Play services tự tải một lần).
 */
object SubjectCutout {
    /** lời nhắn cho người dùng khi không tách được */
    @Volatile var status = ""
        private set

    /** Gọi từ luồng phụ. Trả về ảnh chủ thể nền trong suốt, hoặc null nếu không tách được. */
    fun cut(ctx: Context, bmp: Bitmap): Bitmap? {
        val seg = try {
            SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
        } catch (e: Throwable) {
            status = "Máy chưa có Google Play services nên chưa tự tách nền được. Có thể tách trong app Ảnh (giữ lâu lên chủ thể) rồi Chia sẻ sang Zeeboard."
            return null
        }
        try {
            val result = Tasks.await(seg.process(InputImage.fromBitmap(bmp, 0)), 20, TimeUnit.SECONDS)
            val fg = result.foregroundBitmap
            if (fg == null || !hasContent(fg)) {
                status = "Không nhận ra người / vật nào trong ảnh. Thử ảnh khác, hoặc chọn Đầy đủ."
                return null
            }
            status = ""
            return fg
        } catch (e: Throwable) {
            // lần đầu: mô hình chưa tải xong. Nhờ Play services tải về để lần sau dùng được.
            try {
                ModuleInstall.getClient(ctx).installModules(ModuleInstallRequest.newBuilder().addApi(seg).build())
            } catch (_: Throwable) {}
            status = "Đang chuẩn bị bộ tách nền (Google Play services tải một lần, cần mạng Wi-Fi/4G). Vài phút sau thử lại là được."
            return null
        } finally {
            try { seg.close() } catch (_: Throwable) {}
        }
    }

    private fun hasContent(b: Bitmap): Boolean {
        val w = b.width; val h = b.height
        val step = maxOf(1, minOf(w, h) / 64)
        var n = 0; var total = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) { total++; if ((b.getPixel(x, y) ushr 24) > 128) n++; x += step }
            y += step
        }
        return n > total * 0.01
    }
}
