package com.pokedaisy.app.ios

import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Opens a link in Safari or the app that owns it (Discord's, a blocked game's maker's page, ASK FOR SUPPORT's form).
 * The options / completion form: the old one-argument `openURL` does nothing and returns false in an app built
 * against the iOS 18 SDK. */
internal object IosUrls {
    fun open(url: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        val go = { UIApplication.sharedApplication.openURL(nsUrl, options = emptyMap<Any?, Any?>(), completionHandler = null) }
        if (NSThread.isMainThread) go() else dispatch_async(dispatch_get_main_queue()) { go() }
    }
}
