@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseCancel
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUserDefaults
import platform.darwin.NSObject

@Composable
internal actual fun rememberReaderPlatform(): ReaderPlatform = remember { IosReaderPlatform() }

private class IosReaderPlatform : ReaderPlatform {
    override suspend fun fetch(url: String, maxBytes: Int): ReaderHttpResponse {
        requireReaderUrl(url)
        requireReaderMaxBytes(maxBytes)
        return withTimeout(20_000) {
            suspendCancellableCoroutine { continuation ->
                val requestUrl = requireNotNull(NSURL.URLWithString(url)) { "Invalid GitHub URL" }
                val request = NSMutableURLRequest.requestWithURL(requestUrl)
                request.setValue(readerAccept(url), "Accept")
                request.setValue(readerUserAgent, "User-Agent")
                request.setValue("identity", "Accept-Encoding")
                val configuration =
                    NSURLSessionConfiguration.ephemeralSessionConfiguration().apply {
                        setHTTPCookieStorage(null)
                        setURLCredentialStorage(null)
                        setURLCache(null)
                        requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
                        timeoutIntervalForRequest = 10.0
                        timeoutIntervalForResource = 20.0
                    }
                val queue = NSOperationQueue().apply { maxConcurrentOperationCount = 1 }
                val delegate = BoundedReaderDelegate(maxBytes, continuation)
                val session = NSURLSession.sessionWithConfiguration(configuration, delegate, queue)
                val task = session.dataTaskWithRequest(request)
                continuation.invokeOnCancellation { session.invalidateAndCancel() }
                if (continuation.isActive) task.resume() else session.invalidateAndCancel()
            }
        }
    }

    override suspend fun readLibrary(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(readerLibraryKey)?.also {
            boundedReaderLibrary(it)
        }

    override suspend fun writeLibrary(value: String) {
        boundedReaderLibrary(value)
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.setObject(value, forKey = readerLibraryKey)
        check(defaults.stringForKey(readerLibraryKey) == value) {
            "Unable to save the GitHub library"
        }
    }
}

private class BoundedReaderDelegate(
    private val maxBytes: Int,
    private val continuation: CancellableContinuation<ReaderHttpResponse>,
) : NSObject(), NSURLSessionDataDelegateProtocol {
    private val chunks = mutableListOf<ByteArray>()
    private var total = 0
    private var failure: Throwable? = null

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (NSURLSessionResponseDisposition) -> Unit,
    ) {
        val length = didReceiveResponse.expectedContentLength
        if (length > maxBytes.toLong()) {
            failure = IllegalArgumentException("GitHub response exceeds $maxBytes bytes")
            completionHandler(NSURLSessionResponseCancel)
        } else {
            completionHandler(NSURLSessionResponseAllow)
        }
    }

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveData: NSData,
    ) {
        if (failure != null || !continuation.isActive) return
        val size = didReceiveData.length
        if (size > (maxBytes - total).toULong()) {
            failure = IllegalArgumentException("GitHub response exceeds $maxBytes bytes")
            dataTask.cancel()
            return
        }
        if (size == 0uL) return
        val bytes = didReceiveData.bytes?.reinterpret<ByteVar>()?.readBytes(size.toInt())
        if (bytes == null) {
            failure = IllegalStateException("Invalid GitHub response buffer")
            dataTask.cancel()
            return
        }
        chunks.add(bytes)
        total += bytes.size
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) {
        completionHandler(null)
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?,
    ) {
        try {
            if (!continuation.isActive) return
            val problem =
                failure
                    ?: didCompleteWithError?.let { IllegalStateException(it.localizedDescription) }
            if (problem != null) {
                continuation.resumeWithException(problem)
                return
            }
            val response = task.response as? NSHTTPURLResponse
            if (response == null) {
                continuation.resumeWithException(
                    IllegalStateException("Invalid GitHub HTTP response"),
                )
                return
            }
            val body = ByteArray(total)
            var offset = 0
            for (chunk in chunks) {
                chunk.copyInto(body, offset)
                offset += chunk.size
            }
            continuation.resume(ReaderHttpResponse(response.statusCode.toInt(), body))
        } finally {
            chunks.clear()
            session.finishTasksAndInvalidate()
        }
    }
}
