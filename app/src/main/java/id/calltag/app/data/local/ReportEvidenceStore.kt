package id.calltag.app.data.local

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal const val MAX_REPORT_EVIDENCE_BYTES = 512 * 1024

class ReportEvidenceStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "report-evidence")

    suspend fun save(key: String, jpeg: ByteArray) = withContext(Dispatchers.IO) {
        require(jpeg.size in 1..MAX_REPORT_EVIDENCE_BYTES)
        check(directory.isDirectory || directory.mkdirs()) { "Lampiran tidak bisa disimpan di perangkat." }
        val file = fileFor(key)
        val output = file.startWrite()
        try {
            output.write(jpeg)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
        check(file.baseFile.length() == jpeg.size.toLong()) { "Lampiran tidak bisa disimpan di perangkat." }
    }

    suspend fun read(key: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = fileFor(key)
        try {
            file.openRead().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_REPORT_EVIDENCE_BYTES) return@withContext null
                    out.write(buffer, 0, read)
                }
                val bytes = out.toByteArray()
                if (bytes.isEmpty()) null else bytes
            }
        } catch (_: FileNotFoundException) {
            null
        }
    }

    suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        fileFor(key).delete()
    }

    suspend fun deleteUnused(attachedKeys: Set<String>) = withContext(Dispatchers.IO) {
        directory.listFiles()?.forEach { file ->
            val name = file.name.removeSuffix(".new").removeSuffix(".bak")
            val key = name.removeSuffix(".jpg")
            if (key !in attachedKeys) file.delete()
        }
    }

    private fun fileFor(key: String): AtomicFile {
        require(UUID.fromString(key).toString() == key)
        return AtomicFile(File(directory, "$key.jpg"))
    }
}
