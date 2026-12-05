package id.calltag.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import id.calltag.app.data.local.entity.CachedVerifiedNumber
import kotlinx.coroutines.flow.Flow

@Dao
interface VerifiedNumberDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedVerifiedNumber>)

    @Query("DELETE FROM verified_numbers")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(items: List<CachedVerifiedNumber>) {
        deleteAll()
        if (items.isNotEmpty()) {
            upsertAll(items)
        }
    }

    @Query("DELETE FROM verified_numbers WHERE phone_e164 = :phoneE164")
    suspend fun deleteByPhone(phoneE164: String)

    @Query("SELECT * FROM verified_numbers WHERE phone_e164 = :phoneE164 AND status = 'ACTIVE' AND expires_at_epoch_ms > :nowEpochMs LIMIT 1")
    suspend fun findActiveByPhone(phoneE164: String, nowEpochMs: Long): CachedVerifiedNumber?

    @Query("SELECT * FROM verified_numbers WHERE status = 'ACTIVE' AND expires_at_epoch_ms > :nowEpochMs ORDER BY kind ASC, display_label ASC")
    fun observeActive(nowEpochMs: Long): Flow<List<CachedVerifiedNumber>>

    @Query("SELECT COUNT(*) FROM verified_numbers")
    suspend fun count(): Int
}

