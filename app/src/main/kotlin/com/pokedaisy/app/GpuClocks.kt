package com.pokedaisy.app

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Full GPU clocks while a DS game's GPU path waits on the GPU every frame (MgbaCore.pkNdsGpuWaits: DS RESOLUTION above
 * ORIGINAL and a game that keeps capturing its 3D, two screens of 3D or a blur). The CPU and GPU then take turns, the GPU
 * never looks busy, and Adreno's governor kept it at its lowest clock: Boundless Black 2's title ran at 37 fps at 2x on a
 * Thor (125 MHz of 680), 90 to 119 with full clocks.
 *
 * The driver's setting (pk_gpu_clocks.c) is the whole device's and outlives this process, so it's only on while the
 * engine wants it, every stop and hold turns it off ([want] false), and a marker file left by a process that ended with it
 * on has the next start turn it off ([init]). Emu thread, except [init].
 */
object GpuClocks {
    private const val MARKER = "gpu-full-clocks"
    private var marker: File? = null
    private var on = false
    private var refused = false

    /** Process start: a marker means a process ended with full clocks on (killed, crashed); put them back. */
    fun init(context: Context) {
        val f = File(context.filesDir, MARKER)
        marker = f
        if (!f.exists()) return
        if (runCatching { System.loadLibrary("pokedaisy"); pkGpuFullClocks(false) }.isSuccess) f.delete()
        Diagnostics.note(Log.INFO, Diagnostics.TAG, "gpu clocks: normal again (left full by the last run)")
    }

    /** Asks for full clocks or lets them go; acts only on a change. A driver that says no (not an Adreno) isn't asked again. */
    fun want(full: Boolean) {
        if (full == on || (full && refused)) return
        // The marker before the driver turns them on, and after it turns them off: a process ending between the two
        // leaves a marker too many, never one too few.
        val f = marker
        if (full) runCatching { f?.createNewFile() }
        val took = runCatching { pkGpuFullClocks(full) }.getOrDefault(false)
        if (full && !took) refused = true
        on = full && took
        if (!on) runCatching { f?.delete() }
        Diagnostics.note(Log.INFO, Diagnostics.TAG, "gpu clocks: ${if (full) "full" else "normal"}${if (took) "" else " (not taken)"}")
    }

    private external fun pkGpuFullClocks(on: Boolean): Boolean
}
