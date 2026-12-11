package com.workpay.offline.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {

    @Query("SELECT * FROM jobs ORDER BY isActive DESC, isPaid DESC, id ASC")
    fun observeAllJobs(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs WHERE isActive = 1 AND isPaid = 1 ORDER BY id ASC")
    fun observeActivePaidJobs(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs ORDER BY id ASC")
    suspend fun getAllJobsOnce(): List<JobEntity>

    @Query("SELECT * FROM jobs WHERE id = :jobId LIMIT 1")
    suspend fun getJobById(jobId: Long): JobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJob(job: JobEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJobs(jobs: List<JobEntity>)

    @Update
    suspend fun updateJob(job: JobEntity)

    @Query("UPDATE jobs SET isActive = :isActive WHERE id = :jobId")
    suspend fun setJobActive(jobId: Long, isActive: Boolean)

    @Query("DELETE FROM jobs WHERE id = :jobId")
    suspend fun deleteJobById(jobId: Long)

    @Query("DELETE FROM jobs")
    suspend fun deleteAllJobs()
}
