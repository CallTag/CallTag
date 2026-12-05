package id.calltag.app

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import id.calltag.app.data.local.CallTagDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Verifikasi K-11 (NFR-004): Rantai migrasi Room v1 -> v6 bersifat non-destruktif
 * dan menjaga kompatibilitas data lokal lama saat fitur baru ditambahkan.
 */
class DatabaseMigrationTest {

    private fun runMigrationAndCaptureSql(migration: Migration): List<String> {
        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
                return@newProxyInstance null
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        migration.migrate(dbProxy)
        for (sql in executedSql) {
            assertFalse("Statement destruktif dilarang saat migrasi: $sql", sql.contains("DROP TABLE", ignoreCase = true))
            assertFalse("Statement hapus data dilarang saat migrasi: $sql", sql.contains("DELETE FROM", ignoreCase = true))
        }
        return executedSql
    }

    @Test
    fun migration1To2AppliesNonDestructiveAdditiveSchema() {
        val migration = CallTagDatabase.MIGRATION_1_2
        assertEquals(1, migration.startVersion)
        assertEquals(2, migration.endVersion)

        val executedSql = runMigrationAndCaptureSql(migration)
        assertTrue("Migrasi harus menjalankan statement DDL", executedSql.size >= 12)

        val joined = executedSql.joinToString("\n")
        for (col in listOf(
            "cached_phone_tags ADD COLUMN availability",
            "cached_phone_tags ADD COLUMN source",
            "cached_phone_tags ADD COLUMN fetched_at_epoch_ms",
            "cached_phone_tags ADD COLUMN expires_at_epoch_ms",
            "cached_phone_tags ADD COLUMN server_version",
            "cached_phone_tags ADD COLUMN verified_label",
            "emergency_contacts ADD COLUMN source_url",
            "emergency_contacts ADD COLUMN verified_at",
            "emergency_contacts ADD COLUMN server_version"
        )) {
            assertTrue("Kolom migrasi hilang: $col", joined.contains(col))
        }

        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `pending_reports`"))
        assertTrue(joined.contains("CREATE UNIQUE INDEX IF NOT EXISTS index_pending_reports_idempotency_key ON pending_reports (idempotency_key)"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS index_pending_reports_status ON pending_reports (status)"))
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `pending_disputes`"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS index_pending_disputes_status ON pending_disputes (status)"))
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `sync_state`"))
    }

    @Test
    fun migration2To3AddsOwnerScopeAndIndexes() {
        val migration = CallTagDatabase.MIGRATION_2_3
        assertEquals(2, migration.startVersion)
        assertEquals(3, migration.endVersion)

        val joined = runMigrationAndCaptureSql(migration).joinToString("\n")
        assertTrue(joined.contains("ALTER TABLE call_screening_logs ADD COLUMN owner_scope TEXT"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS index_call_screening_logs_owner_scope_screened_at_epoch_ms ON call_screening_logs (owner_scope, screened_at_epoch_ms)"))
        assertTrue(joined.contains("ALTER TABLE pending_disputes ADD COLUMN owner_scope TEXT"))
        assertTrue(joined.contains("CREATE INDEX IF NOT EXISTS index_pending_disputes_owner_scope_created_at_epoch_ms ON pending_disputes (owner_scope, created_at_epoch_ms)"))
    }

    @Test
    fun migration3To4AddsEmergencyCoordinates() {
        val migration = CallTagDatabase.MIGRATION_3_4
        assertEquals(3, migration.startVersion)
        assertEquals(4, migration.endVersion)

        val joined = runMigrationAndCaptureSql(migration).joinToString("\n")
        assertTrue(joined.contains("ALTER TABLE emergency_contacts ADD COLUMN latitude REAL"))
        assertTrue(joined.contains("ALTER TABLE emergency_contacts ADD COLUMN longitude REAL"))
    }

    @Test
    fun migration4To5AddsReportEvidenceAndModerationFlagsWithDefaults() {
        val migration = CallTagDatabase.MIGRATION_4_5
        assertEquals(4, migration.startVersion)
        assertEquals(5, migration.endVersion)

        val joined = runMigrationAndCaptureSql(migration).joinToString("\n")
        assertTrue(joined.contains("ALTER TABLE pending_reports ADD COLUMN occurred_on TEXT"))
        assertTrue(joined.contains("ALTER TABLE pending_reports ADD COLUMN has_evidence_image INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE cached_phone_tags ADD COLUMN pending_danger_review INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE cached_phone_tags ADD COLUMN moderator_confirmed_danger INTEGER NOT NULL DEFAULT 0"))
    }

    @Test
    fun migration5To6AddsModeratorConfirmationTimestamp() {
        val migration = CallTagDatabase.MIGRATION_5_6
        assertEquals(5, migration.startVersion)
        assertEquals(6, migration.endVersion)

        val joined = runMigrationAndCaptureSql(migration).joinToString("\n")
        assertTrue(joined.contains("ALTER TABLE cached_phone_tags ADD COLUMN moderator_confirmed_at TEXT"))
    }

    @Test
    fun migration6To7AddsVerifiedNumbersAndScreeningMetadata() {
        val migration = CallTagDatabase.MIGRATION_6_7
        assertEquals(6, migration.startVersion)
        assertEquals(7, migration.endVersion)

        val joined = runMigrationAndCaptureSql(migration).joinToString("\n")
        assertTrue(joined.contains("CREATE TABLE IF NOT EXISTS `verified_numbers`"))
        assertTrue(joined.contains("ALTER TABLE cached_phone_tags ADD COLUMN contact_tag_count INTEGER NOT NULL DEFAULT 0"))
        assertTrue(joined.contains("ALTER TABLE call_screening_logs ADD COLUMN action_taken TEXT NOT NULL DEFAULT 'ALLOWED'"))
    }

    @Test
    fun migrationChainCoversVersion1Through7Continuously() {
        val chain = listOf(
            CallTagDatabase.MIGRATION_1_2,
            CallTagDatabase.MIGRATION_2_3,
            CallTagDatabase.MIGRATION_3_4,
            CallTagDatabase.MIGRATION_4_5,
            CallTagDatabase.MIGRATION_5_6,
            CallTagDatabase.MIGRATION_6_7
        )
        assertEquals(1, chain.first().startVersion)
        assertEquals(7, chain.last().endVersion)
        for (i in 0 until chain.size - 1) {
            assertEquals(chain[i].endVersion, chain[i + 1].startVersion)
        }
    }
}

