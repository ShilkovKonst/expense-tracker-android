package com.spendobserver.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.spendobserver.data.local.entity.RecordPartEntity
import com.spendobserver.data.local.entity.RecordPartTagEntity

/**
 * Parts and their tags are only ever written together with their record
 * (see [RecordRepository][com.spendobserver.data.repository.RecordRepository]),
 * and read through [RecordWithParts][com.spendobserver.data.local.relation.RecordWithParts],
 * so one DAO covers both tables.
 */
@Dao
interface RecordPartDao {

    @Insert
    suspend fun insert(part: RecordPartEntity): Long

    @Insert
    suspend fun insertTag(partTag: RecordPartTagEntity)

    /** Also removes the parts' tag links, via the foreign key's CASCADE. */
    @Query("DELETE FROM record_parts WHERE recordId = :recordId")
    suspend fun deleteForRecord(recordId: Long)

    /** Records of two or more parts where at least one part has the tag. */
    @Query(
        "SELECT DISTINCT p.recordId FROM record_part_tags pt " +
            "JOIN record_parts p ON p.id = pt.partId WHERE pt.tagId = :tagId " +
            "AND (SELECT COUNT(*) FROM record_parts other WHERE other.recordId = p.recordId) > 1",
    )
    suspend fun getSplitRecordIdsWithTag(tagId: Long): List<Long>

    @Query("SELECT * FROM record_parts WHERE recordId = :recordId ORDER BY position ASC")
    suspend fun getForRecord(recordId: Long): List<RecordPartEntity>
}
