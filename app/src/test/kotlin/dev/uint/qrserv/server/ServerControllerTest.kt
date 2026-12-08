package dev.uint.qrserv.server

import dev.uint.qrserv.data.FileInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class ServerControllerTest {

    private lateinit var file: File
    private lateinit var info: FileInfo
    private val downloadsResumed = AtomicInteger()
    private val filesMissing = AtomicInteger()
    private val controller = ServerController(
        downloadStartedCallback = { _, resumed -> if (resumed) downloadsResumed.incrementAndGet() },
        downloadFinishedCallback = {},
        fileMissingCallback = { filesMissing.incrementAndGet() },
        fileUnreadableCallback = {},
        permissionDeniedCallback = {},
        serverGoneCallback = {},
    )

    @Before
    fun setUp() {
        file = File.createTempFile("qrserv", ".bin").apply { writeBytes(ByteArray(1234) { it.toByte() }) }
        info = FileInfo(name = "report.pdf", path = file.path, pathPart = file.parent!!, length = file.length())
    }

    @After
    fun tearDown() {
        controller.stop()
        file.delete()
    }

    private fun start() = controller.start(0, { info }, { true }, bindAddress = "127.0.0.1")

    private fun move(): Boolean = controller.restart(0, { info }, { true }, bindAddress = "127.0.0.1")

    /** Starts a new server and returns the listener of the one it replaced. */
    private fun restart(): FileServer.Listener {
        val replaced = controller.currentListener!!
        start()
        return replaced
    }

    private fun open(method: String, headers: Map<String, String> = emptyMap()): HttpURLConnection =
        (URL("http://127.0.0.1:${controller.port}/").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            headers.forEach(::setRequestProperty)
        }

    /** Polls [condition] until it holds or [timeout] passes, and returns its final value. */
    private fun await(timeout: Duration = 2.seconds, condition: () -> Boolean): Boolean {
        val deadline = TimeSource.Monotonic.markNow() + timeout
        while (!condition() && deadline.hasNotPassedNow()) Thread.sleep(10)
        return condition()
    }

    @Test
    fun replacedServerEndingADownloadLeavesTheNewOneCounted() {
        start()
        controller.currentListener!!.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        val replaced = restart()
        assertEquals(0, ServingState.activeTransfers.value)
        controller.currentListener!!.onDownloadStarted("127.0.0.2", PATH, resumed = true)
        replaced.onTransferEnded("127.0.0.2", PATH, resumed = false)
        assertEquals(1, ServingState.activeTransfers.value)
    }

    @Test
    fun segmentsFromOneClientCountAsOneDownload() {
        start()
        val listener = controller.currentListener!!
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = true)
        listener.onDownloadStarted("127.0.0.3", PATH, resumed = false)
        assertEquals(3, ServingState.activeTransfers.value)
        assertEquals(2, downloads())
        listener.onTransferEnded("127.0.0.2", PATH, resumed = false)
        assertEquals(2, downloads())
        listener.onTransferEnded("127.0.0.2", PATH, resumed = true)
        assertEquals(1, downloads())
        controller.stop()
        assertEquals(0, downloads())
    }

    @Test
    fun separateDownloadsFromOneClientAreCounted() {
        start()
        val listener = controller.currentListener!!
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = true)
        assertEquals(2, downloads())
        listener.onTransferEnded("127.0.0.2", PATH, resumed = false)
        listener.onTransferEnded("127.0.0.2", PATH, resumed = false)
        assertEquals(1, downloads())
    }

    @Test
    fun downloadsOfAnotherFileAreCountedSeparately() {
        start()
        val listener = controller.currentListener!!
        listener.onDownloadStarted("127.0.0.2", "/previous", resumed = false)
        listener.onDownloadStarted("127.0.0.3", PATH, resumed = false)
        assertEquals(1, downloads())
        assertEquals(ServingState.Downloads(active = 1, waiting = 0), ServingState.downloadsByPath.value["/previous"])
    }

    @Test
    fun movingARunningServerReplacesIt() {
        start()
        val before = controller.currentListener
        assertTrue(move())
        assertTrue(controller.isRunning)
        assertTrue(controller.currentListener !== before)
    }

    @Test
    fun movingAStoppedServerStartsNothing() {
        start()
        controller.stop()
        assertFalse(move())
        assertFalse(controller.isRunning)
    }

    @Test
    fun movingAfterAnErrorStartsNothing() {
        start()
        val failed = controller.currentListener!!
        failed.onFileMissing()
        assertFalse(move())
        assertTrue(controller.currentListener === failed)
        assertTrue(await { !controller.isRunning })
    }

    private fun downloads(): Int = ServingState.downloadsByPath.value[PATH]?.let { it.active + it.waiting } ?: 0

    private fun waiting(): Int = ServingState.downloadsByPath.value[PATH]?.waiting ?: 0

    @Test
    fun aQuietDownloadIsCountedAsWaiting() {
        start()
        val listener = controller.currentListener!!
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        listener.onDownloadStarted("127.0.0.3", PATH, resumed = false)
        listener.onTransferWaiting("127.0.0.2", PATH, resumed = false, waiting = true)
        assertEquals(ServingState.Downloads(active = 1, waiting = 1), ServingState.downloadsByPath.value[PATH])
        listener.onTransferWaiting("127.0.0.2", PATH, resumed = false, waiting = false)
        assertEquals(ServingState.Downloads(active = 2, waiting = 0), ServingState.downloadsByPath.value[PATH])
    }

    @Test
    fun aDownloadWithAPartStillSendingIsNotWaiting() {
        start()
        val listener = controller.currentListener!!
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = true)
        listener.onTransferWaiting("127.0.0.2", PATH, resumed = false, waiting = true)
        assertEquals(ServingState.Downloads(active = 1, waiting = 0), ServingState.downloadsByPath.value[PATH])
        listener.onTransferWaiting("127.0.0.2", PATH, resumed = true, waiting = true)
        assertEquals(ServingState.Downloads(active = 0, waiting = 1), ServingState.downloadsByPath.value[PATH])
    }

    @Test
    fun waitingIsNeverCountedBeyondTheTransfersRunning() {
        start()
        val listener = controller.currentListener!!
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        listener.onTransferWaiting("127.0.0.2", PATH, resumed = false, waiting = true)
        listener.onTransferWaiting("127.0.0.2", PATH, resumed = false, waiting = true)
        listener.onTransferEnded("127.0.0.2", PATH, resumed = false)
        assertEquals(0, downloads())
        listener.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        assertEquals(0, waiting())
        listener.onTransferWaiting("127.0.0.3", PATH, resumed = false, waiting = true)
        assertEquals(0, waiting())
    }

    @Test
    fun aReplacedServerCannotMarkDownloadsWaiting() {
        start()
        controller.currentListener!!.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        val replaced = restart()
        controller.currentListener!!.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        replaced.onTransferWaiting("127.0.0.2", PATH, resumed = false, waiting = true)
        assertEquals(0, waiting())
    }

    private companion object {
        const val PATH = "/shared/report.pdf"
    }

    @Test
    fun replacedServerErrorLeavesTheNewOneRunning() {
        start()
        val replaced = restart()
        replaced.onFileMissing()
        // Long enough for a wrongly deferred stop (200ms, then the engine's shutdown) to have landed.
        assertFalse(await(timeout = 1.seconds) { !controller.isRunning })
        assertEquals(0, filesMissing.get())
    }

    @Test
    fun currentServerErrorStopsIt() {
        start()
        controller.currentListener!!.onFileMissing()
        assertTrue(await { !controller.isRunning })
        assertEquals(1, filesMissing.get())
    }

    @Test
    fun stoppingMidDownloadClearsTheCount() {
        start()
        val stopped = controller.currentListener!!
        stopped.onDownloadStarted("127.0.0.2", PATH, resumed = false)
        controller.stop()
        assertEquals(0, ServingState.activeTransfers.value)
        stopped.onTransferEnded("127.0.0.2", PATH, resumed = false)
        assertEquals(0, ServingState.activeTransfers.value)
    }

    @Test
    fun downloadResumesOnTheRestartedServer() {
        start()
        val entityTag = open("HEAD").getHeaderField("ETag")
        restart()
        val connection = open("GET", mapOf("Range" to "bytes=1000-", "If-Range" to entityTag))
        assertEquals(206, connection.responseCode)
        assertEquals(file.readBytes().drop(1000), connection.inputStream.use { it.readBytes() }.toList())
        assertEquals(1, downloadsResumed.get())
        // The transfer ends just after the body is read, on the server's thread.
        await { ServingState.activeTransfers.value == 0 }
        assertEquals(0, ServingState.activeTransfers.value)
    }
}
