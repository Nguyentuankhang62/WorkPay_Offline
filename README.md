# WorkPay Offline

Ứng dụng Android quản lý lịch làm việc cho nhiều công việc cùng lúc, lịch học, lịch cá nhân và tính lương tự động hoàn toàn ngoại tuyến ngay trên thiết bị cá nhân bằng Kotlin và Jetpack Compose.

---

## Tổng quan chức năng

| Khu vực | Chức năng chính |
| :--- | :--- |
| **Tab Hôm nay** | Theo dõi lịch làm việc và lịch học trong ngày, chốt công một chạm, ghi nhanh ca phát sinh hoặc ca bù, bật nút cài nhanh báo thức cho ca sắp tới. |
| **Tab Xếp lịch** | Chuyển đổi linh hoạt giữa thanh tuần và lưới tháng chi tiết bằng nút bấm hoặc vuốt dọc, phân biệt ca dự kiến (viền nét đứt) và ca đã chốt (nền màu đậm), cảnh báo trùng giờ kể cả ca qua đêm, lưu nút ca mẫu chọn nhanh, lặp lại hàng tuần, đồng bộ thông minh các buổi lặp tương tự khi chỉnh sửa, cài báo thức sang ứng dụng Đồng hồ và quét ảnh lịch làm / thời khóa biểu offline để tự động điền vào lịch. |
| **Tab Bảng lương** | Tự động tổng hợp theo chu kỳ từ ngày 01 đến cuối tháng, lưu lịch sử các tháng cũ, tính hệ số tăng ca, thưởng nóng/tip, phụ cấp theo khung giờ ca, các khoản thưởng hoặc khấu trừ tháng, thống kê số ca theo mẫu so với ca tự điền, dự kiến lương cả tháng, nút xuất nhanh file Excel (`.xlsx`) và khóa sinh trắc học tùy chọn. |
| **Tab Công việc** | Thêm không giới hạn công việc và lịch học hoặc lịch cá nhân, cài đặt phụ cấp cố định theo khung giờ ca, đặt quy tắc báo thức mặc định trước giờ vào ca, đổi giao diện sáng tối, 6 bảng màu chủ đạo, 3 kiểu biểu tượng Material, chọn ảnh từ Bộ sưu tầm để tự kéo thả/thu phóng khung lịch tuần lên ảnh nền màn hình khóa, xuất/khôi phục sao lưu JSON và xuất bảng công Excel (`.xlsx`) hoặc CSV (UTF-8 BOM). |
| **Widget và Thanh thông báo** | Thông báo tĩnh trên thanh thông báo gom đúng 1 tiêu đề **Hôm nay** (in đậm) và 1 tiêu đề `Ngày mai` (ẩn toàn bộ tiền lương), widget lịch hôm nay, widget khung 1 tuần trong suốt và trình chỉnh ảnh nền màn hình khóa. |

---

## Điểm nổi bật về trải nghiệm

1. **Bộ chọn giờ 3 chế độ (`TimePicker3In1Dialog`)**
   Cho phép chọn giờ bằng cách lướt bánh xe có khấc dừng, nhập trực tiếp giờ và phút từ bàn phím hoặc chạm nhanh các mốc giờ phổ biến.

2. **Nút ca mẫu, phụ cấp ca và đồng bộ ca lặp (`ShiftTemplate`, `ShiftAllowanceMatcher`, `RecurringShiftMatcher`)**
   - Tạo sẵn các nút ca mẫu (ví dụ: ca sáng 07:00–14:00) để điền nhanh khung giờ chỉ với một lần chạm, vẫn cho phép chỉnh sửa hoặc thêm ca ngoài khung mẫu.
   - Thiết lập khung giờ hưởng phụ cấp cố định cho từng công việc; khi tạo hoặc cập nhật phụ cấp, hệ thống tự động điền và đồng bộ vào bảng lương.
   - Khi chỉnh sửa một ca dự kiến (`PLANNED`) có các buổi tương tự từ hôm nay trở về sau, hệ thống cho chọn áp dụng cho riêng buổi đó, tất cả các buổi cùng thứ tuần sau hoặc tick chọn từng buổi cụ thể.

3. **Liên kết ứng dụng Đồng hồ hệ thống (`AlarmClockLinker`, `ShiftAlarmCalculator`)**
   - Thiết lập báo trước `X` phút mặc định cho từng công việc/lịch học hoặc chỉnh giờ báo thức riêng cho từng ca.
   - Đồng bộ trực tiếp sang ứng dụng Đồng hồ mặc định qua chuẩn `AlarmClock.ACTION_SET_ALARM` khi tạo lịch lặp theo thứ hoặc ca sắp tới trong 24 giờ, không chạy dịch vụ ngầm gây hao pin.

4. **Quét ảnh lịch làm và thời khóa biểu offline (`OcrBitmapScanner`, `ScheduleOcrParser`)**
   - Xin phép quyền Camera / Bộ sưu tầm ảnh rõ ràng trước khi sử dụng; ảnh chụp tạm từ Camera được tự động xóa ngay sau khi quét xong.
   - Chạy nhận diện chữ hoàn toàn trên thiết bị bằng ML Kit đóng gói sẵn, hỗ trợ xoay ảnh `90°`, bóc tách cả bảng phân ca nhiều nhân viên (có lọc theo tên hàng nhân viên) lẫn bảng thời khóa biểu lưới theo cột thứ và ngày, tự kiểm tra trùng giờ trước khi lưu hàng loạt.

5. **Lịch tuần trên màn hình khóa (`LockscreenWallpaperRenderer`, `LockscreenWallpaperEditorDialog`, `WorkPayWeekWidgetProvider`)**
   - Xin phép quyền truy cập Bộ sưu tầm ảnh theo đúng phiên bản Android, cho phép xem trước trực quan, kéo thả vị trí và phóng to/thu nhỏ khung lịch 7 ngày trong suốt trước khi đặt riêng cho ảnh nền Màn hình khóa (`WallpaperManager.FLAG_LOCK`).
   - Hỗ trợ widget khung tuần và widget hôm nay đặt ngoài màn hình chính hoặc màn hình khóa.

6. **Xuất bảng lương Excel chuẩn văn phòng (`ExcelXlsxExporter`)**
   - Tạo trực tiếp file `.xlsx` 1 Sheet thống nhất thuần Kotlin bằng `ZipOutputStream` (không dùng thư viện nặng), trình bày 2 khối Tổng hợp theo công việc và Chi tiết ca làm/điều chỉnh tháng, có tô màu tiêu đề, kẻ viền ô, định dạng số tiền VNĐ, công thức `=SUM(...)` và tự căn độ rộng cột cho trang in A4 ngang.

---

## Công nghệ và thư viện sử dụng

| Thành phần | Phiên bản / Công nghệ |
| :--- | :--- |
| **Ngôn ngữ** | Kotlin `2.2.10` |
| **Giao diện** | Jetpack Compose Material 3 (BOM `2026.02.01`), `material-icons-extended` |
| **Cơ sở dữ liệu cục bộ** | Room SQLite `2.7.2` (hỗ trợ migration phiên bản `1` -> `2` -> `3`) |
| **Lưu trữ tùy chọn** | Jetpack Preferences DataStore `1.1.7` |
| **Sinh trắc học** | AndroidX Biometric `1.1.0`, AndroidX Fragment `1.5.7` |
| **Quét chữ (OCR) offline** | Google ML Kit Text Recognition `16.0.1` (đóng gói sẵn cho `arm64-v8a`) |
| **Xử lý bất đồng bộ** | Kotlin Coroutines `1.10.2`, Lifecycle Compose `2.9.4` |
| **Build và kiểm thử** | Android Gradle Plugin `9.4.1`, KSP `2.2.10-2.0.2`, JUnit `4.13.2`, R8 minify/shrink |
| **Phiên bản Android** | `minSdk = 26` (Android 8.0+), `compileSdk = 36`, `targetSdk = 36` |

---

## Cấu trúc mã nguồn

```text
app/src/main/java/com/workpay/offline/
├── MainActivity.kt
├── WorkPayApplication.kt
├── di/
│   └── AppContainer.kt                  # Khởi tạo phụ thuộc thủ công và ViewModelFactory
├── domain/
│   ├── model/                           # ActiveShiftState, Job, Shift, MonthlyAdjustment, ShiftTemplate, ThemeConfig
│   └── logic/                           # PayrollCalculator, ConflictDetector, RecurringShiftMatcher,
│                                        # ShiftAlarmCalculator, ShiftAllowanceMatcher, ScheduleOcrParser,
│                                        # OcrBatchImportMath, WallpaperOverlayLayoutMath, LockscreenScheduleFormatter
├── data/
│   ├── db/                              # AppDatabase, Entities, DAO cho Job, Shift, MonthlyAdjustment, ShiftTemplate
│   ├── prefs/                           # UserPreferencesRepository (DataStore)
│   ├── repository/                      # WorkPayRepository
│   └── backup/                          # BackupSerializer (JSON), ExcelXlsxExporter (.xlsx), CsvExporter (CSV)
├── notification/
│   ├── AlarmClockLinker.kt              # Liên kết cài báo thức sang ứng dụng Đồng hồ mặc định
│   ├── LockscreenScheduleNotifier.kt    # Thông báo tĩnh 1 tiêu đề Hôm nay (in đậm) và 1 Ngày mai
│   ├── LockscreenDateRolloverReceiver.kt
│   └── LockscreenWallpaperRenderer.kt   # Ghép khung lịch tuần theo vị trí tùy chỉnh lên ảnh nền khóa
├── ocr/
│   └── OcrBitmapScanner.kt              # Giải mã, xoay ảnh và nhận diện văn bản offline bằng ML Kit
├── widget/
│   ├── WorkPayTodayWidgetProvider.kt    # Widget lịch hôm nay
│   └── WorkPayWeekWidgetProvider.kt     # Widget khung 7 ngày
└── ui/
    ├── theme/                           # Color, Type, DesignTokens, Theme
    ├── common/                          # Formatters, WorkPayIcons, TimePicker3In1Dialog, ShiftEditorSheet,
    │                                    # RecurringShiftSyncDialog, AlarmUiComponents
    ├── navigation/                      # WorkPayDestination, WorkPayApp
    ├── tracker/                         # Tab Hôm nay
    ├── schedule/                        # Tab Xếp lịch, lưới tháng chi tiết và hộp thoại quét ảnh OCR
    ├── payroll/                         # Tab Bảng lương, xuất Excel và BiometricAuthHelper
    └── jobs/                            # Tab Công việc, xin phép Bộ sưu tầm, chỉnh ảnh nền khóa và sao lưu SAF
```

---

## Hướng dẫn cài đặt và build

### Yêu cầu môi trường
- Thiết bị Android `8.0 (API 26)` trở lên hỗ trợ kiến trúc `arm64-v8a`.
- Nếu tự build từ mã nguồn: JDK 17 trở lên (khuyên dùng JDK 21) và Android SDK (`API 36`).

### Cách 1: cài đặt từ file APK
1. Tải file APK từ mục Releases hoặc tự build theo cách 2.
2. Mở file `.apk` trên điện thoại Android và cấp phép cài đặt ứng dụng nếu hệ thống hỏi.
3. Mở ứng dụng và sử dụng ngay.

### Cách 2: tự build và chạy kiểm thử từ mã nguồn
```powershell
# Chạy toàn bộ unit test
.\gradlew.bat testDebugUnitTest

# Đóng gói file APK release
.\gradlew.bat assembleRelease
```

Sau khi build xong, file APK nằm tại:
```text
app/build/outputs/apk/release/app-release.apk
```

Cài đặt trực tiếp lên điện thoại đang kết nối qua ADB (USB Debugging):
```powershell
adb install -r app/build/outputs/apk/release/app-release.apk
```

---

## Phiên bản Web Offline (PWA) cho các hệ điều hành khác

Ngoài ứng dụng Android gốc, dự án còn có phiên bản **Web Offline (PWA)** tại thư mục `web-pwa/` để chạy trên **iOS, Windows, macOS và Linux** thông qua trình duyệt hoặc cài đặt ra màn hình chính (Add to Home Screen).

### Đặc điểm của bản Web Offline
- **Chạy hoàn toàn cục bộ trên trình duyệt:** dữ liệu được lưu trong `IndexedDB` (có dự phòng `localStorage`) và tài nguyên được cache sẵn qua Service Worker (`web-pwa/sw.js`) để mở lại được khi mất mạng.
- **Các chức năng cốt lõi trên Web:** 4 tab (`Hôm nay`, `Xếp lịch`, `Bảng lương`, `Công việc`), mẫu ca tự điền, phụ cấp tự động theo khung giờ, lặp lại theo tuần khi tạo hoặc sửa, phát hiện trùng lịch (gồm ca qua nửa đêm), dự kiến lương tháng, tùy biến giao diện và tạo ảnh lịch tuần cho màn hình khóa.
- **Tương thích dữ liệu:** hỗ trợ xuất và khôi phục file sao lưu JSON (`schemaVersion` 1 và 2) cùng file bảng công CSV (UTF-8 BOM).

### Cách chạy và kiểm thử bản Web Offline
```powershell
# Chạy unit test cho logic tính lương, trùng lịch và sao lưu của bản Web
node --test web-pwa/logic.test.mjs

# Mở server tĩnh cục bộ để chạy hoặc cài đặt PWA trên trình duyệt
python -m http.server 8080 --directory web-pwa
```
Sau khi mở `http://localhost:8080` trên trình duyệt, bạn có thể dùng ngay hoặc chọn **Thêm vào màn hình chính / Cài đặt ứng dụng** để sử dụng như ứng dụng độc lập.

### Dùng trên iPhone qua HTTPS (GitHub Pages)
Kho mã nguồn đã kèm sẵn workflow [.github/workflows/deploy-pwa.yml](.github/workflows/deploy-pwa.yml) để tự động xuất bản thư mục `web-pwa/` lên GitHub Pages.
1. Trên GitHub, vào **Settings -> Pages** của repository và chọn **Source: GitHub Actions**.
2. Mở địa chỉ `https://nguyentuankhang62.github.io/WorkPay_Offline/` bằng trình duyệt **Safari** trên iPhone.
3. Bấm **Chia sẻ (Share)** -> **Thêm vào MH chính (Add to Home Screen)** -> **Thêm** để cài đặt và dùng hoàn toàn offline.
