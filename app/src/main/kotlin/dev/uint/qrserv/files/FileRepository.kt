package dev.uint.qrserv.files

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import dev.uint.qrserv.data.ArchivedEntry
import dev.uint.qrserv.data.FileInfo
import dev.uint.qrserv.data.ImportProgress
import dev.uint.qrserv.data.ZipCompression
import dev.uint.qrserv.util.TokenGenerator
import dev.uint.qrserv.util.causeChain
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

sealed class ImportResult {
    data class Success(val fileInfo: FileInfo) : ImportResult()
    object EmptySelection : ImportResult()
    object FileGone : ImportResult()
    object DirectAccessPathMissing : ImportResult()
    /** The device ran out of room, either before the copy started or part-way through it. */
    object InsufficientStorage : ImportResult()
    object Canceled : ImportResult()
    object Incomplete : ImportResult()
    /** A picked file couldn't be read or archived, or shared text couldn't be written, other than [FileGone]. */
    data class SelectionFailed(val message: String) : ImportResult()
}

internal class IncompleteCopyException : IOException()

internal fun importFailureResult(error: Throwable): ImportResult = when {
    error is IncompleteCopyException -> ImportResult.Incomplete
    // Ahead of the FileNotFoundException check: opening the destination on a full disk fails with
    // exactly that exception, and it means no room rather than a file that went missing.
    isOutOfSpace(error) -> ImportResult.InsufficientStorage
    error is FileNotFoundException -> ImportResult.FileGone
    else -> ImportResult.SelectionFailed(error.toString())
}

/**
 * A full disk is an ErrnoException somewhere in the cause chain, matched on the stable "ENOSPC";
 * FileChannel.force() reports it as a plain IOException with only the strerror text.
 */
private fun isOutOfSpace(error: Throwable): Boolean =
    error.causeChain().any { cause ->
        val message = cause.message ?: return@any false
        "ENOSPC" in message || "No space left on device" in message
    }

/**
 * Reduces a provider-supplied name to a bare filename. Any app can supply it, so it may contain path
 * separators or be "." / "..". Backslashes go too, as the name can become a ZIP entry.
 */
internal fun sanitizePickedName(rawName: String): String {
    val base = rawName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .map { if (it.code < 0x20 || it.code == 0x7F) '_' else it }
        .joinToString("")
        .trim()
    return if (base.isEmpty() || base == "." || base == "..") "file" else base
}

/** Last line of defense behind [sanitizePickedName]: the write really does land inside [dir]. */
internal fun isContainedIn(file: File, dir: File): Boolean =
    runCatching { file.canonicalPath.startsWith(dir.canonicalPath + File.separator) }.getOrDefault(false)

private val PROGRESS_REPORT_INTERVAL = 100.milliseconds

internal const val SYNC_INTERVAL_BYTES = 32L * 1024 * 1024

/** Writes to [channel] not yet synced, counted across every copy into the same file. */
internal class DiskSync(val channel: FileChannel) {
    var unsynced = 0L
}

private const val MAX_KEPT_EXTENSION_BYTES = 16

/** A reported size can be out of date, so the file's own length wins; a pipe doesn't have one. */
internal fun expectedBytes(descriptorLength: Long, reportedSize: Long): Long =
    if (descriptorLength >= 0) descriptorLength else reportedSize

/** A provider stopping early just looks like the end of the file. */
internal fun checkFullyCopied(copied: Long, expected: Long) {
    if (copied < expected) throw IncompleteCopyException()
}

internal fun prefixedEntryName(tag: String, name: String): String = entryNameWithin("${tag}_", name)

internal fun fittedEntryName(name: String): String = entryNameWithin("", name)

private fun entryNameWithin(prefix: String, name: String): String {
    if (fitsFileName(prefix + name)) return prefix + name
    val extension = name.substringAfterLast('.', "")
        .takeIf { it.isNotEmpty() && it.toByteArray(Charsets.UTF_8).size < MAX_KEPT_EXTENSION_BYTES }
        ?.let { ".$it" }
        .orEmpty()
    val stem = name.removeSuffix(extension)
    val kept = StringBuilder(prefix)
    var bytes = (prefix + extension).toByteArray(Charsets.UTF_8).size
    var index = 0
    while (index < stem.length) {
        val codePoint = stem.codePointAt(index)
        val character = String(Character.toChars(codePoint))
        bytes += character.toByteArray(Charsets.UTF_8).size
        if (bytes > MAX_FILE_NAME_BYTES) break
        kept.append(character)
        index += character.length
    }
    return kept.append(extension).toString()
}

/**
 * Copies [input] to [output], reporting the running total at most every [PROGRESS_REPORT_INTERVAL].
 * [disk] is synced every [SYNC_INTERVAL_BYTES] alongside the copy, so the total follows what has reached it.
 */
internal suspend fun copyWithProgress(
    input: InputStream,
    output: OutputStream,
    onData: () -> Unit = {},
    disk: DiskSync? = null,
    onBytesCopied: (bytesCopied: Long) -> Unit,
): Long = withContext(Dispatchers.IO) {
    val buffer = ByteArray(64 * 1024)
    var copied = 0L
    var sync: Deferred<Unit>? = null
    var lastReport: TimeSource.Monotonic.ValueTimeMark? = null
    while (true) {
        ensureActive()
        val read = input.read(buffer)
        if (read == -1) break
        onData()
        output.write(buffer, 0, read)
        copied += read
        if (disk != null) {
            disk.unsynced += read
            if (disk.unsynced >= SYNC_INTERVAL_BYTES) {
                sync?.await()
                output.flush()
                sync = async { disk.channel.force(false) }
                disk.unsynced = 0
            }
        }
        if (lastReport == null || lastReport.elapsedNow() >= PROGRESS_REPORT_INTERVAL) {
            onBytesCopied(copied)
            lastReport = TimeSource.Monotonic.markNow()
        }
    }
    copied
}

internal fun zipOutputStream(output: OutputStream, compression: ZipCompression): ZipOutputStream =
    LargeBufferZipOutputStream(BufferedOutputStream(output, 64 * 1024)).apply { setLevel(compression.level) }

private class LargeBufferZipOutputStream(output: OutputStream) : ZipOutputStream(output) {
    init {
        buf = ByteArray(64 * 1024)
    }
}

private const val MAX_FILE_NAME_BYTES = 255

internal fun fitsFileName(name: String): Boolean = name.toByteArray(Charsets.UTF_8).size <= MAX_FILE_NAME_BYTES

internal fun multiFileProgress(filesDone: Int, totalFiles: Int, bytesCopied: Long, totalBytes: Long?): ImportProgress =
    if (totalBytes != null) {
        ImportProgress(filesDone, totalFiles, bytesCopied, totalBytes)
    } else {
        ImportProgress(filesDone, totalFiles, filesDone.toLong(), totalFiles.toLong())
    }

/** A file to import: a link read during the import, or one opened beforehand while it was readable. */
sealed interface ImportSource {
    data class Link(val uri: Uri) : ImportSource

    class Opened(val name: String, val size: Long?, val descriptor: AssetFileDescriptor) : ImportSource, Closeable {
        override fun close() = descriptor.close()
    }
}

class FileRepository(private val context: Context) {

    companion object {
        val DIRECT_ACCESS_ROOT: String = Environment.getExternalStorageDirectory()?.path ?: "/storage/emulated/0"
    }

    fun pickerDir(): String = File(context.cacheDir, "file_picker").apply { mkdirs() }.path

    fun directModeDetect(path: String): Boolean = path.startsWith(DIRECT_ACCESS_ROOT)

    /** A content:// URI's display name, already sanitized, and size. */
    private fun resolveUriMeta(resolver: ContentResolver, uri: Uri): Pair<String, Long?> {
        var name = uri.lastPathSegment ?: "file"
        var size: Long? = null
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx).takeIf { it >= 0 }
            }
        }
        return sanitizePickedName(name) to size
    }

    private fun makeRoomFor(dir: File, bytes: Long): Boolean {
        val storage = context.getSystemService(StorageManager::class.java)
        return try {
            val volume = storage.getUuidForPath(dir)
            if (storage.getAllocatableBytes(volume) < bytes) return false
            storage.allocateBytes(volume, bytes)
            true
        } catch (_: IOException) {
            dir.usableSpace >= bytes
        }
    }

    private fun metaOf(resolver: ContentResolver, source: ImportSource): Pair<String, Long?> = when (source) {
        is ImportSource.Link -> resolveUriMeta(resolver, source.uri)
        is ImportSource.Opened -> source.name to source.size
    }

    private fun openOf(resolver: ContentResolver, source: ImportSource): AssetFileDescriptor? = when (source) {
        is ImportSource.Link -> resolver.openAssetFileDescriptor(source.uri, "r")
        is ImportSource.Opened -> source.descriptor
    }

    /** Opens [uris] and reads their names and sizes now; any that can't be opened stay links. */
    suspend fun openNow(uris: List<Uri>): List<ImportSource> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        uris.map { uri ->
            async {
                runCatching {
                    val (name, size) = resolveUriMeta(resolver, uri)
                    resolver.openAssetFileDescriptor(uri, "r")?.let { ImportSource.Opened(name, size, it) }
                }.getOrNull() ?: ImportSource.Link(uri)
            }
        }.awaitAll()
    }

    /** Imports files picked via the system document picker or received via a share intent. */
    suspend fun importUris(
        uris: List<Uri>,
        compression: ZipCompression = ZipCompression.NONE,
        control: ImportControl = ImportControl(),
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportResult = importSources(uris.map(ImportSource::Link), compression, control, onProgress)

    /** As [importUris], closing any [ImportSource.Opened] once done. */
    suspend fun importSources(
        sources: List<ImportSource>,
        compression: ZipCompression = ZipCompression.NONE,
        control: ImportControl = ImportControl(),
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportResult = try {
        copySources(sources, compression, control, onProgress)
    } finally {
        sources.forEach { (it as? ImportSource.Opened)?.close() }
    }

    private suspend fun copySources(
        sources: List<ImportSource>,
        compression: ZipCompression,
        control: ImportControl,
        onProgress: (ImportProgress) -> Unit,
    ): ImportResult = withContext(Dispatchers.IO) {
        if (sources.isEmpty()) return@withContext ImportResult.EmptySelection

        val dir = File(pickerDir())
        val resolver = context.contentResolver

        if (sources.size == 1) {
            val source = sources.first()
            val (fullName, reportedSize) = runCatching { metaOf(resolver, source) }
                .getOrElse { return@withContext importFailureResult(it) }
            val rawName = fittedEntryName(fullName)
            val size = reportedSize ?: 0L
            val destFile = File(dir, rawName).takeUnless { it.exists() }
                ?: File(dir, prefixedEntryName(TokenGenerator.generate("0123456789ABCDEF", 6), rawName))
            if (!isContainedIn(destFile, dir)) {
                return@withContext ImportResult.SelectionFailed("Rejected file name: $rawName")
            }
            // A byte-for-byte copy, so fail now rather than after filling the disk.
            if (size > 0 && !makeRoomFor(dir, size)) return@withContext ImportResult.InsufficientStorage
            var totalBytes = 0L
            var finalBytes = 0L
            val partFile = File(dir, ".${TokenGenerator.generate("0123456789ABCDEF", 8)}.part")
            val copyResult = runCatching {
                openOf(resolver, source)?.use { descriptor ->
                    // Before the copy, so a file still growing isn't taken for a short one.
                    val expected = expectedBytes(descriptor.length, size)
                    totalBytes = expected
                    descriptor.createInputStream().use { input ->
                        control.attach(input)
                        FileOutputStream(partFile).use { output ->
                            // Without a size, only the indeterminate indicator shows.
                            val disk = DiskSync(output.channel).takeIf { totalBytes > 0 }
                            finalBytes = copyWithProgress(input, output, control::dataArrived, disk) { copied ->
                                if (totalBytes > 0) onProgress(ImportProgress(0, 1, copied, totalBytes))
                            }
                        }
                        checkFullyCopied(finalBytes, expected)
                    }
                } ?: throw FileNotFoundException()
                currentCoroutineContext().ensureActive()
                if (!partFile.renameTo(destFile)) throw IOException("Couldn't move the file into place")
            }
            copyResult.onFailure { error ->
                partFile.delete()
                return@withContext importFailureResult(error)
            }
            if (totalBytes > 0) onProgress(ImportProgress(1, 1, finalBytes.coerceAtLeast(totalBytes), totalBytes))
            return@withContext finalizeSelection(rawName, destFile.path, dir.path)
        }

        // Multiple files stream straight into the archive.
        val usedNames = mutableSetOf<String>()
        val archiveName = TokenGenerator.generate("1234567890ABCDEF", 8) + ".zip"
        val archiveFile = File(dir, archiveName)
        val archivedEntries = mutableListOf<ArchivedEntry>()

        // Sizes up front, so progress counts bytes rather than files.
        val metas = try {
            coroutineScope {
                sources.map { source -> async { source to metaOf(resolver, source) } }.awaitAll()
            }
        } catch (e: Exception) {
            return@withContext importFailureResult(e)
        }
        val reportedBytes = metas.sumOf { (_, meta) -> meta.second ?: 0L }
        if (reportedBytes > 0 && !makeRoomFor(dir, reportedBytes)) return@withContext ImportResult.InsufficientStorage
        val totalBytes = reportedBytes.takeIf { total -> total > 0 && metas.all { (_, meta) -> meta.second != null } }
        var bytesCopiedSoFar = 0L

        try {
            FileOutputStream(archiveFile).use { file ->
                // Its own block, so the file still closes if closing the ZIP fails on a full disk.
                zipOutputStream(file, compression).use { zos ->
                    val disk = DiskSync(file.channel)
                    for ((index, entry) in metas.withIndex()) {
                        val (source, meta) = entry
                        val (rawName, size) = meta
                        var finalName = fittedEntryName(rawName)
                        // Ignoring case, as a case-insensitive file system would have one overwrite the other.
                        if (!usedNames.add(finalName.lowercase())) {
                            finalName = prefixedEntryName(TokenGenerator.generate("0123456789ABCDEF", 6), rawName)
                            usedNames.add(finalName.lowercase())
                        }
                        val base = bytesCopiedSoFar
                        control.startingFile()
                        openOf(resolver, source)?.use { descriptor ->
                            val expected = expectedBytes(descriptor.length, size ?: 0L)
                            descriptor.createInputStream().use { input ->
                                control.attach(input)
                                zos.putNextEntry(ZipEntry(finalName))
                                bytesCopiedSoFar = base + copyWithProgress(input, zos, control::dataArrived, disk) { copied ->
                                    onProgress(multiFileProgress(index, sources.size, base + copied, totalBytes))
                                }
                                zos.closeEntry()
                                checkFullyCopied(bytesCopiedSoFar - base, expected)
                            }
                        } ?: throw FileNotFoundException()
                        archivedEntries.add(ArchivedEntry(finalName, bytesCopiedSoFar - base))
                        onProgress(multiFileProgress(index + 1, sources.size, bytesCopiedSoFar, totalBytes))
                    }
                }
            }
        } catch (e: Exception) {
            archiveFile.delete()
            return@withContext importFailureResult(e)
        }

        ImportResult.Success(
            FileInfo(
                name = archiveName,
                path = archiveFile.path,
                pathPart = dir.path,
                length = archiveFile.length(),
                archived = archivedEntries,
            ),
        )
    }

    /** Imports a single file already on disk, selected via the Direct Access Mode browser. */
    suspend fun importDirectAccessFile(path: String): ImportResult = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists()) return@withContext ImportResult.DirectAccessPathMissing

        finalizeSelection(file.name, file.path, file.parent ?: DIRECT_ACCESS_ROOT)
    }

    /** Writes shared plain text (e.g. a URL shared from another app) to a generated .txt file and imports it. */
    suspend fun importSharedText(text: String): ImportResult = withContext(Dispatchers.IO) {
        val dir = File(pickerDir())
        val fileName = TokenGenerator.generate("1234567890ABCDEF", 8) + ".txt"
        val destFile = File(dir, fileName)

        try {
            destFile.writeText(text)
        } catch (e: Exception) {
            return@withContext importFailureResult(e)
        }

        finalizeSelection(fileName, destFile.path, dir.path)
    }

    /** Finalizes a single-file selection (multi-file selections are archived directly in [importUris]). */
    private fun finalizeSelection(name: String, path: String, pickerDirPath: String): ImportResult {
        val f = File(path)
        if (!f.exists()) return ImportResult.FileGone
        return ImportResult.Success(
            FileInfo(
                name = name,
                path = path,
                pathPart = f.parent ?: pickerDirPath,
                length = f.length(),
                archived = emptyList(),
            ),
        )
    }

    /** Unsorted listing for the Direct Access Mode file browser UI, which applies its own order. */
    fun listDirectory(path: String): List<File> {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()?.toList() ?: emptyList()
    }
}
