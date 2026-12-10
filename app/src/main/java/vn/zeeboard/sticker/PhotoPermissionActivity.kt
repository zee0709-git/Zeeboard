package vn.zeeboard.sticker

import android.app.Activity
import android.os.Bundle

/**
 * Màn hình trong suốt chỉ để Android hỏi quyền xem ảnh (bàn phím không tự hỏi được).
 * Chạy trong task riêng (không dính màn Tạo sticker của app), hỏi xong tự đóng hẳn,
 * quay lại app đang chat với lưới ảnh trên bàn phím.
 */
class PhotoPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestPermissions(RecentPhotos.permissions(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        finishAndRemoveTask()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
