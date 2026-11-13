package me.magnum.melonds.impl.emulator

import me.magnum.melonds.domain.model.ConsoleType
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.emulator.EmulatorSessionUpdateAction
import me.magnum.melonds.domain.model.retroachievements.GameAchievementData

class EmulatorSession {

    var isRetroAchievementsHardcoreModeEnabled = false
        private set

    // [WDS-BP] Softcore-as-Hardcore: the session STILL runs in softcore (all softcore
    // features stay available); unlocks/leaderboards/session reports are made
    // with hardcore semantics by the rc_client runtime. Kept separate from the real
    // hardcore flag on purpose - feature restrictions keep reading the REAL mode.
    var isRetroAchievementsSoftcoreAsHardcoreEnabled = false
        private set

    private var areRetroAchievementsEnabled = false
    private var sessionHasAchievements = false
    private var retroAchievementsOfflineModeEnabled = false
    private var sessionType: SessionType? = null

    fun startSession(
        areRetroAchievementsEnabled: Boolean,
        isRetroAchievementsHardcoreModeEnabled: Boolean,
        sessionType: SessionType,
        isRetroAchievementsSoftcoreAsHardcoreEnabled: Boolean = false,
    ) {
        this.areRetroAchievementsEnabled = areRetroAchievementsEnabled
        // Hardcore mode can only be enabled if RetroAchievements are available when the session starts
        this.isRetroAchievementsHardcoreModeEnabled = areRetroAchievementsEnabled && isRetroAchievementsHardcoreModeEnabled
        this.isRetroAchievementsSoftcoreAsHardcoreEnabled = areRetroAchievementsEnabled && isRetroAchievementsSoftcoreAsHardcoreEnabled
        this.retroAchievementsOfflineModeEnabled = false
        this.sessionType = sessionType
    }

    fun reset() {
        areRetroAchievementsEnabled = false
        isRetroAchievementsHardcoreModeEnabled = false
        isRetroAchievementsSoftcoreAsHardcoreEnabled = false
        sessionHasAchievements = false
        retroAchievementsOfflineModeEnabled = false
        sessionType = null
    }

    fun updateRetroAchievementsSettings(areRetroAchievementsEnabled: Boolean, isHardcoreModeEnabled: Boolean): List<EmulatorSessionUpdateAction> {
        val updateActions = mutableListOf<EmulatorSessionUpdateAction>()

        if (this.areRetroAchievementsEnabled != areRetroAchievementsEnabled) {
            if (areRetroAchievementsEnabled) {
                updateActions.add(EmulatorSessionUpdateAction.EnableRetroAchievements)
            } else {
                updateActions.add(EmulatorSessionUpdateAction.DisableRetroAchievements)
            }
            this.areRetroAchievementsEnabled = areRetroAchievementsEnabled
        }

        if (areRetroAchievementsEnabled && this.isRetroAchievementsHardcoreModeEnabled != isHardcoreModeEnabled) {
            // It's not possible to change the hardcore mode setting while the emulator session is running
            updateActions.add(EmulatorSessionUpdateAction.NotifyRetroAchievementsModeSwitch)
        }

        return updateActions
    }

    fun updateRetroAchievementsIntegrationStatus(integrationStatus: GameAchievementData.IntegrationStatus) {
        sessionHasAchievements = integrationStatus == GameAchievementData.IntegrationStatus.ENABLED_FULL
        if (!sessionHasAchievements) {
            retroAchievementsOfflineModeEnabled = false
        }
    }

    fun updateRetroAchievementsOfflineModeEnabled(enabled: Boolean) {
        retroAchievementsOfflineModeEnabled = enabled && areRetroAchievementsEnabled()
    }

    fun isRetroAchievementsEnabledForSession(): Boolean {
        return areRetroAchievementsEnabled
    }

    fun areRetroAchievementsEnabled(): Boolean {
        return areRetroAchievementsEnabled && sessionHasAchievements
    }

    fun isRetroAchievementsOfflineModeEnabled(): Boolean {
        return areRetroAchievementsEnabled() && retroAchievementsOfflineModeEnabled
    }

    fun areLeaderboardsEnabled(): Boolean {
        // Leaderboards are enabled in RetroAchievements hardcore mode, and in
        // softcore-as-hardcore mode (the rc_client runtime tracks/submits them
        // exactly like hardcore there). Offline mode has no live leaderboard
        // submission, so the softcore-as-hardcore indicator only applies online.
        if (isRetroAchievementsOfflineModeEnabled()) {
            return isRetroAchievementsHardcoreModeEnabled
        }
        return isRetroAchievementsHardcoreModeEnabled || isRetroAchievementsSoftcoreAsHardcoreEnabled
    }

    fun areSaveStatesAllowed(): Boolean {
        return true
    }

    fun areSaveStateLoadsAllowed(): Boolean {
        // Cannot load save-states when RA hardcore is enabled.
        return !isRetroAchievementsHardcoreModeEnabled || !areRetroAchievementsEnabled()
    }

    fun areCheatsEnabled(): Boolean {
        // Cannot use cheats when RA hardcore is enabled
        return !isRetroAchievementsHardcoreModeEnabled || !areRetroAchievementsEnabled
    }

    fun currentSessionType(): SessionType? {
        return sessionType
    }

    sealed class SessionType {
        data class RomSession(val rom: Rom) : SessionType()
        data class FirmwareSession(val consoleType: ConsoleType) : SessionType()
    }
}
