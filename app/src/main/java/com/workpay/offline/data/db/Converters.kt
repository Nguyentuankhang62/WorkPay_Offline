package com.workpay.offline.data.db

import androidx.room.TypeConverter
import com.workpay.offline.domain.model.ShiftStatus

class Converters {
    @TypeConverter
    fun fromShiftStatus(status: ShiftStatus): String = status.name

    @TypeConverter
    fun toShiftStatus(value: String): ShiftStatus = ShiftStatus.valueOf(value)
}
