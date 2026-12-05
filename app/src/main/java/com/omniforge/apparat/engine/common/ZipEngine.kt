package com.omniforge.apparat.engine.common

import android.content.Context
import android.net.Uri
import com.omniforge.apparat.core.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

data class ZipEntryInfo(
    val name: String,
    val uncompressedSize: Long,
    val isDirectory: Boolean,
    val isEncrypted: Boolean
)

data class ZipInspection(
    val entries: List<ZipEntryInfo>,
    val isEncrypted: Boolean,
    val totalUncompressedSize: Long
)

object ZipEngine {

    /** Deduplicates colliding filenames inside a ZIP archive (e.g. `photo.jpg` -> `photo (1).jpg`). */
    fun uniqueEntryName(desiredName: String, usedNames: MutableSet<String>): String {
        val clean = desiredName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "file" }
        if (usedNames.add(clean)) return clean
        val dot = clean.lastIndexOf('.')
        val base = if (dot > 0) clean.substring(0, dot) else clean
        val ext = if (dot > 0) clean.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = "$base ($counter)$ext"
            if (usedNames.add(candidate)) return candidate
            counter++
        }
    }

    /** Creates a ZIP archive from `(sourceFile, entryName)` pairs with optional AES-256 password. */
    fun createZipFromFiles(
        files: List<Pair<File, String>>,
        outFile: File,
        password: String? = null
    ): File {
        require(files.isNotEmpty()) { "Select at least one file to zip." }
        if (outFile.exists()) outFile.delete()

        val hasPassword = !password.isNullOrEmpty()
        val zipFile = if (hasPassword) ZipFile(outFile, password!!.toCharArray()) else ZipFile(outFile)
        val used = mutableSetOf<String>()

        for ((file, name) in files) {
            val entryName = uniqueEntryName(name, used)
            val params = ZipParameters().apply {
                compressionLevel = CompressionLevel.NORMAL
                fileNameInZip = entryName
                if (hasPassword) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            zipFile.addFile(file, params)
        }
        return outFile
    }

    fun inspectZipFile(zipFile: File): ZipInspection {
        val zf = ZipFile(zipFile)
        require(zf.isValidZipFile) { "Selected file is not a valid ZIP archive." }
        val headers = zf.fileHeaders
        val entries = headers.map { h ->
            ZipEntryInfo(
                name = h.fileName,
                uncompressedSize = h.uncompressedSize.coerceAtLeast(0L),
                isDirectory = h.isDirectory,
                isEncrypted = h.isEncrypted
            )
        }
        val encrypted = entries.any { it.isEncrypted }
        val total = entries.filterNot { it.isDirectory }.sumOf { it.uncompressedSize }
        return ZipInspection(entries, encrypted, total)
    }

    /** Extracts all non-directory entries safely into [outDir] with zip-slip protection. */
    fun extractZipFile(
        zipFile: File,
        outDir: File,
        password: String? = null
    ): List<File> {
        if (!outDir.exists()) outDir.mkdirs()
        val canonicalOutDir = outDir.canonicalFile
        val zf = if (!password.isNullOrEmpty()) ZipFile(zipFile, password.toCharArray()) else ZipFile(zipFile)
        require(zf.isValidZipFile) { "Selected file is not a valid ZIP archive." }

        val extracted = mutableListOf<File>()
        try {
            val headers = zf.fileHeaders.filterNot { it.isDirectory }
            val used = mutableSetOf<String>()
            for (header in headers) {
                val safeName = uniqueEntryName(header.fileName, used)
                val target = File(canonicalOutDir, safeName).canonicalFile
                require(target.path.startsWith(canonicalOutDir.path + File.separator)) {
                    "Unsafe path inside archive: ${header.fileName}"
                }
                zf.extractFile(header, canonicalOutDir.absolutePath, safeName)
                if (target.exists()) extracted += target
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                throw IllegalArgumentException("Wrong ZIP password. Please try again.")
            }
            throw e
        }
        return extracted
    }

    suspend fun createZip(
        context: Context,
        uris: List<Uri>,
        password: String? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(uris.isNotEmpty()) { "Select at least one file to compress." }
            val stagingDir = File(context.cacheDir, "zip_stage_${System.currentTimeMillis()}").apply { mkdirs() }
            val outFile = FileUtils.createTempOutputFile(context, "archive", ".zip")
            try {
                val staged = mutableListOf<Pair<File, String>>()
                uris.forEachIndexed { idx, uri ->
                    coroutineContext.ensureActive()
                    onProgress(0.05f + 0.55f * (idx.toFloat() / uris.size), "Reading file ${idx + 1} of ${uris.size}...")
                    val name = FileUtils.getFileName(context, uri)
                    val temp = File(stagingDir, "item_$idx")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(temp).use { output -> input.copyTo(output) }
                    } ?: error("Could not read $name")
                    staged += temp to name
                }
                onProgress(0.7f, "Compressing archive...")
                createZipFromFiles(staged, outFile, password?.takeIf { it.isNotEmpty() })
                onProgress(1f, "Done!")
                outFile
            } finally {
                stagingDir.deleteRecursively()
            }
        }
    }

    suspend fun inspectZip(context: Context, uri: Uri): Result<ZipInspection> = withContext(Dispatchers.IO) {
        runCatching {
            val tempZip = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.zip")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempZip).use { output -> input.copyTo(output) }
                } ?: error("Could not read ZIP file.")
                inspectZipFile(tempZip)
            } finally {
                tempZip.delete()
            }
        }
    }

    suspend fun extractZip(
        context: Context,
        uri: Uri,
        password: String? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.15f, "Reading archive...")
            val tempZip = File(context.cacheDir, "extract_src_${System.currentTimeMillis()}.zip")
            val outDir = File(context.cacheDir, "zip_extracted_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempZip).use { output -> input.copyTo(output) }
                } ?: error("Could not read ZIP file.")
                onProgress(0.5f, "Extracting files...")
                val files = extractZipFile(tempZip, outDir, password?.takeIf { it.isNotEmpty() })
                onProgress(1f, "Done!")
                files
            } finally {
                tempZip.delete()
            }
        }
    }
}
