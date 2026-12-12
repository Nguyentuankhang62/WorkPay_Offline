# WorkPay Offline

Ứng dụng Android quản lý lịch làm việc cho nhiều công việc cùng lúc, lịch học, lịch cá nhân và tính lương tự động ngay trên điện thoại bằng Kotlin và Jetpack Compose.

## Tính năng chính

- Quản lý nhiều công việc với mức lương theo giờ riêng, màu nhận diện riêng và danh mục lịch học hoặc lịch cá nhân.
- Xếp lịch theo tuần hoặc cả tháng, tự động cảnh báo khi bị trùng giờ và hỗ trợ lặp lại hàng tuần.
- Tạo sẵn các nút ca mẫu để điền nhanh một chạm, kèm bộ chọn giờ bằng lướt bánh xe, nhập số trực tiếp hoặc chọn mốc nhanh.
- Tự động tính lương theo chu kỳ tháng, hỗ trợ hệ số tăng ca, thưởng nóng/tip, phụ cấp theo khung giờ ca và các khoản thưởng hoặc khấu trừ cuối tháng.
- Hỗ trợ hiển thị lịch trên widget ngoài màn hình và thanh thông báo.
- Tùy biến giao diện sáng tối, màu chủ đạo và phong cách biểu tượng.
- Xuất và khôi phục dữ liệu qua file JSON, xuất bảng công ra file CSV để mở trên Excel.

## Hướng dẫn cài đặt

### Yêu cầu
- Thiết bị Android 8.0 (API 26) trở lên.
- Nếu tự build từ mã nguồn: JDK 17 trở lên (khuyên dùng JDK 21) và Android SDK (API 36).

### Cách 1: cài đặt từ file APK
1. Lấy file APK từ mục Releases hoặc tự build theo cách 2.
2. Mở file `.apk` trên điện thoại Android và cho phép cài đặt nếu hệ thống hỏi.
3. Mở ứng dụng và sử dụng trực tiếp.

### Cách 2: tự build từ mã nguồn
```powershell
# Chạy unit test
.\gradlew.bat testDebugUnitTest

# Đóng gói file APK release
.\gradlew.bat assembleRelease
```
File APK sau khi build nằm tại `app/build/outputs/apk/release/app-release.apk`.

Cài trực tiếp lên điện thoại đang bật USB Debugging:
```powershell
adb install -r app/build/outputs/apk/release/app-release.apk
```
