package io.github.dxkbroom.examples.satteri.playground

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.CookieJar

internal class JvmReaderPlatform(private val libraryFile: Path) : ReaderPlatform {
    private val libraryMutex = Mutex()
    private val transport = ReaderHttpTransport(createJvmReaderClient())

    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse =
        transport.fetch(url, maxBytes)

    override fun close() = transport.close()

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

internal fun createJvmReaderClient(): HttpClient =
    HttpClient(OkHttp) {
        configureReaderHttp()
        engine {
            config {
                followRedirects(false)
                followSslRedirects(false)
                cookieJar(CookieJar.NO_COOKIES)
                authenticator(Authenticator.NONE)
                proxyAuthenticator(Authenticator.NONE)
            }
        }
    }
