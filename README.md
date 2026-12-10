# Zeeboard

Bàn phím tiếng Việt cho Android (Telex / VNI), viết bằng Kotlin, không cần mạng.

## Gõ tiếng Việt

Gõ theo Telex chuẩn (`of` → `ò`, `off` → `of`) hoặc VNI. So với Telex chuẩn, chỉ khác ở mấy điểm sau:

| Gõ | Ra | Khác gì |
|---|---|---|
| `ddosooo`, `chuwaaaa`, `phuwowngggg` | `đóoo`, `chưaaaa`, `phươngggg` | Giữ phím chữ cuối để kéo dài, từ không bị hỏng |
| `ddc`, `ddk`, `ddt` | `đc`, `đk`, `đt` | Viết tắt có `đ` |
| `zuwx`, `zij`, `giwax` | `zữ`, `zị`, `giữa` | `z` và `gi` làm phụ âm đầu như `d`, `r`, `đ` |
| `nhw`, `ww`, `tww` | `như`, `w`, `tw` | `w` đứng riêng là `ư`; gõ đúp `w` ra chữ `w` |
| `user`, `code`, `work` | `user`, `code`, `work` | Từ tiếng Anh mà các phím không ghép được thành âm tiết tiếng Việt thì giữ nguyên |

Từ tiếng Anh trùng âm tiết tiếng Việt vẫn theo Telex: `test` → `tét`. Muốn ra `test` thì gõ `tesst`.

## Tính năng khác

- **Gõ tắt** tự đặt (vd. `ko` → `không`).
- **Tiếng Anh và tiếng Trung** (pinyin, chọn chữ Hán trên thanh gợi ý).
- **Học cách chạm**: dần nhận đúng chỗ anh hay bấm lệch trên từng phím.
- **Tự sửa** lỗi gõ nhầm nhỏ khi bấm cách. Bấm xoá ngay sau đó để lấy lại chữ gốc.
- **Emoji**: tìm theo tên, chọn màu da, có mục hay dùng.
- **Sticker**:
  - Tạo từ ảnh, GIF hoặc video trong máy.
  - Tự tách chủ thể khỏi nền ngay trên máy.
- **Clipboard**: lưu lịch sử chữ đã sao chép. Không lưu khi đang ở ô mật khẩu.
- **Bàn phím số** cho ô số, ô điện thoại, mã OTP.
- **Bố cục**: kiểu iOS hoặc kiểu Gboard, tách đôi bàn phím, chỉnh chiều cao, độ rộng và vị trí.
- **Giao diện**:
  - Theme có sẵn, hoặc tự chọn màu phím và màu nền.
  - Ảnh nền riêng: kéo, phóng to, thu nhỏ để chọn khung ảnh.

## Quyền riêng tư

- App **không có quyền Internet**. Bước build kiểm tra để bản phát hành không bao giờ có quyền này.
- Mọi dữ liệu học cách chạm, từ đã học và clipboard chỉ nằm trên máy.
- Không học chữ gõ trong ô mật khẩu, ô mã OTP và ô yêu cầu không cá nhân hoá.

## Yêu cầu

- Android 8.0 (API 26) trở lên.
- Tách chủ thể cho sticker cần Google Play services (ML Kit, chạy trên máy).

## Build

Cần JDK 17, Android SDK (compileSdk 35) và Gradle 8.11 (repo chưa kèm Gradle wrapper).

```sh
gradle testReleaseUnitTest assembleRelease
```

File APK nằm ở `app/build/outputs/apk/release/`.

### Ký bản phát hành

Tạo file `keystore.properties` ở thư mục gốc (file này đã nằm trong `.gitignore`, không đưa lên GitHub):

```properties
storeFile=đường/dẫn/tới/khoá.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Không có file này thì Gradle vẫn build, nhưng ra bản release chưa ký.

## Test

Test chạy trên máy tính bằng Robolectric, không cần điện thoại. Các test kiểm:
- quy tắc gõ, cả Telex lẫn VNI;
- bàn phím và các khung (emoji, sticker, clipboard), vẽ ở mọi bố cục và giao diện;
- gõ và chạm ngẫu nhiên hàng nghìn lần;
- chạy trên Android 8–14.

```sh
gradle testReleaseUnitTest
```

## Cấu trúc

| Thư mục | Nội dung |
|---|---|
| `app/src/main/java/vn/zeeboard/engine` | Bộ gõ: Telex/VNI, âm tiết, từ tiếng Anh, tự sửa, gõ tắt, pinyin |
| `app/src/main/java/vn/zeeboard/ui` | Vẽ bàn phím, bố cục, theme, khung emoji, chỉnh khung ảnh |
| `app/src/main/java/vn/zeeboard/touch` | Học cách chạm |
| `app/src/main/java/vn/zeeboard/sticker` | Tạo, lưu, gửi sticker |
| `app/src/main/java/vn/zeeboard` | Dịch vụ bàn phím (`ZeeboardService`), màn hình Cài đặt |
| `tools` | Công cụ tạo từ điển pinyin |

## Dữ liệu bên thứ ba

`app/src/main/assets/zh/pinyin.txt` lấy từ [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict), giấy phép [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Xem `app/src/main/assets/zh/LICENSE.txt`.
