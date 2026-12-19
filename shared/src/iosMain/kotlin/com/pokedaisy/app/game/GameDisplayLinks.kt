@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.pokedaisy.app.game

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.autoreleasepool
import platform.CoreFoundation.CFRunLoopGetCurrent
import platform.CoreFoundation.CFRunLoopPerformBlock
import platform.CoreFoundation.CFRunLoopRef
import platform.CoreFoundation.CFRunLoopWakeUp
import platform.CoreFoundation.kCFRunLoopCommonModes
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSDefaultRunLoopMode
import platform.Foundation.NSMachPort
import platform.Foundation.NSQualityOfServiceUserInteractive
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runMode
import platform.QuartzCore.CADisplayLink
import platform.QuartzCore.CAFrameRateRangeMake
import platform.darwin.NSObject
import kotlin.concurrent.Volatile

/** False in the iOS unit tests, which drive presentation by hand through the view's delegate. */
@Volatile internal var gameDisplayLinks = true

/** CADisplayLink's target: a selector needs an Objective-C object. */
private class DisplayLinkTarget(private val onTick: (CADisplayLink) -> Unit) : NSObject() {
    @ObjCAction
    fun tick(link: CADisplayLink) = onTick(link)
}

private fun displayLink(target: DisplayLinkTarget): CADisplayLink =
    CADisplayLink.displayLinkWithTarget(target, NSSelectorFromString("tick:")).also {
        it.preferredFrameRateRange = CAFrameRateRangeMake(GAME_HZ, GAME_HZ, GAME_HZ)
    }

private const val GAME_HZ = 60f

/** A 60 Hz display link on the main run loop (input polling). Main thread only. */
internal class MainDisplayLink(onTick: (CADisplayLink) -> Unit) {
    private val target = DisplayLinkTarget(onTick)
    private var link: CADisplayLink? = null

    var running: Boolean = false
        set(value) {
            field = value
            val current = link ?: if (value) displayLink(target).also {
                it.addToRunLoop(NSRunLoop.mainRunLoop, NSRunLoopCommonModes)
                link = it
            } else return
            current.paused = !value
        }

    fun close() {
        link?.invalidate()
        link = null
    }
}

/**
 * A thread of its own with a 60 Hz display link on its run loop, so the game's ticks and drawing never wait for the main
 * thread (Compose's companion, HUD, layout). [running] may be set from any thread; the thread never blocks on main, so
 * [close] can join it from main.
 */
internal class DisplayLinkThread(name: String, onTick: (CADisplayLink) -> Unit) {
    private val target = DisplayLinkTarget { link -> autoreleasepool { onTick(link) } }
    private val state = NSCondition()
    private var runLoop: CFRunLoopRef? = null
    private var finished = false
    @Volatile private var stopping = false

    /** Read by the tick as well, so a stop takes effect before the run loop has paused the link. */
    @Volatile var running: Boolean = false
        set(value) {
            field = value
            perform { it.paused = !running }
        }

    private var link: CADisplayLink? = null

    private val thread = NSThread {
        val link = displayLink(target)
        link.paused = true
        link.addToRunLoop(NSRunLoop.currentRunLoop, NSRunLoopCommonModes)
        // A port keeps the run loop waiting (not spinning) while the link is paused.
        NSRunLoop.currentRunLoop.addPort(NSMachPort.port(), NSDefaultRunLoopMode)
        this.link = link
        state.lock()
        runLoop = CFRunLoopGetCurrent()
        state.unlock()
        link.paused = !running
        while (!stopping) {
            autoreleasepool {
                NSRunLoop.currentRunLoop.runMode(NSDefaultRunLoopMode, NSDate.dateWithTimeIntervalSinceNow(0.25))
            }
        }
        link.invalidate()
        this.link = null
        state.lock()
        runLoop = null
        finished = true
        state.broadcast()
        state.unlock()
    }.also {
        it.name = name
        it.qualityOfService = NSQualityOfServiceUserInteractive
    }

    fun start() = thread.start()

    /** Runs [block] with the link on the thread's run loop (nothing once the thread is gone or not started yet). */
    private fun perform(block: (CADisplayLink) -> Unit) {
        state.lock()
        try {
            val rl = runLoop ?: return
            CFRunLoopPerformBlock(rl, kCFRunLoopCommonModes) { link?.let(block) }
            CFRunLoopWakeUp(rl)
        } finally {
            state.unlock()
        }
    }

    /** Stops the link and waits up to [timeoutSeconds] for the thread to end (its current tick finishes first). */
    fun close(timeoutSeconds: Double = 2.0): Boolean {
        running = false
        stopping = true
        state.lock()
        try {
            runLoop?.let { CFRunLoopWakeUp(it) }
            if (!thread.isExecuting() && !thread.isFinished()) return true
            val deadline = NSDate.dateWithTimeIntervalSinceNow(timeoutSeconds)
            while (!finished) {
                if (!state.waitUntilDate(deadline)) return finished
            }
            return true
        } finally {
            state.unlock()
        }
    }
}
