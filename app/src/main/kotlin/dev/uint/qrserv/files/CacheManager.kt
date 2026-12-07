package dev.uint.qrserv.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object CacheManager {
    /** Overlapping purges wait for each other, so none returns having deleted nothing. */
    private val mutex = Mutex()

    /** Deletes everything in [dir] except [keep], if given. */
    suspend fun deleteCache(dir: String, keep: String? = null) = withContext(Dispatchers.IO) {
        mutex.withLock {
            File(dir).listFiles()?.forEach { entity ->
                if (entity.path != keep) entity.deleteRecursively()
            }
        }
    }

    suspend fun deleteFiles(files: List<File>) = withContext(Dispatchers.IO) {
        mutex.withLock { files.forEach { it.deleteRecursively() } }
    }
}
