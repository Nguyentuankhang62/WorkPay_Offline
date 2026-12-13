package com.workpay.offline.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        JobEntity::class,
        ShiftEntity::class,
        MonthlyAdjustmentEntity::class,
        ShiftTemplateEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao
    abstract fun shiftDao(): ShiftDao
    abstract fun monthlyAdjustmentDao(): MonthlyAdjustmentDao
    abstract fun shiftTemplateDao(): ShiftTemplateDao

    companion object {
        private const val DB_NAME = "workpay_offline.db"

        /**
         * Nâng cấp an toàn từ v1.0 lên v1.1:
         * - Bổ sung 3 cột phụ cấp ca tự động vào bảng jobs.
         * - Tạo bảng shift_templates cho các nút Ca mẫu chọn nhanh (VD: Ca 1 / Sáng 07:00-14:00).
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN allowanceAmount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE jobs ADD COLUMN allowanceStartMinute INTEGER NOT NULL DEFAULT 300")
                db.execSQL("ALTER TABLE jobs ADD COLUMN allowanceEndMinute INTEGER NOT NULL DEFAULT 720")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shift_templates` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `jobId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `startMinuteOfDay` INTEGER NOT NULL,
                        `endMinuteOfDay` INTEGER NOT NULL,
                        `defaultAllowance` INTEGER NOT NULL,
                        FOREIGN KEY(`jobId`) REFERENCES `jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shift_templates_jobId` ON `shift_templates` (`jobId`)")
            }
        }

        /**
         * Nâng cấp an toàn từ v1.3 lên v1.4:
         * - Thêm quy tắc báo thức mặc định theo công việc (defaultAlarmLeadMinutes), ca mẫu (alarmLeadMinutes, disableAlarm)
         *   và giờ báo thức dự kiến của từng ca (alarmMinuteOfDay).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN defaultAlarmLeadMinutes INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE shift_templates ADD COLUMN alarmLeadMinutes INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE shift_templates ADD COLUMN disableAlarm INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shifts ADD COLUMN alarmMinuteOfDay INTEGER DEFAULT NULL")
            }
        }

        fun build(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
