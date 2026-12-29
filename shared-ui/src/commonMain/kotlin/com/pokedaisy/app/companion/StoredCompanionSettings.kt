package com.pokedaisy.app.companion

/** Persisted choices used by the shared settings UI, independent of a running game's actions and capabilities.
 * Defaults retain the existing UI contract for hosts which do not expose every choice. */
interface StoredCompanionSettings {
    val quickMenuActions: Set<QuickAction> get() = QuickAction.entries.toSet()
    fun setQuickMenuActions(actions: Set<QuickAction>) {}
    val quickMenuStyle: QuickMenuStyle get() = QuickMenuStyle.RING
    fun setQuickMenuStyle(style: QuickMenuStyle) {}
    val quickMenuLabels: Boolean get() = true
    /** The menu's size as it last came up with LABELS as they are now ([com.pokedaisy.app.Prefs.quickMenuRoom]). */
    val quickMenuRoom: QuickMenuRoom? get() = null
    fun setQuickMenuLabels(on: Boolean) {}
    /** Fast-forward speed cap. 0 = unlimited. */
    val ffMaxSpeed: Float
    fun setFfMaxSpeed(v: Float)
    val battleSpeed: Float get() = 0f
    fun setBattleSpeed(v: Float) {}
    val textSpeed: Float get() = 0f
    fun setTextSpeed(v: Float) {}
    val menuSpeed: Float get() = 0f
    fun setMenuSpeed(v: Float) {}
    /** BIKE / SURF SPEED - see [com.pokedaisy.app.Prefs.bikeSpeed]; [CompanionSettings.fieldMovesReadable]: the game's bike / surf state
     * is read (FireRed / Emerald engines with their player struct found, Ruby / Sapphire by sprite). */
    val bikeSpeed: Float get() = 0f
    fun setBikeSpeed(v: Float) {}
    val surfSpeed: Float get() = 0f
    fun setSurfSpeed(v: Float) {}
    val hmFree: Boolean get() = false
    fun setHmFree(on: Boolean) {}
    val expShare: com.pokedaisy.app.companion.data.ExpShare.Mode get() = com.pokedaisy.app.companion.data.ExpShare.Mode.OFF
    fun setExpShare(mode: com.pokedaisy.app.companion.data.ExpShare.Mode) {}
    val levelCap: Boolean get() = false
    fun setLevelCap(on: Boolean) {}
    val autoRun: Boolean get() = false
    fun setAutoRun(on: Boolean) {}
    /** RUN INDOORS - see [com.pokedaisy.app.Prefs.runIndoors]; [CompanionSettings.runIndoorsSupported]: a FireRed / Emerald engine the
     * field reads know (Ruby / Sapphire tell indoor maps by their type, which other things read too). */
    val runIndoors: Boolean get() = false
    fun setRunIndoors(on: Boolean) {}
    /** WILD ENCOUNTERS: the percent left - see [com.pokedaisy.app.Prefs.wildEncounters]; [CompanionSettings.wildEncountersSupported]: the
     * game's switch was found in the ROM ([com.pokedaisy.app.companion.data.WildEncounters]) and its field is read. */
    val wildEncounters: Int get() = 100
    fun setWildEncounters(percent: Int) {}
    val reusableTms: Boolean get() = false
    fun setReusableTms(on: Boolean) {}
    /** INSTANT TEXT - see [com.pokedaisy.app.Prefs.instantText]; [CompanionSettings.instantTextSupported]: the ROM's text code is known
     * ([com.pokedaisy.app.companion.data.InstantText]). */
    val lowHpBeep: Boolean get() = true
    fun setLowHpBeep(on: Boolean) {}
    val otherVersion: Boolean get() = false
    fun setOtherVersion(on: Boolean) {}
    val alwaysCatch: Boolean get() = false
    fun setAlwaysCatch(on: Boolean) {}
    val fieldPoison: Boolean get() = true
    fun setFieldPoison(on: Boolean) {}
    /** EASY FISHING - see [com.pokedaisy.app.Prefs.easyFishing]. Off by default. */
    val easyFishing: Boolean get() = false
    fun setEasyFishing(on: Boolean) {}
    /** MIRAGE ISLAND - see [com.pokedaisy.app.Prefs.mirageIsland]. Off by default. */
    val mirageIsland: Boolean get() = false
    fun setMirageIsland(on: Boolean) {}
    /** TEXT CLICK - see [com.pokedaisy.app.Prefs.textClick]. On by default: the game's own. */
    val textClick: Boolean get() = true
    fun setTextClick(on: Boolean) {}
    /** SKIP NICKNAMES - see [com.pokedaisy.app.Prefs.skipNicknames]. Off by default. */
    val skipNicknames: Boolean get() = false
    fun setSkipNicknames(on: Boolean) {}
    /** RUNNING SHOES (a Game Boy game): B held while walking moves at the bike's speed. Off by default. */
    val runningShoes: Boolean get() = false
    fun setRunningShoes(on: Boolean) {}
    val instantText: Boolean get() = false
    fun setInstantText(on: Boolean) {}
    /** TRADE EVOLUTIONS - see [com.pokedaisy.app.Prefs.tradeEvolutions]; [CompanionSettings.tradeEvolutionsSupported]: this game's
     * evolution code is known ([com.pokedaisy.app.companion.data.tradeEvoFor]). */
    val tradeEvolutions: Boolean get() = false
    fun setTradeEvolutions(on: Boolean) {}
    /** QUICK HATCH - see [com.pokedaisy.app.Prefs.quickHatch]. */
    val quickHatch: Boolean get() = false
    fun setQuickHatch(on: Boolean) {}
    val rivalLook: Boolean get() = true
    fun setRivalLook(on: Boolean) {}
    val follower: Boolean get() = false
    fun setFollower(on: Boolean) {}
    val dayNight: Boolean get() = false
    fun setDayNight(on: Boolean) {}
    /** Whether fast-forward is currently toggled on (independent of the hold trigger). */
    val ffToggled: Boolean
    fun setFfToggled(on: Boolean)
    /** What fast-forward sounds like ([FfMusicMode]). */
    val ffMusicMode: FfMusicMode
    fun setFfMusicMode(mode: FfMusicMode)
    /** FF SOUNDS: a Game Boy game's sound effects over STEADY's song - see [Prefs.ffSounds]. */
    val ffSounds: Boolean get() = false
    fun setFfSounds(on: Boolean) {}
    /** Where fast-forward applies ([FfMode]). */
    val ffMode: FfMode
    fun setFfMode(mode: FfMode)
    /** REWIND on / off ([Prefs.rewind]); hosts without a game leave it off. */
    val rewind: Boolean get() = false
    fun setRewind(on: Boolean) {}
    /** SETTINGS > TOUCH CONTROLS - see [com.pokedaisy.app.Prefs.touchControlsStyle]. */
    val touchStyle: TouchControlsStyle
    fun setTouchStyle(style: TouchControlsStyle)
    /** Whether the hotkeys fire at all ([com.pokedaisy.app.Prefs.hotkeysEnabled]). */
    val hotkeysEnabled: Boolean
    fun setHotkeysEnabled(on: Boolean)
    /** Whether battle-only strategic hints (move effectiveness chips, foe
     * Weak-to/Resists/Immune-to) are shown — see [Prefs.showHints]. */
    val showHints: Boolean
    fun setShowHints(on: Boolean)
    /** The app's language setting ("AUTO" or an AppLanguage code) - see [Prefs.appLanguage]. */
    val appLanguage: String get() = com.pokedaisy.app.companion.i18n.LANGUAGE_AUTO
    fun setAppLanguage(code: String) {}
    /** Saves DARK MODE (an ordinal of DarkModeSetting, see [Prefs.darkMode]); the look itself is DarkMode's state. */
    fun setDarkMode(v: Int) {}
    fun setAppFont(v: Int) {}
    /** Whether battle INFO has a STATS page with the foe's IVs - see [Prefs.showFoeIvs]. */
    val showFoeIvs: Boolean get() = false
    fun setShowFoeIvs(on: Boolean) {}
    /** BATTLE INFO - see [com.pokedaisy.app.Prefs.battleInfo]. */
    val battleInfo: Boolean get() = true
    fun setBattleInfo(on: Boolean) {}
    /** BATTLE VIEW - see [com.pokedaisy.app.Prefs.battleInfoFirst]. */
    val battleInfoFirst: Boolean get() = false
    fun setBattleInfoFirst(on: Boolean) {}
    /** BATTLE VIEW > SUGGESTIONS - see [com.pokedaisy.app.Prefs.battleSuggestionsFirst]. */
    val battleSuggestionsFirst: Boolean get() = false
    fun setBattleSuggestionsFirst(on: Boolean) {}
    /** CHALLENGE ICONS - see [com.pokedaisy.app.Prefs.raIcons]. */
    val raIcons: Boolean get() = true
    fun setRaIcons(on: Boolean) {}
    /** RetroAchievements popups - see [com.pokedaisy.app.Prefs.raPopups]. The top screen's Settings > RetroAchievements has
     * the same switches; off also mutes the unlock fanfare. RetroAchievements reads Prefs at each event, so a flip applies at once. */
    val raPopups: Boolean get() = true
    fun setRaPopups(on: Boolean) {}
    /** RetroAchievements PROGRESS popups only - see [com.pokedaisy.app.Prefs.raProgressPopups]; [raPopups] off hides these too. */
    val raProgressPopups: Boolean get() = true
    fun setRaProgressPopups(on: Boolean) {}
    /** Stores a SETTINGS > TWEAKS switch ([com.pokedaisy.app.companion.ui.CompanionTweaks]) by its key. */
    fun setTweak(key: String, on: Boolean) {}
    /** POKéMON PICTURES - see [Prefs.pokemonPictures]. */
    val pokemonPictures: Boolean get() = false
    fun setPokemonPictures(on: Boolean) {}
    /** ONE-TAP MOVES - see [Prefs.oneTapMoves]. */
    val oneTapMoves: Boolean get() = false
    fun setOneTapMoves(on: Boolean) {}
    /** HINTS ON GAME - see [Prefs.hintsOnGame]; null = the running game has no move list it knows (no row). */
    val hintsOnGame: Boolean? get() = null
    fun setHintsOnGame(on: Boolean) {}
    /** BATTLE COACH - see [Prefs.battleCoach]. */
    val battleCoach: Boolean get() = false
    fun setBattleCoach(on: Boolean) {}
    /** BATTLE STYLE - see [Prefs.battleStyle]. */
    val battleStyle: BattleStyle get() = BattleStyle.GEN4
    fun setBattleStyle(style: BattleStyle) {}
    /** Whether battle INFO shows FOE DETAILS - see [Prefs.foeDetails]. */
    val foeDetails: Boolean get() = false
    fun setFoeDetails(on: Boolean) {}
    /** See [Prefs.battleFocus]. */
    val battleFocus: Boolean get() = false
    fun setBattleFocus(on: Boolean) {}
    /** Whether a launch picks up where the game was left - see [Prefs.autoResume]; off, CLOSE GAME warns. */
    val autoResume: Boolean get() = true
    fun setAutoResume(on: Boolean) {}
    /** Whether the companion's buttons play the game's click - see [Prefs.clickSound]. */
    val clickSound: Boolean
    fun setClickSound(on: Boolean)
    /** Whether the top screen shows [com.pokedaisy.app.companion.ui.GameStatusBar]
     * above the game - see [Prefs.statusBar]. */
    val statusBar: Boolean
    fun setStatusBar(on: Boolean)
    /** Shows the status bar over the companion's tabs. */
    val statusBarOnCompanion: Boolean get() = false
    fun setStatusBarOnCompanion(on: Boolean) {}
    /** Shows the FPS / CPU readout over the game. */
    val showPerformance: Boolean get() = false
    fun setShowPerformance(on: Boolean) {}
    /** DISPLAY OPTIONS > CAMERA NOTCH: AVOID keeps the game clear of the front camera. */
    val avoidNotch: Boolean get() = false
    fun setAvoidNotch(on: Boolean) {}
    /** SPEED ON SCREEN: the game's speed in its corner while it isn't 1x. */
    val showSpeed: Boolean get() = false
    fun setShowSpeed(on: Boolean) {}
    /** SOUND > GAME VOLUME, in percent of the device's volume (100 = the device's) - see [Prefs.gameVolume]. */
    val gameVolume: Int get() = 100
    fun setGameVolume(percent: Int) {}
    /** SOUND > MUTE GAME (also the MUTE hotkey) - see [Prefs.gameMuted]. */
    val gameMuted: Boolean get() = false
    fun setGameMuted(on: Boolean) {}
    /** SOUND > AUDIO EFFECTS: the device's audio effects on the game's sound, from its next start - see [Prefs.audioEffects]. */
    val audioEffects: Boolean get() = false
    fun setAudioEffects(on: Boolean) {}
    /** How the game sits on the top screen: 3:2, stretched or WIDE - see [Prefs.gameAspect]. */
    val gameAspect: GameAspect
    fun setGameAspect(aspect: GameAspect)
    /** APP > TIPS ([com.pokedaisy.app.Prefs.tips], ON): a card now and then about a feature the player hasn't found. */
    val tips: Boolean get() = true
    fun setTips(on: Boolean) {}
    /** The GBA LCD's colours on the game - see [Prefs.gbaColors]. */
    val gbaColors: Boolean
    fun setGbaColors(on: Boolean)
    /** The unlit GBA screen on the game - see [Prefs.unlitScreen]. */
    val unlitScreen: Boolean get() = false
    fun setUnlitScreen(on: Boolean) {}
    /** The screen effect over the game - see [Prefs.screenFilter]. */
    val screenFilter: ScreenFilter
    fun setScreenFilter(filter: ScreenFilter)
    /** Whether SHADERS also draw over the companion - see [Prefs.companionShaders]. */
    val companionShaders: Boolean
    fun setCompanionShaders(on: Boolean)
    /** How strong the grid filters' grid is - see [Prefs.gridStrength]. */
    val gridStrength: GridStrength
    fun setGridStrength(strength: GridStrength)
    /** The edge-smoothing upscaler on the game - see [Prefs.smoothing]. */
    val smoothing: Smoothing
    fun setSmoothing(mode: Smoothing)
    /** The CHEATS master switch - see [com.pokedaisy.app.Prefs.cheatsEnabled]. Applies at once. */
    val cheatsEnabled: Boolean get() = false
    fun setCheatsEnabled(on: Boolean) {}
    /** Which of [COMPANION_TABS] sit in the tab bar (at most [MAX_BAR_TABS]);
     * the rest open from the MORE tab. See [Prefs.companionTabs]. */
    val companionTabs: List<String>
    fun setCompanionTabs(tabs: List<String>)
    /** TYPES' chart in a game whose own the companion doesn't have ([com.pokedaisy.app.companion.data.StandardChart]). */
    val standardTypeChart: com.pokedaisy.app.companion.data.StandardChart get() = com.pokedaisy.app.companion.data.StandardChart.GEN6
    fun setStandardTypeChart(chart: com.pokedaisy.app.companion.data.StandardChart) {}
    /** SETTINGS > HOME TAB: the HOME tab's cards, in order (ids, [HomeCard]) - see [com.pokedaisy.app.Prefs.homeCards]. */
    val homeCards: List<String> get() = HomeTab.DEFAULT_CARDS
    fun setHomeCards(cards: List<String>) {}
    /** Its shortcut places (tabs or QUICK MENU actions, "" = empty) - see [com.pokedaisy.app.Prefs.homeShortcuts]. */
    val homeShortcuts: List<String> get() = HomeTab.DEFAULT_SHORTCUTS
    fun setHomeShortcuts(places: List<String>) {}
    /** Whether the GUIDE's "written with AI help" notice was accepted for [game]
     * (a [com.pokedaisy.app.companion.data.GameKind] name). */
    fun guideNoticeAccepted(game: String): Boolean
    fun acceptGuideNotice(game: String)
    /** SETTINGS > HUD: the HUD over the overworld - see [Prefs.fieldHud]. */
    val fieldHud: Boolean get() = true
    fun setFieldHud(on: Boolean) {}

    /** The FIELD HUD's layout, look, size and parts - see [Prefs.fieldHudStyle]. */
    val fieldHudStyle: com.pokedaisy.app.companion.FieldHudStyle get() = com.pokedaisy.app.companion.FieldHudStyle()
    fun setFieldHudStyle(style: com.pokedaisy.app.companion.FieldHudStyle) {}

    /** SETTINGS > BATTLE BUTTONS: one screen, FIGHT, POKéMON and RUN beside a battle - see [Prefs.battleButtons]. */
    val battleButtons: Boolean get() = true
    fun setBattleButtons(on: Boolean) {}

}
