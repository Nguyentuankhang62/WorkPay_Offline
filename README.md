# WorkPay Offline

Ứng dụng Android cá nhân **100% Offline** quản lý lịch làm việc, lịch học cá nhân, chấm công một tay (**0% hao pin chạy ngầm** bằng cơ chế *Timestamp Diffing*) và tính lương đa công việc bằng **Kotlin** & **Jetpack Compose Material 3**.

## Tiêu chuẩn Phần cứng, Hiệu năng & Bảo mật đã kiểm chứng
- **100% Offline & 0% Quyền mạng:** `AndroidManifest.xml` cuối cùng hoàn toàn không có `INTERNET` hay `ACCESS_NETWORK_STATE` (kèm chốt chặn `tools:node="remove"`), không gọi API ngoài, không dùng Firebase/SDK tracking.
- **0% Hao pin chạy ngầm:** Chấm công qua `Preferences DataStore` bằng đối chiếu mốc thời gian (`System.currentTimeMillis() - startEpochMillis`), vòng lặp đồng hồ UI tự đóng băng khi tắt màn hình (`Lifecycle.State.STARTED`), không dùng `ForegroundService` hay `WakeLock`.
- **Kích thước Release APK siêu nhẹ:** **~2.15 MB** (dưới ngưỡng 10 MB hơn 4 lần) nhờ bật R8/ProGuard (`isMinifyEnabled = true`, `isShrinkResources = true`), Manual DI và Vector Icons thuần.
- **Bảo mật dữ liệu cục bộ:** Lưu trữ trong bộ nhớ riêng tư qua `Room SQLite`, khóa `BiometricPrompt` cho Tab Bảng lương, hiển thị lịch hôm nay trên màn hình khóa ẩn toàn bộ số liệu lương, và xuất/khôi phục JSON + xuất bảng công Excel CSV (có sẵn UTF-8 BOM `\uFEFF`) qua Android Storage Access Framework (SAF).

## Lịch sử 5 Nhánh Tính năng (`git log --graph --oneline`)
1. `feat/core-data` — Khung dự án Gradle, Room Database, DataStore, `PayrollCalculator`, `ConflictDetector`, `TimeTrackerMath` & Unit Tests.
2. `feat/tab-tracker-jobs` — Tab 1 (Bấm công một tay, sửa giờ ra thực tế + Tip, Nhập ca bù) & Tab 4 (Quản lý đa công việc tính lương và lịch học/cá nhân không lương).
3. `feat/tab-schedule` — Tab 2 (Xếp lịch thông minh tuần/tháng, thẻ `PLANNED` nét đứt + *"Chốt ca này"*, thẻ `COMPLETED` nền đậm, lặp hàng tuần & chống trùng lịch).
4. `feat/tab-payroll-backup` — Tab 3 (Bảng lương chu kỳ tháng tự động, thưởng/khấu trừ tháng, khóa `BiometricPrompt`) & Sao lưu JSON / Xuất CSV qua SAF.
5. `feat/lockscreen-schedule` — Tiện ích hiển thị tĩnh lịch làm & học hôm nay trên màn hình khóa (`VISIBILITY_PUBLIC`, 0% pin ngầm, ẩn số liệu lương).

## Lệnh Kiểm thử & Đóng gói APK
```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleRelease
```
File APK Release sau khi rút gọn R8 nằm tại `app/build/outputs/apk/release/app-release.apk`.
