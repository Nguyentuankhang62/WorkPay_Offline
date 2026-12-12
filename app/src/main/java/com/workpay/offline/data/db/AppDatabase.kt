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
        MonthlyAdjustmentEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao
    abstract fun shiftDao(): ShiftDao
    abstract fun monthlyAdjustmentDao(): MonthlyAdjustmentDao

    companion object {
        private const val DB_NAME = "workpay_offline.db"

        /**
         * Nâng cấp an toàn từ v1.0 lên v1.1: Bổ sung 3 cột phụ cấp ca tự động mà không mất dữ liệu cũ trên máy.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN allowanceAmount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE jobs ADD COLUMN allowanceStartMinute INTEGER NOT NULL DEFAULT 300")
                db.execSQL("ALTER TABLE jobs ADD COLUMN allowanceEndMinute INTEGER NOT NULL DEFAULT 720")
            }
        }

        fun build(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
