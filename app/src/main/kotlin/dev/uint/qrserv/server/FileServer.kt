package dev.uint.qrserv.server

import dev.uint.qrserv.data.FileInfo
import dev.uint.qrserv.util.closeQuietly
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.request.path
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val TRANSFER_STALL_TIMEOUT = 5.minutes

private val TRANSFER_WAITING_AFTER = 30.seconds

private const val TRANSFER_CHUNK_BYTES = 64 * 1024

class FileServer(
    private val port: Int,
    private val bindAddress: String?,
    private val fileInfoProvider: () -> FileInfo?,
    private val hasStoragePermission: (String) -> Boolean,
    private val listener: Listener,
    private val stallTimeout: Duration = TRANSFER_STALL_TIMEOUT,
    private val waitingAfter: Duration = TRANSFER_WAITING_AFTER,
) {

    interface Listener {
        fun onDownloadStarted(remoteIp: String, path: String, resumed: Boolean)
        fun onDownloadFinished(remoteIp: String)

        /** Paired with every [onDownloadStarted], whether the transfer completed or not. */
        fun onTransferEnded(remoteIp: String, path: String, resumed: Boolean)
        fun onTransferWaiting(remoteIp: String, path: String, resumed: Boolean, waiting: Boolean)
        fun onServerGone()
        fun onFileMissing()
        fun onFileUnreadable(error: IOException)
        fun onPermissionDenied()
    }

    private var server: EmbeddedServer<*, *>? = null

    private val scope = CoroutineScope(SupervisorJob())

    @Volatile
    private var running = false

    // Per client: a multi-connection downloader can finish the last segment before the others, and cancels
    // segments on purpose once they meet (Chrome does both), so "finished" waits for the client's last
    // transfer in flight.
    private class ClientTransfers(var active: Int = 0, var reachedEnd: Boolean = false, var cutByStop: Boolean = false, var stalled: Boolean = false)

    private val clientTransfers = HashMap<String, ClientTransfers>()

    private val engineFailureHandler = CoroutineExceptionHandler { _, _ ->
        if (running) listener.onServerGone()
    }

    var listeningPort: Int = 0
        private set

    fun start() {
        val embedded = scope.embeddedServer(
            CIO,
            port = port,
            host = bindAddress ?: "0.0.0.0",
            parentCoroutineContext = engineFailureHandler,
        ) {
            routing {
                route("{...}") {
                    get { serve(call, headOnly = false) }
                    head { serve(call, headOnly = true) }
                    handle {
                        call.response.header(HttpHeaders.Allow, "GET, HEAD")
                        call.respondText("", status = HttpStatusCode.MethodNotAllowed)
                    }
                }
            }
        }
        try {
            embedded.start(wait = false)
            listeningPort = runBlocking { embedded.engine.resolvedConnectors().first().port }
        } catch (error: Exception) {
            embedded.stop(gracePeriodMillis = 0, timeoutMillis = 200)
            scope.cancel()
            throw error
        }
        server = embedded
        running = true
    }

    // A request can outlive its file; reporting that would stop the share that replaced it.
    private fun isStillShared(info: FileInfo?): Boolean = fileInfoProvider()?.path == info?.path

    private suspend fun serve(call: ApplicationCall, headOnly: Boolean) {
        // Not remoteHost: that resolves the client's name with a blocking reverse DNS lookup.
        val remoteIp = call.request.origin.remoteAddress

        val info = fileInfoProvider()
        if (info != null && !pathMatchesFile(call.request.path(), info.name)) {
            call.respondText("", status = HttpStatusCode.NotFound)
            return
        }
        val file = info?.path?.takeIf { it.isNotEmpty() }?.let { File(it) }

        // Before exists(): without MANAGE_EXTERNAL_STORAGE, exists() is false too.
        if (info != null && file != null && !hasStoragePermission(info.path)) {
            if (isStillShared(info)) listener.onPermissionDenied()
            call.respondText("", status = HttpStatusCode.Forbidden)
            return
        }

        if (info == null || file == null || !file.exists()) {
            if (isStillShared(info)) listener.onFileMissing()
            call.respondText("", status = HttpStatusCode.NotFound)
            return
        }

        // Doubles as the readability probe. Not in withContext: CIO already runs handlers on Dispatchers.IO,
        // and a canceled withContext could drop the opened stream unclosed.
        val (stream, length) = try {
            openWithLength(file)
        } catch (error: IOException) {
            if (isStillShared(info)) listener.onFileUnreadable(error)
            call.respondText("", status = HttpStatusCode.InternalServerError)
            return
        }

        try {
            val entityTag = entityTag(file, length)
            call.response.header("Content-Disposition", contentDispositionHeader(info.name))
            call.response.header("X-Content-Type-Options", "nosniff")
            call.response.header(HttpHeaders.AcceptRanges, "bytes")
            call.response.header(HttpHeaders.ETag, entityTag)

            if (!ifMatchMatches(call.request.headers[HttpHeaders.IfMatch], entityTag)) {
                call.respondText("", status = HttpStatusCode.PreconditionFailed)
                return
            }

            if (headOnly) {
                call.respond(object : OutgoingContent.NoContent() {
                    override val contentType = ContentType.Application.OctetStream
                    override val contentLength: Long = length
                })
                return
            }

            val requested = call.request.headers[HttpHeaders.Range]?.takeIf {
                rangeValidated(call.request.headers[HttpHeaders.IfRange], call.request.headers[HttpHeaders.IfMatch], entityTag)
            }
            val range = when (val parsed = byteRange(requested, length)) {
                ByteRange.Full -> null
                is ByteRange.Partial -> parsed
                ByteRange.Unsatisfiable -> {
                    call.response.header(HttpHeaders.ContentRange, "bytes */$length")
                    call.respondText("", status = HttpStatusCode.RequestedRangeNotSatisfiable)
                    return
                }
            }
            val start = range?.start ?: 0L
            val end = range?.end ?: (length - 1)
            if (range != null) {
                call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$length")
                try {
                    // Already on Dispatchers.IO under CIO; safe to wrap here, as the stream is inside the try
                    // that closes it.
                    withContext(Dispatchers.IO) { stream.channel.position(start) }
                } catch (error: IOException) {
                    if (isStillShared(info)) listener.onFileUnreadable(error)
                    call.respondText("", status = HttpStatusCode.InternalServerError)
                    return
                }
            }

            listener.onDownloadStarted(remoteIp, info.path, resumed = start > 0)
            synchronized(clientTransfers) {
                val client = clientTransfers.getOrPut(remoteIp, ::ClientTransfers)
                client.active++
                // Asking again after a stall is the resume.
                client.stalled = false
            }
            var sent = false
            var stalled = false
            var waiting = false
            fun setWaiting(value: Boolean) {
                waiting = value
                listener.onTransferWaiting(remoteIp, info.path, resumed = start > 0, waiting = value)
            }
            try {
                val body = LimitedInputStream(stream, end - start + 1)
                watchProgress(body, onWaiting = ::setWaiting, onStalled = { stalled = true }) {
                    call.respond(object : OutgoingContent.WriteChannelContent() {
                        override val status = if (range != null) HttpStatusCode.PartialContent else HttpStatusCode.OK
                        override val contentType = ContentType.Application.OctetStream
                        override val contentLength = end - start + 1
                        override suspend fun writeTo(channel: ByteWriteChannel) {
                            val buffer = ByteArray(TRANSFER_CHUNK_BYTES)
                            while (true) {
                                val read = body.read(buffer)
                                if (read == -1) break
                                channel.writeFully(buffer, 0, read)
                                channel.flush()
                            }
                            if (body.remaining > 0) throw IOException("File got shorter during the transfer")
                        }
                    })
                    // respond() throws on an incomplete transfer.
                    sent = true
                }
            } finally {
                try {
                    val reachedEnd = sent && end == length - 1
                    if (clientTransferEnded(remoteIp, reachedEnd, cutByStop = !sent && !running, stalled = stalled)) {
                        listener.onDownloadFinished(remoteIp)
                    }
                } finally {
                    if (waiting) setWaiting(false)
                    listener.onTransferEnded(remoteIp, info.path, resumed = start > 0)
                }
            }
        } finally {
            stream.closeQuietly()
        }
    }

    private suspend fun watchProgress(
        body: LimitedInputStream,
        onWaiting: (Boolean) -> Unit,
        onStalled: () -> Unit,
        respond: suspend () -> Unit,
    ) = coroutineScope {
        val watchdog = launch {
            val checkEvery = minOf(waitingAfter, stallTimeout) / 10
            var last = body.remaining
            var lastProgress = TimeSource.Monotonic.markNow()
            var waiting = false
            while (true) {
                delay(checkEvery)
                if (body.remaining != last) {
                    last = body.remaining
                    lastProgress = TimeSource.Monotonic.markNow()
                    if (waiting) {
                        waiting = false
                        onWaiting(false)
                    }
                    continue
                }
                val quiet = lastProgress.elapsedNow()
                if (quiet >= stallTimeout) {
                    onStalled()
                    this@coroutineScope.cancel()
                } else if (!waiting && quiet >= waitingAfter) {
                    waiting = true
                    onWaiting(true)
                }
            }
        }
        respond()
        watchdog.cancel()
    }

    /**
     * True if this was [remoteIp]'s last transfer in flight and one of them sent the end of the file,
     * unless one was cut short by the server stopping or the client stalling.
     */
    private fun clientTransferEnded(remoteIp: String, reachedEnd: Boolean, cutByStop: Boolean, stalled: Boolean): Boolean =
        synchronized(clientTransfers) {
            val client = clientTransfers.getValue(remoteIp)
            client.reachedEnd = client.reachedEnd || reachedEnd
            client.cutByStop = client.cutByStop || cutByStop
            client.stalled = client.stalled || stalled
            if (--client.active > 0) return false
            clientTransfers.remove(remoteIp)
            client.reachedEnd && !client.cutByStop && !client.stalled
        }

    fun stop() {
        running = false
        server?.stop(gracePeriodMillis = 0, timeoutMillis = 200)
        server = null
        scope.cancel()
    }
}

/**
 * Opens [file] and measures it through the same descriptor, so Content-Length can't disagree with
 * the bytes sent if the file is replaced or resized in between (unlike File.length()).
 */
private fun openWithLength(file: File): Pair<FileInputStream, Long> {
    val stream = FileInputStream(file)
    return try {
        stream to stream.channel.size()
    } catch (error: IOException) {
        stream.close()
        throw error
    }
}

private const val Rfc5987AttrChars =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!#$&+-.^_`|~"

private fun rfc5987Encode(name: String): String =
    name.toByteArray(Charsets.UTF_8).joinToString("") { byte ->
        val char = byte.toInt().toChar()
        if (char.code < 128 && Rfc5987AttrChars.contains(char)) char.toString() else "%%%02X".format(byte.toInt() and 0xFF)
    }

/** Drops anything a client could read as a path (including Windows backslashes) rather than a name. */
private fun sanitizeFileName(name: String): String {
    val flattened = name.map { if (it == '/' || it == '\\') '_' else it }.joinToString("")
    return if (flattened.isBlank() || flattened == "." || flattened == "..") "download" else flattened
}

internal fun contentDispositionHeader(rawName: String): String {
    val name = sanitizeFileName(rawName)
    // Non-printable-ASCII (CR/LF included) can't go in filename; filename* carries the real name.
    val asciiFallback = name
        .map { if (it.code in 0x20..0x7E) it else '_' }
        .joinToString("")
        .replace("\"", "\\\"")
    return "attachment; filename=\"$asciiFallback\"; filename*=UTF-8''${rfc5987Encode(name)}"
}
