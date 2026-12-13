@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.data.BestEffortReport
import com.pokedaisy.app.companion.data.BestEffortShareQueue
import com.pokedaisy.app.companion.data.BestEffortSharing
import com.pokedaisy.app.companion.data.Logs
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import okio.Path
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait

/** iOS transport for shared [BestEffortShareQueue]: posts queued Firestore documents via [NSURLSession]. */
internal object IosBestEffortShare {
    private val queue = dispatch_queue_create("com.pokedaisy.best-effort-share", null)
    private val appVersion: String
        get() = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0.0.0"

    fun sharing(filesDir: Path): BestEffortSharing = BestEffortSharing(appVersion) { report ->
        share(filesDir, report)
    }

    fun share(filesDir: Path, report: BestEffortReport) {
        if (BestEffortShareQueue.enqueue(filesDir, report, appVersion)) {
            flush(filesDir)
        }
    }

    fun flush(filesDir: Path) {
        if (!BestEffortShareQueue.hasQueued(filesDir)) return
        dispatch_async(queue) {
            BestEffortShareQueue.flush(filesDir, ::post)
        }
    }

    private fun post(json: String): String? {
        val url = NSURL.URLWithString(BestEffortShareQueue.ENDPOINT) ?: return "bad url"
        val req = NSMutableURLRequest.requestWithURL(url, cachePolicy = 1u, timeoutInterval = 10.0)
        req.setHTTPMethod("POST")
        req.setValue("application/json", forHTTPHeaderField = "Content-Type")
        val bytes = json.encodeToByteArray()
        req.setHTTPBody(bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) })
        var result: String? = "offline"
        val sem = dispatch_semaphore_create(0)
        NSURLSession.sharedSession.dataTaskWithRequest(req) { _, response, error ->
            result = when {
                error != null -> error.localizedDescription
                response is NSHTTPURLResponse -> {
                    val code = response.statusCode.toInt()
                    when {
                        code in 200..299 -> null
                        code in 400..499 -> {
                            Logs.i("best effort share refused: HTTP $code")
                            null
                        }
                        else -> "HTTP $code"
                    }
                }
                else -> "no response"
            }
            dispatch_semaphore_signal(sem)
        }.resume()
        dispatch_semaphore_wait(sem, DISPATCH_TIME_FOREVER)
        return result
    }
}
