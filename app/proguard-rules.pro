# Giữ nguyên cấu trúc các Entity và Enum cho Room SQLite khi bật R8
-keep class com.workpay.offline.data.db.** { *; }
-keep class com.workpay.offline.domain.model.** { *; }
-keepclassmembers enum com.workpay.offline.domain.model.ShiftStatus {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Tối ưu hóa mã nhưng giữ an toàn cho Coroutines và DataStore
-dontwarn kotlinx.coroutines.**
