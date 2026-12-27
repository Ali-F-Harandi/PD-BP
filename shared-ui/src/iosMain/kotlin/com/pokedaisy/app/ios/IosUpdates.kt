package com.pokedaisy.app.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.UpdateList
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setValue
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Whether pokedaisy.com has a newer iPhone version. An app can't install itself here: the offer opens its release page,
 * and AltStore or SideStore does the rest. Main thread only.
 */
internal class IosUpdates(private val current: String) {
    /** The version on offer, until LATER. */
    var offer by mutableStateOf<String?>(null)
    var checking by mutableStateOf(false)
        private set

    /** [onNone] = nothing to offer: true when the site answered (this is the newest), false when it didn't. */
    fun check(betas: Boolean, onNone: (answered: Boolean) -> Unit = {}) {
        if (checking || current.isEmpty()) return
        val url = NSURL.URLWithString(UpdateList.URL) ?: return
        checking = true
        val request = NSMutableURLRequest.requestWithURL(url, cachePolicy = 1u, timeoutInterval = 10.0)
        request.setValue("PokeDaisy/$current", forHTTPHeaderField = "User-Agent")
        NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
            val ok = error == null && (response as? NSHTTPURLResponse)?.statusCode?.toInt() == 200
            val list = if (ok && data != null) NSString.create(data, NSUTF8StringEncoding)?.toString() else null
            dispatch_async(dispatch_get_main_queue()) {
                checking = false
                offer = list?.let { UpdateList.newest(it, "ios", current, betas) }
                if (offer == null) onNone(list != null)
            }
        }.resume()
    }
}
