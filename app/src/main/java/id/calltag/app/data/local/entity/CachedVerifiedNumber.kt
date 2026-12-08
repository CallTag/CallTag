package id.calltag.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "verified_numbers")
data class CachedVerifiedNumber(
    @PrimaryKey
    @ColumnInfo(name = "phone_e164")
    val phoneE164: String,

    @ColumnInfo(name = "kind")
    val kind: String,

    @ColumnInfo(name = "display_label")
    val displayLabel: String,

    @ColumnInfo(name = "source_url")
    val sourceUrl: String,

    @ColumnInfo(name = "verified_at_epoch_ms")
    val verifiedAtEpochMs: Long,

    @ColumnInfo(name = "expires_at_epoch_ms")
    val expiresAtEpochMs: Long,

    @ColumnInfo(name = "status")
    val status: String
)

