package com.pokedaisy.app.companion

import kotlin.concurrent.Volatile

/**
 * SETTINGS > 3DS CORE ([com.pokedaisy.app.Prefs.n3dsCore], 1.7.2, docs/plans/azahar-rf-core.md): which build of Azahar
 * runs a 3DS game. AZAHAR (the n3ds module, libpk_n3ds.so) everywhere; AZAHAR RF (the n3dsrf module, libpk_n3ds_rf.so)
 * is rfandango's experimental fork made for Adreno GPUs only, so it's offered only there ([rfRuns]) and never picked by
 * itself. Each is a download of its own in a release build (NativePacks.N3DS / N3DS_RF). Taken when a 3DS game starts;
 * states don't cross cores (Azahar refuses a state stamped with another build).
 */
enum class N3dsCore(val id: Int, val label: String) {
    AZAHAR(0, "AZAHAR"),
    AZAHAR_RF(1, "AZAHAR RF"),
    ;

    /** The core this choice runs here: a saved AZAHAR RF where it can't run plays on Azahar. */
    fun runs(rf: Boolean = rfRuns): N3dsCore = if (this == AZAHAR_RF && rf) AZAHAR_RF else AZAHAR

    companion object {
        /** AZAHAR RF can run here: the build has it and the GPU is an Adreno (set by the app at start). */
        @Volatile var rfRuns = false

        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: AZAHAR

        /** What the 3DS CORE row offers; the row only shows when there's a choice. */
        fun offered(rf: Boolean = rfRuns): List<N3dsCore> = if (rf) entries.toList() else listOf(AZAHAR)
    }
}
