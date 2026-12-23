# Dự án Brave adblock engine cho YoutubeCar v17

## Mục tiêu
Tạo APK ứng viên riêng bằng cách gắn thêm engine mã nguồn mở **Brave adblock-rust** vào APK gốc. Dự án này không thay thế hay viết lại các chức năng sẵn có.

## Nguồn và phiên bản
- APK gốc: `YoutubeCar-v17-Personal.apk`
- SHA-256 bất biến: `170bf51a4d536f08aff81cb4ea89eb743f780541f89669df697ce88d13a02a8e`
- Engine: [brave/adblock-rust](https://github.com/brave/adblock-rust)
- Android/JNI wrapper: [mlm-games/adblock-rs-kt-wrapper](https://github.com/mlm-games/adblock-rs-kt-wrapper), pinned commit `ef24e5a4f70bae15463aa9af99981e908e9da5ef`
- License của engine/wrapper: MPL-2.0. Bản build đính kèm license.

## Cách tích hợp
1. Giữ nguyên logic chặn hiện hữu của app.
2. Chỉ gọi Brave engine ở nhánh fallback của `WebViewClient.shouldInterceptRequest()`, sau khi bộ xử lý cũ trả về `null`.
3. Chỉ lọc các request phụ trợ phù hợp với rule; không đụng main-frame, media stream, fonts hoặc host YouTube/Google liên quan tới phát video.
4. Nếu engine chưa sẵn sàng, rule không chắc chắn hoặc có lỗi, trả về `null` để WebView tiếp tục hành vi mặc định.
5. Tải EasyList và EasyPrivacy ở nền, lưu cache bảy ngày; không tải rule trong callback chặn request.

## Những gì không thay đổi
- Player bridge JavaScript và hành vi giao diện quảng cáo hiện có.
- Bộ xử lý quảng cáo cũ.
- Điều hướng, đăng nhập, tìm kiếm, playlist, phát video, âm thanh nền, phím media và nút vô-lăng.
- Layout, cài đặt, tùy chọn, package ID và quyền Android.
- APK gốc trong repository.

## Chạy GitHub Actions
Mở **Actions → Brave adblock engine - YoutubeCar v17 → Run workflow** (sau khi workflow được đưa vào default branch). Trên nhánh dự án, lần push đầu tiên tự chạy workflow.

Artifact được xuất riêng, không ghi đè APK gốc.

### Ký APK
- Cấu hình đủ bốn GitHub Actions secrets: `YTCAR_KEYSTORE_BASE64`, `YTCAR_KEYSTORE_PASSWORD`, `YTCAR_KEY_ALIAS`, `YTCAR_KEY_PASSWORD` để ký bằng chứng thư gốc và cài đè tương thích.
- Nếu không có secrets, workflow ký bằng khóa tạm chỉ dùng cho một lần build. Bản APK đó cần gỡ bản app đang cài trước khi cài mới; các build sau không thể cập nhật lên bản này do khóa riêng không được lưu lại.
- Workflow kiểm tra chữ ký trước khi xuất artifact.

## Giới hạn
Đây là lọc request mạng theo danh sách rule, không phải lời đảm bảo loại bỏ toàn bộ quảng cáo phát trong luồng video do chính máy chủ YouTube phân phối. Host YouTube/media được bảo vệ nhằm tránh làm hỏng phát video. Build thành công là kiểm tra đóng gói tĩnh; vẫn cần kiểm thử thực tế trên thiết bị Android/đầu màn hình xe.
