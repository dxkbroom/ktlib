package io.github.dxkbroom.examples.satteri.playground

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal class JvmReaderPlatform(private val libraryFile: Path) : ReaderPlatform {
    private val libraryMutex = Mutex()

    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse {
        requireReaderUrl(url)
        requireReaderMaxBytes(maxBytes)
        return withTimeout(20_000) {
            coroutineScope {
                suspendCancellableCoroutine { continuation ->
                    val activeConnection = AtomicReference<HttpURLConnection?>(null)
                    continuation.invokeOnCancellation { activeConnection.get()?.disconnect() }
                    launch(Dispatchers.IO) {
                        if (!continuation.isActive) return@launch
                        try {
                            val connection = URI(url).toURL().openConnection() as HttpURLConnection
                            activeConnection.set(connection)
                            try {
                                if (!continuation.isActive) return@launch
                                connection.instanceFollowRedirects = false
                                connection.connectTimeout = 10_000
                                connection.readTimeout = 10_000
                                connection.requestMethod = "GET"
                                connection.useCaches = false
                                connection.setRequestProperty("Accept", readerAccept(url))
                                connection.setRequestProperty("Accept-Encoding", "identity")
                                connection.setRequestProperty("User-Agent", readerUserAgent)
                                val status = connection.responseCode
                                require(status in 100..599) {
                                    "Invalid GitHub HTTP response status"
                                }
                                val expected = connection.contentLengthLong
                                require(expected < 0 || expected <= maxBytes.toLong()) {
                                    "GitHub response exceeds $maxBytes bytes"
                                }
                                val stream =
                                    if (status in 200..299) connection.inputStream
                                    else connection.errorStream
                                val bytes =
                                    stream?.use { readBounded(it, maxBytes, "GitHub response") }
                                        ?: ByteArray(0)
                                if (continuation.isActive)
                                    continuation.resume(ReaderHttpResponse(status, bytes))
                            } finally {
                                activeConnection.compareAndSet(connection, null)
                                connection.disconnect()
                            }
                        } catch (failure: Throwable) {
                            if (continuation.isActive) continuation.resumeWithException(failure)
                        }
                    }
                }
            }
        }
    }

    override suspend fun readLibrary(): String? = libraryMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                Files.newInputStream(libraryFile).use {
                    readBounded(it, readerLibraryMaxBytes, "Saved library")
                        .decodeToString(throwOnInvalidSequence = true)
                }
            } catch (_: NoSuchFileException) {
                null
            }
        }
    }

    override suspend fun writeLibrary(value: String) {
        val bytes = boundedReaderLibrary(value)
        libraryMutex.withLock {
            withContext(Dispatchers.IO) {
                val directory = libraryFile.parent
                Files.createDirectories(directory)
                val temporary = Files.createTempFile(directory, "reader-library-", ".tmp")
                try {
                    Files.write(temporary, bytes)
                    try {
                        Files.move(temporary, libraryFile, ATOMIC_MOVE, REPLACE_EXISTING)
                    } catch (_: AtomicMoveNotSupportedException) {
                        Files.move(temporary, libraryFile, REPLACE_EXISTING)
                    }
                } finally {
                    Files.deleteIfExists(temporary)
                }
            }
        }
    }
}

private fun readBounded(stream: InputStream, maxBytes: Int, subject: String): ByteArray {
    val output = ByteArrayOutputStream(minOf(8192, maxBytes))
    val chunk = ByteArray(8192)
    while (true) {
        val count = stream.read(chunk)
        if (count < 0) return output.toByteArray()
        require(count <= maxBytes - output.size()) { "$subject exceeds $maxBytes bytes" }
        if (count > 0) output.write(chunk, 0, count)
    }
}
