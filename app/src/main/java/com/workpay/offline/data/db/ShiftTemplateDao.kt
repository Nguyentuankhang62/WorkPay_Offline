package com.workpay.offline.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ShiftTemplateDao {

    @Query("SELECT * FROM shift_templates ORDER BY startMinuteOfDay ASC, id ASC")
    fun observeAllTemplates(): Flow<List<ShiftTemplateEntity>>

    @Query("SELECT * FROM shift_templates ORDER BY startMinuteOfDay ASC, id ASC")
    suspend fun getAllTemplatesOnce(): List<ShiftTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: ShiftTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplates(templates: List<ShiftTemplateEntity>)

    @Query("DELETE FROM shift_templates WHERE id = :id")
    suspend fun deleteTemplateById(id: Long)

    @Query("DELETE FROM shift_templates")
    suspend fun deleteAllTemplates()
}
