package com.pokedaisy.app.companion.ui

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import com.pokedaisy.app.companion.secondGoesBack
import com.pokedaisy.app.companion.takenMons
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.key
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pokedaisy.app.companion.data.withBattleStats
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.data.isPcGame
import com.pokedaisy.app.companion.data.isPmd
import com.pokedaisy.app.companion.data.isConquest
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_RIGHT
import com.pokedaisy.app.companion.data.showsBattle
import com.pokedaisy.app.companion.data.hasData
import com.pokedaisy.app.companion.AchievementPopup
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.isGen1
import com.pokedaisy.app.companion.data.isGen2
import com.pokedaisy.app.companion.data.withMovesVs
import com.pokedaisy.app.companion.COMPANION_TABS
import com.pokedaisy.app.companion.DEFAULT_COMPANION_TABS
import com.pokedaisy.app.companion.MAX_BAR_TABS
import com.pokedaisy.app.companion.data.isGameBoyGame
import com.pokedaisy.app.companion.data.romLanguage
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.AppTheme
import com.pokedaisy.app.companion.ui.theme.LocalGameFont
import com.pokedaisy.app.companion.ui.theme.LocalGameTextScale
import com.pokedaisy.app.companion.ui.theme.LocalGameFontWidth
import com.pokedaisy.app.companion.ui.theme.gameFontWidth
import com.pokedaisy.app.companion.ui.theme.gameTextScale
import com.pokedaisy.app.companion.ui.theme.rememberGameFont
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.focusProperties

/** The whole bottom-screen companion, driven by a single [SnapshotView]. */
@Composable
fun CompanionScreen(
    snapshot: SnapshotView,
    slots: com.pokedaisy.app.companion.StateSlots? = null,
    settings: com.pokedaisy.app.companion.CompanionSettings? = null,
    battleInput: com.pokedaisy.app.companion.BattleInput? = null,
    /** Tab shown first ("HOME", "PARTY", "DEX", "MAP", "ITEMS", "CARD", "STATES", "SETTINGS", "MORE") - for
     * screenshot tests, which can't tap the tab bar. Empty = the bar's first tab (HOME, unless the player took it off). */
    initialTab: String = "",
    /** Party index whose summary is open on the PARTY tab - for screenshot tests too. */
    initialMonIndex: Int? = null,
    /** The CARD tab opens on the card's back - for screenshot tests too. */
    initialCardBack: Boolean = false,
    /** SETTINGS opens on this sub-page ("CHEATS") - for screenshot tests, which can't tap. */
    initialSettingsPage: String? = null,
    /** SETTINGS' row to open on (its English label): the cursor on it, scrolled to - SWAP SCREENS after a swap. */
    initialSettingsRow: String? = null,
    /** The device's BACK, fed by the game's activity (see [CompanionBack]). */
    back: CompanionBack? = null,
    /** The game's buttons while the companion is a window over the game (see [CompanionKeys]): L / R step tabs. */
    keys: CompanionKeys? = null,
    /** Plays the game's click, for every companion button (see [LocalClickSound]). */
    clickSound: () -> Unit = {},
    /** RetroAchievements: the ACHIEVEMENTS tab and the unlock popups. Null = no such tab. */
    achievements: com.pokedaisy.app.companion.CompanionAchievements? = null,
    /** A popup shown from the start, without timers - for screenshot tests. */
    initialPopup: com.pokedaisy.app.companion.AchievementPopup? = null,
    /** The game's status bar ([GameStatusBar]), drawn over the tabs when supplied. */
    statusBar: (@Composable () -> Unit)? = null,
    /** Always over the tabs, above [statusBar]. */
    topStrip: (@Composable () -> Unit)? = null,
    /** USE on the ITEMS tab (a Repel on the field); null = no such button. */
    itemUse: com.pokedaisy.app.companion.ItemUse? = null,
    /** FLY on the MAP tab (Fly.kt); null = no button. */
    fly: com.pokedaisy.app.companion.FlyAction? = null,
    /** NOT SUPPORTED's ASK FOR SUPPORT (a game request with the ROM's name and SHA-1); null hides it. */
    askForSupport: (() -> Unit)? = null,
    /** WHICH GAME IS THIS? ([com.pokedaisy.app.companion.data.BestEffort]): the player's answers; null = no picker. */
    gamePick: com.pokedaisy.app.companion.GamePickActions? = null,
    /** The match notice's SHARE (the player's yes): sends exactly what it lists. Null = no ask. */
    shareBestEffort: com.pokedaisy.app.companion.data.BestEffortSharing? = null,
    /** The QUICK MENU's actions, for HOME's shortcuts; null = only tabs there. */
    quickActions: QuickActions? = null,
) {
    // Freeze snapshot updates while the companion panel is hidden so background telemetry doesn't recompose the
    // off-screen tree; keeps all remembered tab/scroll state intact for instant reopen.
    // A plain holder, not state: writing state read in this same composition would recompose it again on every sample.
    val companionVisible = LocalCompanionVisible.current
    val heldSnapshot = remember { arrayOf(snapshot) }
    if (companionVisible) heldSnapshot[0] = snapshot
    CompanionScreenBody(
        snapshot = if (companionVisible) snapshot else heldSnapshot[0],
        slots = slots, settings = settings, battleInput = battleInput,
        initialTab = initialTab, initialMonIndex = initialMonIndex, initialCardBack = initialCardBack,
        initialSettingsPage = initialSettingsPage, initialSettingsRow = initialSettingsRow,
        back = back, keys = keys, clickSound = clickSound,
        achievements = achievements, initialPopup = initialPopup,
        statusBar = statusBar, topStrip = topStrip, itemUse = itemUse, fly = fly,
        askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions,
    )
}

@Composable
private fun CompanionScreenBody(
    snapshot: SnapshotView,
    slots: com.pokedaisy.app.companion.StateSlots?,
    settings: com.pokedaisy.app.companion.CompanionSettings?,
    battleInput: com.pokedaisy.app.companion.BattleInput?,
    initialTab: String,
    initialMonIndex: Int?,
    initialCardBack: Boolean,
    initialSettingsPage: String?,
    initialSettingsRow: String?,
    back: CompanionBack?,
    keys: CompanionKeys?,
    clickSound: () -> Unit,
    achievements: com.pokedaisy.app.companion.CompanionAchievements?,
    initialPopup: com.pokedaisy.app.companion.AchievementPopup?,
    statusBar: (@Composable () -> Unit)?,
    topStrip: (@Composable () -> Unit)?,
    itemUse: com.pokedaisy.app.companion.ItemUse?,
    fly: com.pokedaisy.app.companion.FlyAction?,
    askForSupport: (() -> Unit)?,
    gamePick: com.pokedaisy.app.companion.GamePickActions?,
    shareBestEffort: com.pokedaisy.app.companion.data.BestEffortSharing?,
    quickActions: QuickActions?,
) {
    // Everything below is keyed on the snapshot's game: the per-game look
    // (backdrops, party slots, bag) reads the plain `activeGame` global, which
    // Compose can't observe - without the key a freshly launched game kept the
    // previous game's backdrop until something else happened to recompose.
    val gameFont = rememberGameFont(snapshot.game)
    // The tab picked stays picked through the key below: the game being detected
    // (null -> its kind, a few seconds into a launch) once reset it to PARTY under a
    // player who had already opened SETTINGS. Tracked by label, not index: the BATTLE
    // tab appears/disappears and would otherwise shift every other tab's index.
    var selectedLabel by remember { mutableStateOf(initialTab) }
    // Where BACK from a tab opened from MORE (or the GUIDE notice's GO BACK) returns.
    var backTab by remember { mutableStateOf("PARTY") }
    // The tab HOME opened (a card's, a shortcut's): BACK there returns to HOME. Any other way to a tab clears it.
    var homeReturn by remember { mutableStateOf<String?>(null) }
    // HOME's shortcuts that run a QUICK MENU action: their list or question, their notices.
    val homeActions = remember(quickActions) { quickActions?.let(::HomeActions) }
    // SETTINGS' page / row / scroll, kept while other tabs are open.
    val settingsUi = remember { SettingsUiState(initialSettingsPage, initialSettingsRow) }
    // A tapped achievement popup: the achievement to open ACHIEVEMENTS on, and the tab BACK returns to.
    var achievementFocus by remember { mutableStateOf<AchievementFocus?>(null) }
    var popupReturn by remember { mutableStateOf<String?>(null) }
    // WHICH GAME IS THIS? over the tabs (WRONG GAME?, PICK AGAIN, SETTINGS > GAME, PICK A GAME).
    var pickerOpen by remember { mutableStateOf(false) }
    // RUN picked here: the battle pane keeps the controls until the battle ends (or the escape fails and the menu is back),
    // instead of INFO / SUGGESTIONS showing for the moment "Got away safely!" takes (the user's report).
    var ranAway by remember { mutableStateOf(false) }
    // A Game Boy menu read held through a busy one (below): the buttons stay up, but the game may already be playing the
    // pick, so taps meanwhile are dropped (a second one would be steered into the turn's text or the next menu).
    var tapsHeld by remember { mutableStateOf(false) }
    // A double battle's second Pokémon is choosing: the game's RUN is its way back to the first one's command.
    // Between two of its menus the battle reads busy, with no battler: the last one asked holds through that.
    val lastAsked = remember { IntArray(1) }
    if (!snapshot.inBattle) lastAsked[0] = 0
    else if (snapshot.battleInputState != BATTLE_INPUT_BUSY) lastAsked[0] = snapshot.battleActiveBattler
    val askedBattler = lastAsked[0]
    val secondChoosing by androidx.compose.runtime.rememberUpdatedState(snapshot.secondGoesBack(askedBattler))
    @Suppress("NAME_SHADOWING")
    val battleInput = remember(battleInput) {
        battleInput?.let { b ->
            object : com.pokedaisy.app.companion.BattleInput by b {
                override fun selectAction(actionIndex: Int) {
                    if (tapsHeld) return
                    if (actionIndex == 3 && !secondChoosing) ranAway = true
                    b.selectAction(actionIndex)
                }
                override fun selectMove(moveIndex: Int) { if (!tapsHeld) b.selectMove(moveIndex) }
                override fun back() { if (!tapsHeld) b.back() }
                override fun selectTarget(box: Int) { if (!tapsHeld) b.selectTarget(box) }
                override fun throwBall() { if (!tapsHeld) b.throwBall() }
                override fun switchTo(personality: Long) { if (!tapsHeld) b.switchTo(personality) }
                override fun switchTo(personality: Long, slot: Int) { if (!tapsHeld) b.switchTo(personality, slot) }
            }
        }
    }
    val gameSilent = remember(battleInput) { { battleInput?.gameSilent == true } }
    CompanionScreenSize {
    CompositionLocalProvider(
        LocalHgssBag provides remember { HgssBagState() },
        LocalPartyDex provides snapshot.pokedex?.tables,
        LocalCompanionBack provides back, LocalCompanionKeys provides keys, LocalClickSound provides clickSound, LocalGameSilent provides gameSilent,
        LocalGameFont provides gameFont,
        LocalGameTextScale provides if (gameFont != null) gameTextScale(snapshot.game) else 1f,
        LocalGameFontWidth provides if (gameFont != null) gameFontWidth(snapshot.game) else 1f,
        // POKéMON PICTURES (the Game Boy games, `pokemonPicturesOffered`): every Pokémon in the companion shows its front picture from the cart.
        // (Read after PokemonPicturesSwitch.version, so a flip redraws at once.)
        LocalPokemonPictures provides snapshot.pokedex?.tables?.takeIf {
            com.pokedaisy.app.companion.PokemonPicturesSwitch.version >= 0 && settings?.pokemonPictures == true && pokemonPicturesOffered(snapshot.game)
        },
    ) { AppTheme { key(snapshot.game) {
        val game = snapshot.game
        // Until the first real data arrives (the ROM takes a few seconds to
        // boot / be detected) the data tabs show a loading animation.
        val ready = snapshot.hasData
        var loaded by remember { mutableStateOf(ready) }
        LaunchedEffect(ready) { if (ready) loaded = true }
        // The PARTY tab's open summary (MonDetailScreen), by party index so it
        // follows live data; null = the party slots.
        var detailIndex by remember { mutableStateOf(initialMonIndex) }
        // A DEX entry opened from another screen (a summary, a battle card, GUIDE): its Back puts that screen back, not the dex list.
        var dexReturn by remember { mutableStateOf<DexReturn?>(null) }
        // BATTLE tab: touch Controls (Gen 4 style) vs. info-dense Panel — see
        // BattleControlsScreen.kt. Resets to Controls each time the BATTLE tab
        // becomes available (a fresh battle), matching selectedLabel's own reset.
        // BATTLE INFO off: the battle buttons alone, no INFO / SUGGESTIONS and no move ratings.
        val battleInfo = settings?.battleInfo != false
        // BATTLE VIEW: BUTTONS, INFO or SUGGESTIONS first.
        val opensOnSuggestions = settings?.battleSuggestionsFirst == true && battleInfo
        val opensOnButtons = (settings?.battleInfoFirst != true && !opensOnSuggestions) || !battleInfo
        var battleShowControls by remember { mutableStateOf(opensOnButtons) }
        // BATTLE tab's SUGGESTIONS pane - see SuggestionsScreen.kt. A plain
        // flag rather than another battleInputState-driven sub-screen since
        // it's pure information (ranks the whole party, not just whoever's
        // currently sent out) and isn't gated by whose turn it is the way
        // Controls/Info are.
        var showSuggestions by remember { mutableStateOf(opensOnSuggestions) }
        // BATTLE INFO's STATS page (FOE IVS on): IVs / EVs of the battlers.
        var showBattleStats by remember { mutableStateOf(false) }
        // BATTLE INFO's FOE TEAM: the party indexes sent out or announced so
        // far this battle, and the slot tapped (null = follow the battle).
        val seenFoes = remember { androidx.compose.runtime.mutableStateListOf<Int>() }
        var selectedFoe by remember { mutableStateOf<Int?>(null) }
        // (A double battle's second foe is out too: X on the RP6 drew it as a closed ball, 2026-12-15.)
        LaunchedEffect(snapshot.enemyActive, snapshot.enemyNext, snapshot.enemyBattlers) {
            (listOf(snapshot.enemyActive, snapshot.enemyNext) + snapshot.enemyBattlers).filter { it >= 0 && it !in seenFoes }.forEach { seenFoes.add(it) }
            // The trainer picked its next Pokémon: show that one.
            if (snapshot.enemyNext >= 0) selectedFoe = null
        }
        // The foe INFO and SUGGESTIONS are about: the tapped one, else the one
        // about to come in, else the one that's out.
        val shownFoe = selectedFoe ?: snapshot.enemyNext.takeIf { it >= 0 } ?: snapshot.enemyActive
        val shownFoeMon = snapshot.enemyParty.getOrNull(shownFoe)?.takeIf { shownFoe != snapshot.enemyActive }
        // English ids ("SIDE" or "SIDE · STATE"): the panes split it on " · " and
        // translate each half where they draw it.
        val foeHeading = when {
            shownFoeMon == null -> tk("FOE")
            shownFoe == snapshot.enemyNext -> "FOE · " + tk("NEXT")
            shownFoeMon.hp == 0 -> "FOE · " + tk("FAINTED")
            shownFoe in seenFoes -> "FOE · " + tk("RESERVE")
            else -> "FOE · " + tk("UNSEEN")
        }
        val infoFoes = shownFoeMon?.let { listOf(withBattleStats(it)) } ?: snapshot.battleOpponent
        // The BATTLE buttons' numbers (BATTLE COACH, the moves' damage, the switch-in pick) are always against the foe
        // on the field, never the one tapped in INFO's FOE TEAM (that stayed picked and left the buttons without numbers
        // until the trainer's next send-out); once it has fainted, the one the trainer sends in next.
        val fieldFoe = snapshot.battleOpponent.getOrNull(0)?.let { out ->
            if (out.hp > 0 || snapshot.enemyNext == snapshot.enemyActive) out
            else snapshot.enemyParty.getOrNull(snapshot.enemyNext)?.let { withBattleStats(it) } ?: out
        }
        val infoPlayer = shownFoeMon?.let { foe -> snapshot.battlePlayer.map { it.withMovesVs(foe) } } ?: snapshot.battlePlayer
        // BATTLE FOCUS keeps its own foe state so the normal INFO page is untouched. Any foe that's
        // been out counts as seen, and a foe that's out is shown with its battle stats.
        val battleFocus = settings?.battleFocus == true
        val focusSeen = remember { androidx.compose.runtime.mutableStateListOf<Int>() }
        LaunchedEffect(snapshot.focusEnemyActive, snapshot.focusEnemyNext, snapshot.enemyBattlers) {
            (listOf(snapshot.focusEnemyActive, snapshot.focusEnemyNext) + snapshot.enemyBattlers)
                .filter { it >= 0 && it !in focusSeen }.forEach { focusSeen.add(it) }
        }
        val focusShown = selectedFoe ?: snapshot.focusEnemyNext.takeIf { it >= 0 } ?: snapshot.focusEnemyActive
        val focusBattler = snapshot.enemyBattlers.indexOf(focusShown).takeIf { it >= 0 && focusShown >= 0 }
            ?.let { snapshot.battleOpponent.getOrNull(it) }
        val focusPartyMon = if (focusBattler != null) null
            else snapshot.enemyParty.getOrNull(focusShown)?.takeIf { focusShown != snapshot.focusEnemyActive }
        val focusFoe = focusBattler ?: focusPartyMon ?: snapshot.battleOpponent.firstOrNull()
        val focusHeading = when {
            focusPartyMon == null -> "FOE"
            focusShown == snapshot.focusEnemyNext -> "FOE · NEXT"
            focusPartyMon.hp == 0 -> "FOE · FAINTED"
            focusShown in focusSeen -> "FOE · RESERVE"
            else -> "FOE · UNSEEN"
        }
        // DEX tab: filter / dex / scroll position / open entry, kept across tab switches.
        val dexListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val dexUi = remember { DexUiState(dexListState) }
        // BOXES tab: the box on show and its open summary, kept across tab switches.
        val boxesUi = remember { BoxesUiState() }
        // SORT, offered from the BOXES tab's PKMN DATA panel.
        val boxSorter = itemUse?.takeIf { it.canSortBoxes() }
        val startBoxSort: (() -> Unit)? = boxSorter?.let { use ->
            {
                boxesUi.confirmSort = false
                boxesUi.sorting = true
                use.sortBoxes { r ->
                    boxesUi.sorting = false
                    boxesUi.swapTitle = "SORT"
                    boxesUi.swapMessage = boxSortMessage(r)
                    if (r == com.pokedaisy.app.companion.data.BoxSortResult.SORTED) {
                        boxesUi.looked = null
                        boxesUi.open = null
                    }
                }
            }
        }
        // CHANGE BOX, offered from the PKMN DATA panel on any box but the current one (Crystal).
        val boxChanger = itemUse?.takeIf { it.canChangeBox() }
        val startBoxChange: ((Int) -> Unit)? = boxChanger?.let { use ->
            { to: Int ->
                boxesUi.changing = true
                val name = snapshot.pcBoxes?.boxes?.getOrNull(to)?.name ?: ""
                use.changeBox(to) { r ->
                    boxesUi.changing = false
                    boxesUi.swapTitle = "CHANGE BOX"
                    boxesUi.swapMessage = boxChangeMessage(r, name)
                    if (r == com.pokedaisy.app.companion.data.BoxChangeResult.CHANGED) boxesUi.looked = null
                }
            }
        }
        val pcBoxes = snapshot.pcBoxes
        val openBoxMon = pcBoxes?.let { b -> boxesUi.open?.takeIf { it in boxSummaryList(b.boxes[boxesUi.boxOf(b)]).indices } }
        val lastBoxMon = remember { mutableStateOf(0) }
        openBoxMon?.let { lastBoxMon.value = it }
        val dex = snapshot.pokedex
        // GUIDE tab: page, reveals and scroll position, kept across tab switches.
        val guideUi = remember { GuideUiState() }
        val guide = rememberGuide(game, dex, snapshot.guideTables)
        // The GUIDE's AI notice, once per game; GO BACK returns to [backTab].
        // (A PC fan game's GUIDE is the game's own data, nothing written by us: no notice.)
        // A game kit's own pages: its maker's words, so a notice of their own, once per kit.
        val kitGuide = snapshot.kit?.takeIf { com.pokedaisy.app.companion.data.ownGuide?.pages?.isNotEmpty() == true }
        val noticeKey = kitGuide?.let { "kit.${it.id}" } ?: game?.name
        var noticeAccepted by remember(noticeKey) { mutableStateOf(noticeKey == null || game.isPcGame || settings?.guideNoticeAccepted(noticeKey) != false) }

        // The player's pick of tabs (SETTINGS > TAB BAR). Settings aren't
        // Compose state, so the SETTINGS tab reports changes back here.
        var chosenTabs by remember { mutableStateOf(settings?.companionTabs ?: DEFAULT_COMPANION_TABS) }
        // CARD: the save's card data and the card's art from the ROM.
        val card = snapshot.trainerCard
        val cardArt = rememberTrainerCardArt(card?.style)
        // Tabs this game has: DEX needs the ROM's dex tables, GUIDE a guide or evolutions.
        // The launch's saved copy names the ones it had, which wait on LOADING for the live data.
        val cachedTabs = snapshot.cachedTabs.orEmpty()
        val available = COMPANION_TABS.filter { id ->
            // A 3DS game: what its reader has so far (docs/3DS_GAMES_PLAN.md).
            // Its MAP once the cart's Town Map and the player's place on it are read (XyMapNow).
            // Its BOXES once the PC is read from the game's memory.
            if (game.isN3ds) return@filter id in N3DS_TABS || id == "MAP" && XyMapNow.spot != null || id == "BOXES" && snapshot.pcBoxes != null ||
                id == "DEX" && XyDexNow.rows.isNotEmpty() || id == "GUIDE" && XyGuideNow.ready || id == "CARD" && snapshot.trainer != null ||
                // SHINY HUNT counts its time and resets everywhere, its encounters where the foe is read; NUZLOCKE needs that.
                id == "HUNT" && com.pokedaisy.app.companion.ShinyHunts.supports(game) || id == "NUZLOCKE" && XyBattleNow.foeRead
            // Battle Revolution: battles only (its teams; BATTLE comes with a battle), docs/plans/battle-revolution.md.
            if (com.pokedaisy.app.companion.data.battleRevolution) return@filter id in PBR_TABS
            // A PC fan game: what its own data sends (linux/pc_games/pokedaisy_companion.rb).
            // Its MAP once the game's Town Map has the player's region (PcTownMap).
            // Its GUIDE once the map's wild Pokémon have come (PcGuide).
            if (game.isPcGame) return@filter id in PC_GAME_TABS || id == "MAP" && com.pokedaisy.app.companion.data.PcTownMap.model != null ||
                id == "GUIDE" && guide != null
            // Mystery Dungeon: its own TEAM / DUNGEON over the toolbox, no main-series tabs.
            // (JOBS: Red's and Sky's so far - Time / Darkness keep their missions in a layout not read yet.)
            if (game.isPmd) return@filter id in PMD_TABS && (id != "JOBS" || game == GameKind.PMD_RED || game == GameKind.PMD_SKY)
            // Conquest: its army, Ransei, the links, its goals (GUIDE's place), its items (ConquestScreens.kt).
            if (game.isConquest) return@filter id in CONQUEST_TABS
            if (id == "DUNGEON" || id == "JOBS" || id == "LINKS") return@filter false
            when (id) {
                "DEX" -> dex != null || id in cachedTabs
                "GUIDE" -> guide != null || id in cachedTabs
                // The game's own card, drawn from its art; else (a DS game) the trainer's facts in our own windows.
                "CARD" -> card != null && cardArt?.style == card.style || card == null && snapshot.trainer != null || id in cachedTabs
                "BOXES" -> snapshot.pcBoxes != null || id in cachedTabs
                // The game's own mission log (Unbound's), where its config has one.
                "MISSIONS" -> com.pokedaisy.app.companion.FlaggedFeatures.missions && (snapshot.missions != null || id in cachedTabs)
                "ACHIEVEMENTS" -> achievements != null
                // Always there for a game the tracker follows (under MORE); while it's off the tab says so and turns it on.
                "NUZLOCKE" -> com.pokedaisy.app.companion.Nuzlocke.supports(game)
                // SHINY HUNT: under MORE in every game with shinies, on the bar by itself while a hunt goes.
                "HUNT" -> com.pokedaisy.app.companion.ShinyHunts.supports(game)
                else -> true
            }
        }
        // At most MAX_BAR_TABS next to SETTINGS: in battle BATTLE leads the
        // list and takes the last chosen tab's place. (The pick is shared by
        // every game, so one with more of the chosen tabs can overflow too.)
        // No BATTLE tab for a battle that read nothing (a game whose battle memory isn't mapped).
        val battle = snapshot.showsBattle
        val room = if (battle) MAX_BAR_TABS - 1 else MAX_BAR_TABS
        // The chosen tabs this game has, then - while there's room - its others: a game without a DEX or GUIDE still
        // fills the bar. In the player's order, then the tabs' own.
        // NUZLOCKE switched off isn't a filler: it waits under MORE unless the player put it on the bar.
        // Mystery Dungeon's STATES / ACHIEVEMENTS wait under MORE too: its four own tabs fill the bar (six chips, none squeezed).
        // ACHIEVEMENTS never fills a gap (the user's call: many games have no set, and the tab is there for every one):
        // it waits under MORE unless the player put it on the bar. TYPES the same: a page to look things up in.
        val fillers = available.filter {
            (it != "NUZLOCKE" || com.pokedaisy.app.companion.Nuzlocke.on) && (it != "HUNT" || com.pokedaisy.app.companion.ShinyHunts.active != null) &&
                it != "ACHIEVEMENTS" && it != "TYPES" &&
                !((game.isPmd || game.isConquest) && it in PMD_UNDER_MORE)
        }
        // Fillers only stand in for chosen tabs this game lacks: a bar the player picked shorter stays shorter (the wizard's
        // ON THE BAR showed no change otherwise: a tab taken off came straight back as a filler; the user's report, 2026-11-29).
        val want = chosenTabs.size.coerceAtMost(room)
        // In the player's order (TAB BAR's handles), the fillers after them in the tabs' own.
        val picked = chosenTabs.filter { it in available }.distinct().take(room).let { c -> c + fillers.filter { it !in c }.take(want - c.size) }
        val bar = picked
        // The rest open from MORE, left of the gear (still tabs, just without a chip); no MORE chip with none.
        // Tabs go by id ("ITEMS"); the bar shows each game's own word (companionTabLabel).
        val hiddenTabs = available.filter { it !in bar }
        val tabs = buildList {
            // HOME always first, BATTLE right after it (the user's call, 2026-11-29: BATTLE used to push HOME along).
            val home = com.pokedaisy.app.companion.HomeTab.ID
            if (home in bar) add(home)
            if (battle) add("BATTLE")
            addAll(bar - home)
            if (hiddenTabs.isNotEmpty()) add("MORE")
            // The gear always ends the bar - but for a screen that has no settings to show (a PC fan game's).
            if (settings != null || !(game.isPcGame || com.pokedaisy.app.companion.data.battleRevolution)) add("SETTINGS")
        }
        // A tab's place along the bar: a MORE one sits where MORE does (the slide's direction, L / R).
        val barIndex = { id: String -> tabs.indexOf(if (id in hiddenTabs) "MORE" else id) }

        // Jump to the battle helper when a battle starts, back to the tab that
        // was open before it when it ends. Not on first composition when out of
        // battle, so [initialTab] sticks.
        var seenInBattle by remember { mutableStateOf<Boolean?>(null) }
        var preBattleTab by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(battle) {
            // TWEAKS > JUMP TO BATTLE off: the BATTLE chip shows up, the open tab stays.
            if ((seenInBattle != null || battle) && CompanionTweaks[CompanionTweaks.Tweak.JUMP_TO_BATTLE]) {
                if (battle) {
                    if (selectedLabel != "BATTLE") preBattleTab = selectedLabel
                    selectedLabel = "BATTLE"
                } else {
                    selectedLabel = preBattleTab ?: ""
                    preBattleTab = null
                }
                if (battle) battleShowControls = opensOnButtons
                showSuggestions = battle && opensOnSuggestions; showBattleStats = false
                seenFoes.clear(); selectedFoe = null
                focusSeen.clear()
            }
            seenInBattle = battle
        }
        // A double battle gets the buttons where they can play it (BattleInput.doubles: a DS game whose target screen is
        // mapped, a GBA game whose target cursor was found), acting for the Pokémon the game is asking about.
        // "My turn" = there's something for the player to actually do right
        // now via touch - the action/move menus, or the Bag/Party screen
        // that was opened from them (so BACK stays reachable) - not the
        // busy/animation/opponent's-turn states in between.
        // Between two of the game's menus the battle reads busy for a moment: a GBA game's FIGHT runs a few frames of setup
        // before the moves, BAG / POKéMON fade out before their screens (a player's report on Japanese FireRed: INFO
        // flashed on every pick), and a Game Boy game's menu counts only while its ▶ is drawn, which Crystal takes off for a
        // few frames on every cursor move. The menu read is held through such a gap, so the pane doesn't flash to INFO and
        // back. A real pick (the turn starting) stays busy past the hold.
        var inputState by remember { mutableStateOf(snapshot.battleInputState) }
        val waitsForPlayer = { s: Int ->
            s == BATTLE_INPUT_ACTION_SELECT || s == BATTLE_INPUT_MOVE_SELECT || s == BATTLE_INPUT_BAG_OPEN ||
                s == BATTLE_INPUT_PARTY_OPEN || s == BATTLE_INPUT_TARGET_SELECT
        }
        LaunchedEffect(snapshot.battleInputState, battle) {
            val s = snapshot.battleInputState
            if (battle && s == BATTLE_INPUT_BUSY && waitsForPlayer(inputState)) {
                tapsHeld = true
                try { delay(MENU_GAP_MS) } finally { tapsHeld = false }
            }
            inputState = s
        }
        val isMyTurn = when (inputState) {
            BATTLE_INPUT_ACTION_SELECT, BATTLE_INPUT_MOVE_SELECT,
            BATTLE_INPUT_BAG_OPEN, BATTLE_INPUT_PARTY_OPEN, BATTLE_INPUT_TARGET_SELECT -> true
            else -> false
        }
        // The window over the game (one screen): no battle controls, the game's own menu is right there.
        val canUseControls = battleInput != null && snapshot.controlsFit(battleInput) && isMyTurn && !LocalCompanionWindow.current
        // RUN's hold ends with the battle, or when the menu is back after the turn (the escape failed).
        var ranWaited by remember { mutableStateOf(false) }
        LaunchedEffect(battle, isMyTurn, ranAway) {
            when {
                !battle || !ranAway -> { ranAway = false; ranWaited = false }
                !isMyTurn -> ranWaited = true
                ranWaited -> { ranAway = false; ranWaited = false }
            }
        }
        val holdControls = ranAway && battleInput != null && snapshot.controlsFit(battleInput) && !LocalCompanionWindow.current
        val hintsOn = settings?.showHints ?: true
        val showHints = hintsOn && battleInfo
        val showFoeIvs = settings?.showFoeIvs ?: false
        // A 3DS game's DEX: the entry on show and the list's place, kept across tabs.
        val xyDexUi = remember { XyDexUiState() }
        // Pokemon Conquest's tabs: the Warrior, kingdom and links picked in them.
        val conquestUi = remember { ConquestUiState() }
        // The move advice (PARTY > LEARN, a TM's party row on ITEMS), where MoveLearning.available.
        val learnContext = snapshot.pokedex?.tables
            ?.takeIf { com.pokedaisy.app.companion.data.MoveLearning.available(it, snapshot.guideTables) }
            ?.let { LearnContext(it, snapshot.guideTables, snapshot.items, hintsOn && com.pokedaisy.app.companion.data.MoveLearning.advises) }
        // FOE DETAILS: the button's last state, for every battle after.
        var foeDetails by remember { mutableStateOf(settings?.foeDetails ?: false) }
        val current = if (selectedLabel in tabs || selectedLabel in hiddenTabs) selectedLabel else tabs[0]
        // SPOILERS' question, for a save that never answered, over the first page that can spoil (Spoilers.pageOpened).
        LaunchedEffect(current) {
            com.pokedaisy.app.diag.Trail.note { "companion: tab $current" }
            com.pokedaisy.app.companion.Spoilers.pageOpened(current)
        }
        // A tab opened from MORE: MORE stays lit.
        val selectedIdx = barIndex(current)
        // BACK from a tab opened from MORE returns there. Registered before
        // the tabs' own handlers, so an open summary / overlay closes first.
        // ACHIEVEMENTS opened by tapping a popup goes back to the tab it was opened over.
        val popupBack = popupReturn?.takeIf { current == "ACHIEVEMENTS" && it != current }
        CompanionBackHandler(enabled = current in hiddenTabs || popupBack != null) {
            if (popupBack != null) {
                selectedLabel = popupBack
                popupReturn = null
                return@CompanionBackHandler
            }
            backTab = current
            selectedLabel = "MORE"; detailIndex = null; showSuggestions = false; showBattleStats = false; dexUi.open = null
            dexReturn = null
        }
        // BACK from a tab HOME opened goes back to HOME (registered after MORE's, so it wins for a MORE tab HOME opened).
        CompanionBackHandler(enabled = homeReturn != null && current == homeReturn) {
            homeReturn = null
            settingsUi.leaveHomeEdit()
            selectedLabel = com.pokedaisy.app.companion.HomeTab.ID; detailIndex = null; dexUi.open = null; dexReturn = null
        }
        // A chip's tap (PARTY's own included) closes an open summary; BATTLE's also returns to the controls.
        val openTab: (String) -> Unit = { title ->
            popupReturn = null
            homeReturn = null
            // HOME's EDIT is over once another tab (or SETTINGS itself) is opened.
            settingsUi.leaveHomeEdit()
            if (title != current) backTab = current
            selectedLabel = title; detailIndex = null; showSuggestions = false; showBattleStats = false; dexUi.open = null
            dexReturn = null
            if (title == "BATTLE") { battleShowControls = opensOnButtons; showSuggestions = opensOnSuggestions }
            if (title == "BOXES") boxesUi.reset()
        }
        // A Pokémon's DEX entry asked for from another screen, by species id: the DEX tab on it, and BACK on the entry
        // goes to [back] (that screen) rather than the dex list. Nothing where the game has no entry for it.
        val openDexFor = { species: Int, back: DexReturn ->
            val national = dex?.let { com.pokedaisy.app.companion.data.PokedexSource.nationalOf(it.tables, species) } ?: 0
            if (national > 0) {
                openTab("DEX")
                dexReturn = back
                dexUi.lastOpened = national
                dexUi.openForm(national, species)
            }
        }
        // The pictures that open their entry ([LocalDexLink]: battle cards, GUIDE's rows), for the tab on show. Its way back
        // keeps the BATTLE tab's page (INFO, SUGGESTIONS or STATS) as it was at the tap. Kept while the tab stays, so the
        // pictures under it aren't handed a new one with every sample.
        val openDexNow by androidx.compose.runtime.rememberUpdatedState(openDexFor)
        val dexLink: ((Int) -> Unit)? = remember(dex != null, current) {
            if (dex == null || current == "DEX") null else { species: Int ->
                val tab = current
                val suggestions = showSuggestions
                val stats = showBattleStats
                val controls = battleShowControls
                openDexNow(species, DexReturn(tab) {
                    selectedLabel = tab
                    if (tab == "BATTLE") { showSuggestions = suggestions; showBattleStats = stats; battleShowControls = controls }
                })
            }
        }
        // The HUD's WILD: an icon tapped there opens its entry here ([DexJump]); BACK from it goes back to the list.
        val dexJump = DexJump.request
        LaunchedEffect(dexJump, dex != null) {
            if (dexJump == null || dex == null) return@LaunchedEffect
            val jump = DexJump.take(dexJump) ?: return@LaunchedEffect
            openTab("DEX")
            dexUi.lastOpened = jump.national
            dexUi.openForm(jump.national, jump.species)
        }
        // The window over the game (one screen): L / R step along the bar (round, like the game's own pages), from the gear
        // when a tab opened from MORE is up. Under everything a tab registers, so a page of its own can take them.
        val stepTab: (Int) -> Unit = { step ->
            // A blocked game's tabs all open its notice: they stay in the round.
            val usable = tabs.filter { !snapshot.unsupported || snapshot.blocked != null || it in WITHOUT_GAME_DATA || it == "SETTINGS" || it == "MORE" }
            val at = usable.indexOf(tabs.getOrNull(selectedIdx)).coerceAtLeast(0)
            openTab(usable[(at + step).mod(usable.size)])
        }
        CompanionKeyHandler { key, repeat ->
            if (repeat || key != MenuKey.L && key != MenuKey.R) return@CompanionKeyHandler false
            clickSound()
            stepTab(if (key == MenuKey.R) 1 else -1)
            true
        }
        // The window over the game, or the buttons brought down here by X: L / R at the bar's ends, the buttons that
        // step it - slid in from the screen's sides as the buttons arrive, out as they leave.
        val shoulderHints by androidx.compose.animation.core.animateFloatAsState(
            if (LocalCompanionWindow.current || LocalShoulderHints.current) 1f else 0f, tween(SHOULDER_HINT_MS), label = "shoulderHints",
        )

        Box(modifier = Modifier.fillMaxSize().background(AppColors.bgBottom)) {
            // Per-game party-menu background, pixel-scaled to fill - behind
            // every tab (SETTINGS and STATES' OPTION-style windows included),
            // except behind a bag screen with its own backdrop (Emerald),
            // faded in while ITEMS is showing.
            // No game detected yet: the app's own stripes, not a guess.
            // The party backdrop stays put under the bag's, which fades in over it: a
            // crossfade dimmed both halfway and showed the dark fill between them (a
            // flicker on every BAG visit, plainest on Yellow's white on white).
            if (snapshot.blocked != null) {
                // A game its makers asked PokeDaisy not to read: plain black, no art of the app's or the game's.
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black))
            } else if (game == null) {
                AppBackdrop()
            } else if (game.isPmd) {
                PmdBackdrop()
            } else if (game.isConquest) {
                ConquestBackdrop()
            } else {
                // The game's party art only behind the game's own screens (party, bag, boxes, battle, map, card, the waiting
                // party); the app's own screens (HOME, SETTINGS, DEX, GUIDE, STATES, MORE...) sit on the theme's backdrop
                // (the user's call, 2026-11-24: the party art didn't fit them). A Game Boy or 3DS game keeps its own look.
                val gameArt = game.isGameBoyGame || game.isN3ds && CompanionSkins.n3dsOwnLook || com.pokedaisy.app.companion.data.battleRevolution || current in GAME_ART_TABS || GameStart.waiting && current in WAITING_TABS
                val themeShown by androidx.compose.animation.core.animateFloatAsState(if (gameArt) 0f else 1f, tween(200), label = "theme-backdrop")
                if (themeShown < 1f) GameBackdrop(game)
                if (themeShown > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = themeShown }) { ThemeBackdrop() }
                // The BATTLE tab: the DS battle screens' mint and Poké Ball (a Game Boy game keeps its own plain look).
                val battleBackdrop by androidx.compose.animation.core.animateFloatAsState(
                    if (current == "BATTLE" && !game.isGameBoyGame && !com.pokedaisy.app.companion.data.battleRevolution) 1f else 0f, tween(220), label = "battle-backdrop",
                )
                // BATTLE STYLE > GEN 5: Black's dark closed-ball screen instead, behind INFO / SUGGESTIONS too.
                val gen5Backdrop = settings?.battleStyle == com.pokedaisy.app.companion.BattleStyle.GEN5 && !gen1Buttons
                if (battleBackdrop > 0f) {
                    if (gen5Backdrop) Gen5BattleBackdrop(Modifier.fillMaxSize().graphicsLayer { alpha = battleBackdrop })
                    else BattleBackdrop(Modifier.fillMaxSize().graphicsLayer { alpha = battleBackdrop })
                }
                AnimatedVisibility(
                    visible = current == "ITEMS" && hasItemsBackdrop(game),
                    enter = fadeIn(tween(200)), exit = fadeOut(tween(200)), label = "tab-backdrop",
                ) { ItemsBackdrop(game, Modifier.fillMaxSize()) }
                // VIEW MODERN's PARTY: X / Y's striped backdrop over the whole tab, in the THEME's colours (the user's call,
                // 2026-11-29: the party on the whole screen, not in a window).
                val modernPartyBack = modernView && !game.isGameBoyGame && !game.isPmd && current == "PARTY"
                val xyBack = modernPartyTint()
                AnimatedVisibility(
                    visible = modernPartyBack,
                    enter = fadeIn(tween(200)), exit = fadeOut(tween(200)), label = "party-backdrop",
                ) { XyBackdrop(Modifier.fillMaxSize(), xyBack) }
                // BOXES: the PC screen's peach backdrop, the same way.
                AnimatedVisibility(
                    visible = current == "BOXES",
                    enter = fadeIn(tween(200)), exit = fadeOut(tween(200)), label = "boxes-backdrop",
                ) { PcBackdrop() }
                // The Pokédex's own screen (Black's green grid), the same way.
                dsDexPattern(game)?.let { dex ->
                    AnimatedVisibility(
                        visible = current == "DEX",
                        enter = fadeIn(tween(200)), exit = fadeOut(tween(200)), label = "dex-backdrop",
                    ) { DsBackdrop(dex) }
                }
            }

            // TAB BAR > POSITION / SIZE: along the bottom (the default) or the top, or a rail down one side; COMPACT draws it lower.
            val barPlace = com.pokedaisy.app.companion.ui.theme.CustomLook.tabBarPlace
            val barCompact = com.pokedaisy.app.companion.ui.theme.CustomLook.tabBarCompact
            val sideRail: @Composable () -> Unit = {
                val tight = OptionColors.joined
                val icons = com.pokedaisy.app.companion.ui.theme.CustomLook.tabIcons && !com.pokedaisy.app.companion.ui.theme.CustomLook.tabIconsNamed
                // As wide as an icon chip with icons; with names (ICONS + NAMES too), room for the longest (they narrow their letters past it).
                val railW = if (icons) (if (barCompact) 44.dp else 56.dp) else (if (barCompact) 92.dp else 112.dp)
                val gap = if (tight) 3.dp else 4.dp
                CompositionLocalProvider(LocalTabBarCompact provides barCompact) {
                    Column(
                        Modifier.fillMaxHeight().width(railW).wizardTarget(WizardFocus.TAB_BAR).padding(
                            start = if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.RIGHT) (if (tight) 4.dp else 8.dp) else 0.dp,
                            end = if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.LEFT) (if (tight) 4.dp else 8.dp) else 0.dp,
                        ).navDock().modernTabBar(),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        tabs.forEachIndexed { i, title ->
                            val open = { openTab(title) }
                            val cell = Modifier.fillMaxWidth().weight(1f)
                            when (title) {
                                "SETTINGS" -> IconTabChip(PixelIcons.gear, tr("Settings"), selectedIdx == i, open, cell, slot = i, side = true)
                                "MORE" -> IconTabChip(PixelIcons.more, tr("MORE"), selectedIdx == i, open, cell.testTag("tab-MORE"), slot = i, side = true)
                                com.pokedaisy.app.companion.HomeTab.ID -> IconTabChip(PixelIcons.home, tr("HOME"), selectedIdx == i, open, cell.testTag("tab-HOME"), slot = i, side = true)
                                else -> {
                                    val usable = !snapshot.unsupported || snapshot.blocked != null || title in WITHOUT_GAME_DATA
                                    TabChip(companionTabLabel(title), selectedIdx == i && usable, cell.testTag("tab-$title"), enabled = usable, slot = i, id = title, onClick = open)
                                }
                            }
                        }
                    }
                }
            }
            val tabBar: @Composable () -> Unit = {
                // IntrinsicSize.Min + fillMaxHeight on every chip: the icon-only
                // SETTINGS chip stretches to the text chips' height.
                // A style's windows sit closer: the bar a few pixels under them, its chips a pixel apart.
                val tight = OptionColors.joined
                val barPad = if (tight) 4.dp else 8.dp
                CompositionLocalProvider(LocalTabBarCompact provides barCompact) {
                Row(
                    // CUSTOMIZE's preview spotlights it on the TAB BAR step.
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).wizardTarget(WizardFocus.TAB_BAR).padding(
                        top = if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.TOP) 0.dp else barPad,
                        bottom = if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.TOP) barPad else 0.dp,
                    ).navDock().modernTabBar(),
                    horizontalArrangement = Arrangement.spacedBy(if (tight) 3.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (shoulderHints > 0f) ShoulderHint("L", shoulderHints) { stepTab(-1) }
                    tabs.forEachIndexed { i, title ->
                        val open = { openTab(title) }
                        if (title == "SETTINGS") {
                            IconTabChip(PixelIcons.gear, tr("Settings"), selectedIdx == i, open, slot = i)
                        } else if (title == "MORE") {
                            IconTabChip(PixelIcons.more, tr("MORE"), selectedIdx == i, open, Modifier.testTag("tab-MORE"), slot = i)
                        } else if (title == com.pokedaisy.app.companion.HomeTab.ID) {
                            // HOME: the house, like the gear at the other end.
                            IconTabChip(PixelIcons.home, tr("HOME"), selectedIdx == i, open, Modifier.testTag("tab-HOME"), slot = i)
                        } else {
                            // A blocked game's tabs can be opened: each shows its notice (the reason and its link).
                            val usable = !snapshot.unsupported || snapshot.blocked != null || title in WITHOUT_GAME_DATA
                            TabChip(companionTabLabel(title), selectedIdx == i && usable, Modifier.weight(1f).testTag("tab-$title"), enabled = usable, slot = i, id = title, onClick = open)
                        }
                    }
                    if (shoulderHints > 0f) ShoulderHint("R", shoulderHints) { stepTab(1) }
                }
                }
            }
            // A phone upright with no room above the companion: its grip sits in here, over the backdrop.
            val topInset = with(LocalDensity.current) { LocalCompanionTopInset.current.toDp() }
            // BATTLE STYLE > GEN 5's controls go edge to edge: they spill over the tab area's margin (`bleed`) and the tab
            // bar sits on a dark dock under them (only while they're up - INFO / SUGGESTIONS keep the usual frame). The margin
            // itself never changes: easing it away resized every other tab sliding in or out with them (the user's report).
            // (The same test as the BATTLE tab's pane picking "CONTROLS" below.)
            val controlsPane = if (!battleInfo) battleInput != null && snapshot.controlsFit(battleInput) && !LocalCompanionWindow.current
            else !showSuggestions && !showBattleStats && ((canUseControls && battleShowControls) || holdControls)
            val gen5Full = current == "BATTLE" && controlsPane &&
                settings?.battleStyle == com.pokedaisy.app.companion.BattleStyle.GEN5 && !gen1Buttons
            // A short screen: less margin round the tabs, every pixel of its height counts.
            // A style's (joined windows) runs closer to the screen's edges.
            val margin = when {
                OptionColors.joined -> if (LocalShortCompanion.current) 4.dp else 6.dp
                LocalShortCompanion.current -> 8.dp
                else -> 12.dp
            }
            val dock by androidx.compose.animation.core.animateFloatAsState(if (gen5Full) 1f else 0f, tween<Float>(220).unlessStill(), label = "gen5-dock")
            // Nothing over the tab area: the controls spill over the top margin too.
            val nothingAbove = topStrip == null && statusBar == null && !(loaded && !snapshot.connected)
            // The window's X (no room beside it): at the end of the companion's top bar - the status bar, else SETTINGS' title.
            val barClose = LocalTopBarClose.current.takeIf { topStrip == null }
            val offscreenForeground = if (!modernView && !com.pokedaisy.app.companion.LightCompanion.on) {
                Modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            } else Modifier
            Column(modifier = Modifier.fillMaxSize().then(offscreenForeground).padding(top = topInset).padding(margin)) {
                if (topStrip != null) {
                    Box { topStrip() }
                    Spacer(Modifier.height(8.dp))
                }
                // SETTINGS > STATUS BAR on the companion: the game's strip over the tabs.
                if (statusBar != null) {
                    CompositionLocalProvider(LocalTopBarClose provides barClose) { WithTopBarClose { Box(it) { statusBar() } } }
                    Spacer(Modifier.height(8.dp))
                }
                if (loaded && !snapshot.connected) {
                    ErrorBanner(snapshot.error ?: tk("no data yet"))
                    Spacer(Modifier.height(8.dp))
                }

                // One AnimatedContent for the whole tab area (not just a
                // plain `when`) so switching tabs - the most common
                // navigation in this screen - slides/crossfades instead of
                // cutting instantly. Direction follows `tabs`' own order
                // (forward = moving right along the tab bar) so it reads as
                // a coherent strip rather than a random left/right flicker.
                // An open summary is its own pane of the PARTY tab, so opening
                // and closing it animates too (a zoom rather than a slide).
                val openDetail = detailIndex?.takeIf { it in snapshot.party.indices }
                // Kept past closing, for the summary's exit animation.
                val lastDetail = remember { mutableStateOf(0) }
                openDetail?.let { lastDetail.value = it }
                val lastDexEntry = remember { mutableStateOf(1) }
                dexUi.open?.let { lastDexEntry.value = it }
                val pane = when {
                    // A ROM the companion can't read: only SETTINGS stays usable.
                    snapshot.unsupported && current != "SETTINGS" && !(current in WITHOUT_GAME_DATA && (snapshot.blocked == null || current != "TYPES")) && current != "MORE" -> "UNSUPPORTED"
                    // STATES / SETTINGS / ACHIEVEMENTS / MORE work before the game's data does.
                    !loaded && current != "STATES" && current != "SETTINGS" && current !in WITHOUT_GAME_DATA && current != "MORE" -> "LOADING"
                    current in cachedTabs -> "LOADING"
                    GameStart.waiting && current in WAITING_TABS -> "WAITING"
                    current == "PARTY" && openDetail != null -> "PARTY/DETAIL"
                    current == "DEX" && dexUi.open != null -> "DEX/DETAIL"
                    current == "BOXES" && openBoxMon != null && boxesUi.swapping != null -> "BOXES/SWAP"
                    current == "BOXES" && openBoxMon != null -> "BOXES/DETAIL"
                    else -> current
                }
                // When the last switch was moments ago (a player tapping through tabs), cut
                // instead of animating: every pane still sliding out stays composed, and
                // a run of quick taps stacked up several full tabs at once.
                val lastSwitch = remember { arrayOfNulls<TimeSource.Monotonic.ValueTimeMark>(1) }
                if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.TOP) tabBar()
                Row(Modifier.weight(1f).fillMaxWidth()) {
                if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.LEFT) sideRail()
                // The tab area, with RetroAchievements' live indicators in its corner.
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    CompositionLocalProvider(LocalDexLink provides dexLink) {
                    AnimatedContent(
                        targetState = pane,
                        transitionSpec = {
                            val now = TimeSource.Monotonic.markNow()
                            // TWEAKS > TAB ANIMATIONS off: every switch cuts.
                            val rapid = lastSwitch[0]?.let { now - it < RAPID_SWITCH } == true || !CompanionTweaks[CompanionTweaks.Tweak.TAB_ANIMATIONS]
                            lastSwitch[0] = now
                            if (rapid) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (targetState == "LOADING" || initialState == "LOADING" || targetState == "WAITING" || initialState == "WAITING") {
                                fadeIn(tween(250)) togetherWith fadeOut(tween(200))
                            } else if (targetState.substringBefore('/') == initialState.substringBefore('/')) {
                                // A tab's own summary opening / closing: a zoom rather than a slide.
                                (fadeIn(tween(200)) + scaleIn(tween(220), initialScale = 0.94f)) togetherWith
                                    (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.94f))
                            } else {
                                val forward = barIndex(targetState.substringBefore('/')) >= barIndex(initialState.substringBefore('/'))
                                (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { w -> if (forward) w / 6 else -w / 6 }) togetherWith
                                    (fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { w -> if (forward) -w / 6 else w / 6 })
                            }.using(SizeTransform(clip = false))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "tab-content",
                    ) { paneKey ->
                        val tab = paneKey.substringBefore('/')
                        // MAP and BATTLE both bypass the GbaWindow card entirely -
                        // MAP wants the full tab area for the map image itself
                        // (see MapScreen's own semi-transparent label instead of
                        // a bordered/padded frame), and BATTLE's own chunky
                        // colored buttons/cards already carry their own borders,
                        // so the cream window behind them just read as a
                        // mismatched extra layer.
                        if (paneKey == "UNSUPPORTED") {
                            val picker = snapshot.gamePicker?.takeIf { gamePick != null }
                            val blocked = snapshot.blocked
                            if (blocked != null) {
                                BlockedView(blocked, settings?.let { st -> { url: String -> st.openUrl(url) } }, Modifier.fillMaxSize())
                            } else if (picker != null && !picker.declined) {
                                GamePickerPage(picker, gamePick!!, askForSupport, Modifier.fillMaxSize())
                            } else {
                                UnsupportedView(snapshot.error, askForSupport, picker?.let { { pickerOpen = true } }, Modifier.fillMaxSize())
                            }
                        } else if (paneKey == "LOADING") {
                            LoadingView(snapshot.error, Modifier.fillMaxSize())
                        } else if (paneKey == "WAITING") {
                            WaitingView(Modifier.fillMaxSize())
                        } else if (paneKey == "PARTY/DETAIL") {
                            // A mon's summary takes over the whole tab (back returns to the slots).
                            val shownSlot = lastDetail.value.coerceIn(0, (snapshot.party.size - 1).coerceAtLeast(0))
                            MonDetailScreen(
                                snapshot.party, shownSlot,
                                onIndexChange = { detailIndex = it },
                                onBack = { detailIndex = null },
                                onOpenDex = if (dex != null) { { i ->
                                    snapshot.party.getOrNull(i)?.takeIf { !it.isEgg }?.let { mon ->
                                        openDexFor(mon.species, DexReturn("PARTY") { selectedLabel = "PARTY"; detailIndex = i })
                                    }
                                } } else null,
                                learn = learnContext,
                                hintsOn = hintsOn,
                                itemUse = itemUse,
                                dexTables = dex?.tables,
                                // The PC's DEPOSIT, where its moves work and the boxes are read: pick a box.
                                onDeposit = if (pcBoxes != null && itemUse?.canSwapBox() == true) {
                                    { boxesUi.depositing = shownSlot }
                                } else null,
                            )
                            val depositSlot = boxesUi.depositing
                            val depositMon = depositSlot?.let { snapshot.party.getOrNull(it) }
                            if (pcBoxes != null && itemUse != null && depositSlot != null && depositMon != null) {
                                val deposit = { box: Int ->
                                    boxesUi.depositing = null
                                    val boxName = pcBoxes.boxes[box].name
                                    itemUse.depositToBox(depositSlot, depositMon.personality, box) { r ->
                                        // Gone from the party: back on its slots, where the move plays.
                                        if (r == com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED) detailIndex = null
                                        boxesUi.moved(r, "DEPOSIT", boxDepositMessage(r, depositMon, boxName)) {
                                            BoxSwapAnim(null, depositMon, boxName, boxDepositMessage(r, depositMon, boxName))
                                        }
                                    }
                                }
                                // A game whose moves reach only the current box (Crystal) deposits there: no pick.
                                if (itemUse.boxMovesCurrentOnly()) LaunchedEffect(depositSlot) { deposit(pcBoxes.currentBox) }
                                else BoxDepositPicker(pcBoxes, depositMon, onPick = deposit, onDismiss = { boxesUi.depositing = null })
                            }
                            BoxSwapNotice(boxesUi)
                        } else if (paneKey == "BOXES/DETAIL" && pcBoxes != null) {
                            // A box Pokémon's summary, like PARTY's: up / down page through the box.
                            val boxIndex = boxesUi.boxOf(pcBoxes)
                            val inBox = boxSummaryList(pcBoxes.boxes[boxIndex])
                            MonDetailScreen(
                                inBox, lastBoxMon.value.coerceIn(0, (inBox.size - 1).coerceAtLeast(0)),
                                onIndexChange = { i -> boxesUi.open = i; boxesUi.looked = pcBoxes.boxes[boxIndex].mons.indexOf(inBox.getOrNull(i)) },
                                onBack = { boxesUi.open = null },
                                // Its DEX entry; BACK there comes back to this box Pokémon's summary.
                                onOpenDex = if (dex != null) { { i ->
                                    inBox.getOrNull(i)?.takeIf { !it.isEgg }?.let { mon ->
                                        openDexFor(mon.species, DexReturn("BOXES") { selectedLabel = "BOXES"; boxesUi.open = i })
                                    }
                                } } else null,
                                dexTables = dex?.tables,
                                partyBadge = itemUse?.partyBadge,
                                // WITHDRAW into the party; with six there, SWAP's pick instead. Crystal: the current box only.
                                onWithdraw = if (itemUse?.canSwapBox() == true &&
                                    (!itemUse.boxMovesCurrentOnly() || boxIndex == pcBoxes.currentBox)) {
                                    {
                                        val boxMon = inBox.getOrNull(lastBoxMon.value)
                                        val slot = pcBoxes.boxes[boxIndex].mons.indexOf(boxMon)
                                        if (boxMon != null && slot >= 0) {
                                            if (snapshot.party.size >= 6) boxesUi.swapping = boxMon
                                            else {
                                                val boxName = pcBoxes.boxes[boxIndex].name
                                                itemUse.withdrawFromBox(boxIndex, slot, boxMon.personality) { r ->
                                                    // Out of the box: back on it, where the move plays.
                                                    if (r == com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED) boxesUi.open = null
                                                    if (r == com.pokedaisy.app.companion.data.BoxSwapResult.PARTY_FULL) boxesUi.swapping = boxMon
                                                    else boxesUi.moved(r, "WITHDRAW", boxWithdrawMessage(r, boxMon, boxName)) {
                                                        BoxSwapAnim(boxMon, null, boxName, boxWithdrawMessage(r, boxMon, boxName))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else null,
                                // MOVE to another box, the PC's MOVE PKMN W/O MAIL (Gold, Silver, Crystal).
                                onMove = if (itemUse?.canMoveBetweenBoxes() == true && pcBoxes.boxes.size > 1) {
                                    { inBox.getOrNull(lastBoxMon.value)?.let { boxesUi.moving = it } }
                                } else null,
                            )
                            val moveMon = boxesUi.moving
                            if (itemUse != null && moveMon != null) {
                                BoxMovePicker(pcBoxes, boxIndex, moveMon, onDismiss = { boxesUi.moving = null }, onPick = { to ->
                                    boxesUi.moving = null
                                    val slot = pcBoxes.boxes[boxIndex].mons.indexOf(moveMon)
                                    val boxName = pcBoxes.boxes[to].name
                                    if (slot >= 0) itemUse.moveBetweenBoxes(boxIndex, slot, moveMon.personality, to) { r ->
                                        // Gone from this box: back on it, the message over it.
                                        if (r == com.pokedaisy.app.companion.data.BoxMoveResult.MOVED) boxesUi.open = null
                                        boxesUi.swapTitle = "MOVE"
                                        boxesUi.swapMessage = boxMoveMessage(r, moveMon, boxName)
                                    }
                                })
                            }
                            BoxSwapNotice(boxesUi)
                        } else if (paneKey == "BOXES/SWAP" && pcBoxes != null) {
                            val boxIndex = boxesUi.boxOf(pcBoxes)
                            val boxMon = boxesUi.swapping
                            BoxSwapPicker(
                                boxMon, snapshot.party,
                                onCancel = { boxesUi.swapping = null },
                                onPick = { partySlot, partyMon ->
                                    val slot = pcBoxes.boxes[boxIndex].mons.indexOf(boxMon)
                                    if (boxMon == null || slot < 0 || itemUse == null) boxesUi.swapping = null
                                    else itemUse.swapBox(boxIndex, slot, boxMon.personality, partySlot, partyMon.personality) { r ->
                                        boxesUi.swapping = null
                                        val boxName = pcBoxes.boxes[boxIndex].name
                                        val message = boxSwapMessage(r, boxMon, partyMon, boxName)
                                        // Back on the box, the two trading places, then the message under them.
                                        if (r == com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED) boxesUi.open = null
                                        boxesUi.moved(r, "SWAP", message) { BoxSwapAnim(boxMon, partyMon, boxName, message) }
                                    }
                                },
                            )
                        } else if (tab == "BOXES" && pcBoxes != null) {
                            BoxesScreen(
                                pcBoxes, boxesUi, snapshot.pokedex?.tables, Modifier.fillMaxSize(),
                                onSort = boxSorter?.let { { boxesUi.confirmSort = true } },
                                sorting = boxesUi.sorting,
                                onChangeBox = startBoxChange?.let { { to: Int -> boxesUi.confirmChange = to } },
                            )
                            if (startBoxSort != null) BoxSortConfirm(boxesUi, startBoxSort)
                            if (startBoxChange != null) BoxChangeConfirm(boxesUi, pcBoxes, startBoxChange)
                            BoxSwapOverlay(boxesUi, snapshot.pokedex?.tables)
                            BoxSwapNotice(boxesUi)
                        } else if (tab == "DEX" && dex != null) {
                            val holdings = remember(snapshot.party, pcBoxes, snapshot.boxSpecies) { com.pokedaisy.app.companion.data.dexHoldings(snapshot.party, pcBoxes, snapshot.boxSpecies) }
                            if (paneKey == "DEX/DETAIL") {
                                PokedexEntryScreen(
                                    dex, dexUi, lastDexEntry.value, guide = snapshot.guideTables, holdings = holdings,
                                    onBack = dexReturn?.let { r ->
                                        {
                                            dexUi.open = null
                                            dexReturn = null
                                            // A battle that ended meanwhile (JUMP TO BATTLE off) has no tab to go back to: the list then.
                                            if (r.tab in tabs || r.tab in hiddenTabs) r.restore()
                                        }
                                    },
                                )
                            } else PokedexScreen(dex, dexUi, holdings = holdings, guide = snapshot.guideTables)
                        } else if (game.isConquest && (tab in CONQUEST_OWN_TABS || tab == "BATTLE")) {
                            ConquestTab(tab, snapshot.conquest, conquestUi) { w -> conquestUi.warrior = w; conquestUi.mon = -1; openTab("PARTY") }
                        } else if (tab == "GUIDE" && guide != null) {
                            if (noticeAccepted) GuideScreen(guide, guideUi, snapshot)
                            else GuideNotice(
                                verified = guide.text?.verified != false,
                                kitAuthor = kitGuide?.takeIf { !it.official }?.author,
                                onAccept = { noticeKey?.let { settings?.acceptGuideNotice(it) }; noticeAccepted = true },
                                onBack = { selectedLabel = backTab },
                            )
                        } else if (tab == "CARD" && card == null && snapshot.trainer != null) {
                            snapshot.trainer?.let { GlanceCardScreen(snapshot, it, Modifier.fillMaxSize()) }
                        } else if (tab == "CARD" && card != null && cardArt?.style == card.style) {
                            // The game's own card fills the tab, over the backdrop.
                            TrainerCardScreen(card, cardArt, Modifier.fillMaxSize(), initialBack = initialCardBack)
                        } else if (tab == com.pokedaisy.app.companion.HomeTab.ID) {
                            // HOME (docs/plans/companion-home.md): the player's cards and shortcuts, each opening its tab.
                            val homeCards = com.pokedaisy.app.companion.HomeTab.cards(settings?.homeCards ?: com.pokedaisy.app.companion.HomeTab.DEFAULT_CARDS)
                            // NUZLOCKE switched off isn't a shortcut, as it isn't a filler on the bar.
                            // CUSTOMIZE's preview shows every shortcut picked: its invented game has few of the tabs they open.
                            val stored = settings?.homeShortcuts ?: com.pokedaisy.app.companion.HomeTab.DEFAULT_SHORTCUTS
                            val homeShortcuts = if (LocalWizardTargets.current != null) com.pokedaisy.app.companion.HomeTab.places(stored).filter { it.isNotEmpty() }
                                else com.pokedaisy.app.companion.HomeTab.shortcuts(stored, available.filter { it != "NUZLOCKE" || com.pokedaisy.app.companion.Nuzlocke.on }) { homeActions?.quick?.offered(it) == true }
                            val fromHome = { id: String -> openTab(id); homeReturn = id }
                            CompositionLocalProvider(LocalTopBarClose provides barClose.takeIf { statusBar == null }) { HomeScreen(
                                snapshot, homeCards, homeShortcuts, card, statusBarShown = statusBar != null, gameName = settings?.gameName.orEmpty(),
                                onOpenMon = { i -> fromHome("PARTY"); detailIndex = i },
                                onOpenTab = fromHome,
                                trainerTab = listOf("CARD", "DEX").firstOrNull { it in available },
                                actions = homeActions,
                                // SETTINGS > HOME TAB, its way back here.
                                onEdit = settings?.let { { fromHome("SETTINGS"); settingsUi.startHomeEdit() } },
                            ) }
                        } else if (tab == "JOBS") {
                            PmdJobsScreen(snapshot)
                        } else if (tab == "DUNGEON") {
                            PmdDungeonScreen(snapshot)
                        } else if (tab == "PARTY" && game.isPmd) {
                            PmdTeamScreen(snapshot)
                        } else if (tab == "GUIDE" && game.isN3ds) {
                            XyGuideTab(snapshot.location.mapSecName, Modifier.fillMaxSize(), snapshot.party) { species -> xyDexUi.open = species; openTab("DEX") }
                        } else if (tab == "DEX" && game.isN3ds) {
                            // PARTY + PC: what the save holds now, once the boxes are read (eggs don't count).
                            val held = remember(snapshot.party, snapshot.pcBoxes) {
                                snapshot.pcBoxes?.let { pc -> (snapshot.party + pc.boxes.flatMap { it.mons.filterNotNull() }).filter { !it.isEgg }.map { it.species }.toSet() }
                            }
                            XyDexTab(xyDexUi, Modifier.fillMaxSize(), held)
                        } else if (tab == "MAP" && game.isN3ds) {
                            XyMapNow.spot?.let { XyMapTab(it, snapshot.location.mapSecName, game, Modifier.fillMaxSize()) }
                        } else if (tab == "MAP") {
                            MapScreen(snapshot, modifier = Modifier.fillMaxSize(), fly = fly)
                        } else if (tab == "PARTY") {
                            // Party slots are the game's own boxes (or FireRed-like
                            // ones) over the party-menu backdrop - no extra window
                            // behind them, and the full tab area for bigger slots.
                            var swapNotice by remember { mutableStateOf<ItemNotice?>(null) }
                            // Pokemon X: its own party screen's slots (the game's smooth look, not the pixel ones).
                            // A 3DS game: the app's party like every game's (VIEW MODERN: X / Y's pills, in the game's colours on
                            // GAME COLORS, the theme's on MY THEME; RETRO: the pixel slots). Battle Revolution: its panels in glass.
                            if (com.pokedaisy.app.companion.data.battleRevolution) PbrPartyScreen(snapshot.party, onMonClick = { detailIndex = snapshot.party.indexOf(it) })
                            else PartyScreen(
                                snapshot.party, onMonClick = { detailIndex = snapshot.party.indexOf(it) },
                                onSwap = itemUse?.takeIf { it.canReorderParty() }?.let { use ->
                                    { a, b -> use.reorderParty(a, b) { r -> partySwapMessage(r)?.let { swapNotice = ItemNotice(0, it, ok = false) } } }
                                },
                            )
                            // In a box of its own: this pane stretches what's put straight in it.
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                ItemNoticeHost(swapNotice, rememberGbaTextMetrics(), Modifier.padding(top = 12.dp)) { swapNotice = null }
                            }
                            // A DEPOSIT that went through plays over the party, then says so.
                            BoxSwapOverlay(boxesUi, snapshot.pokedex?.tables)
                            BoxSwapNotice(boxesUi)
                        } else if (tab == "SETTINGS") {
                            // Draws its own OPTION-screen windows, no cream card behind them.
                            CompositionLocalProvider(LocalTopBarClose provides barClose.takeIf { statusBar == null }) {
                            CompanionSettingsScreen(
                                settings, available,
                                onTabsChanged = { chosenTabs = it },
                                initialPage = initialSettingsPage,
                                ui = settingsUi,
                                statusBarShown = statusBar != null,
                                playsAs = snapshot.gamePicker?.takeIf { gamePick != null }?.let { p ->
                                    p.options.firstOrNull { it.id == p.current }?.title?.let(::shortGameTitle) ?: tk("NOT SET")
                                },
                                onPlaysAs = { pickerOpen = true },
                                kit = snapshot.kit,
                                onHomeEdited = { homeReturn = null; settingsUi.leaveHomeEdit(); selectedLabel = com.pokedaisy.app.companion.HomeTab.ID },
                            )
                            }
                        } else if (tab == "MORE") {
                            MoreScreen(
                                hiddenTabs,
                                onOpen = { backTab = "MORE"; popupReturn = null; selectedLabel = it },
                                // The link to SETTINGS > TAB BAR; its BACK returns to SETTINGS' options, like any page.
                                onConfigure = { settingsUi.page = Page.TABS; openTab("SETTINGS") },
                                usable = { !snapshot.unsupported || snapshot.blocked != null || it in WITHOUT_GAME_DATA },
                            )
                        } else if (tab == "MISSIONS") {
                            MissionsScreen(snapshot.missions)
                        } else if (tab == "TYPES") {
                            TypesScreen(snapshot.unsupported, settings)
                        } else if (tab == "HUNT") {
                            HuntScreen(snapshot, slots, restart = settings?.let { s -> { s.restartGame() } })
                        } else if (tab == "NUZLOCKE") {
                            NuzlockeScreen(snapshot.regionMapSectionId, snapshot.location.mapSecName, settings?.gameName.orEmpty())
                        } else if (tab == "ACHIEVEMENTS") {
                            AchievementsScreen(achievements, focus = achievementFocus, onFocused = { achievementFocus = null })
                        } else if (tab == "STATES") {
                            // Same: its own OPTION-style windows over the backdrop.
                            StatesScreen(slots, snapshot.frameCounter)
                        } else if (tab == "ITEMS") {
                            // Draws its own bag-screen panels (folder tabs + list
                            // window) straight over the game backdrop, like PARTY.
                            val tmTables = learnContext?.tables
                            // A Game Boy game's TMs: its TechnicalMachines / TMHMMoves (GbTmMoves), not the GBA tables.
                            val gb = activeGame.isGen1 || activeGame.isGen2
                            val gbRom = if (gb) com.pokedaisy.app.companion.data.Gen1Dex.rom else null
                            val tmMoves = rememberLoaded(gb, activeGame, gbRom, tmTables, cached = { null }, load = {
                                if (gb) com.pokedaisy.app.companion.data.GbTmMoves.names()
                                else tmTables?.let { com.pokedaisy.app.companion.data.MoveLearning.tmMoveNames(it) }
                            }).orEmpty()
                            ItemsScreen(
                                snapshot.items, modifier = Modifier.fillMaxSize(), itemUse = itemUse, tmMoves = tmMoves, party = snapshot.party,
                                pcItems = snapshot.pcItems,
                                itemExtra = { item, text, shadow ->
                                    learnContext?.let { ctx -> TmLearnersRow(ctx, snapshot.party, item, text, shadow, rememberGbaTextMetrics()) }
                                    if (game.isN3ds) XyTmLearnersRow(snapshot.party, item, rememberGbaTextMetrics())
                                    ItemPlacesRow(guide?.id, item, text, shadow, rememberGbaTextMetrics(1f))
                                },
                            )
                        } else if (tab == "BATTLE") {
                            // Three full-tab panes: the touch controls, and the
                            // INFO / SUGGESTIONS summaries they open (each with
                            // its own Back). Controls come and go with every turn
                            // change, so the crossfade is also the "battle screen
                            // showing and hiding" animation.
                            val battlePane = when {
                                // No INFO to fall back on: the buttons, waiting between turns, or - where there are none
                                // (a double battle, the window over the game) - a word to use the game's own menu.
                                !battleInfo -> if (battleInput != null && snapshot.controlsFit(battleInput) && !LocalCompanionWindow.current) "CONTROLS" else "PLAIN"
                                showSuggestions -> "SUGGESTIONS"
                                showBattleStats -> "STATS"
                                canUseControls && battleShowControls -> "CONTROLS"
                                holdControls -> "CONTROLS"
                                else -> "INFO"
                            }
                            AnimatedContent(
                                targetState = battlePane,
                                transitionSpec = {
                                    ((fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f)) togetherWith
                                        fadeOut(tween(140))).unlessStill().using(SizeTransform(clip = false))
                                },
                                modifier = Modifier.fillMaxSize(),
                                label = "battle-pane",
                            ) { p ->
                                when (p) {
                                    "CONTROLS" -> BattleControlsScreen(
                                        // A double's second Pokémon choosing: its moves, its BACK.
                                        activeMon = snapshot.battlePlayer.getOrNull(askingIndex(snapshot, askedBattler)),
                                        secondChoosing = secondChoosing,
                                        foesOut = snapshot.battleOpponent,
                                        party = snapshot.party,
                                        battleInput = battleInput,
                                        battleInputState = inputState,
                                        // GEN 5's go edge to edge, over the tab area's margin.
                                        modifier = if (settings?.battleStyle == com.pokedaisy.app.companion.BattleStyle.GEN5 && !gen1Buttons)
                                            Modifier.bleed(margin, if (nothingAbove) margin else 0.dp) else Modifier.fillMaxSize(),
                                        showHints = showHints,
                                        oneTapMoves = settings?.oneTapMoves ?: false,
                                        battleCoach = settings?.battleCoach ?: false,
                                        style = settings?.battleStyle ?: com.pokedaisy.app.companion.BattleStyle.GEN4,
                                        battleInfo = battleInfo,
                                        ranAway = holdControls,
                                        onShowInfo = { battleShowControls = false },
                                        onShowSuggestions = { showSuggestions = true },
                                        foeParty = snapshot.enemyParty,
                                        foe = fieldFoe,
                                        // A double: the two out and the one the first makes way for can't be picked.
                                        active = snapshot.takenMons,
                                        singleBattle = snapshot.battlePlayer.size == 1 && snapshot.battleOpponent.size == 1,
                                    )
                                    "PLAIN" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(tr("Use the game's own menu"), color = cardMuted, fontSize = 22.sp)
                                    }
                                    "SUGGESTIONS" -> SuggestionsScreen(
                                        party = snapshot.party,
                                        foe = infoFoes.getOrNull(0),
                                        // Back = the battle controls, whichever pane led here.
                                        onBack = { showSuggestions = false; battleShowControls = true },
                                        onShowInfo = { showSuggestions = false; battleShowControls = false },
                                        active = snapshot.battlePlayer,
                                        foeHeading = foeHeading,
                                        foeTeam = snapshot.enemyParty,
                                        seenFoes = seenFoes.toSet(),
                                        shownFoe = shownFoe,
                                        onSelectFoe = { if (foeOpens(it, seenFoes)) selectedFoe = if (it == shownFoe && selectedFoe != null) null else it },
                                        numbers = showHints && snapshot.battlePlayer.size == 1 && infoFoes.size == 1,
                                    )
                                    "STATS" -> BattleStatsScreen(
                                        infoPlayer, infoFoes, foeHeading,
                                        onBack = { showBattleStats = false },
                                    )
                                    else -> androidx.compose.runtime.CompositionLocalProvider(LocalFoeIvs provides showFoeIvs) { if (battleFocus) BattleFocusScreen(
                                        focusFoe,
                                        party = snapshot.party,
                                        // focusPlayer is empty in previews, which build the snapshot by hand
                                        battlePlayer = snapshot.focusPlayer.ifEmpty { snapshot.battlePlayer },
                                        playerBattlers = snapshot.playerBattlers,
                                        showHints = showHints,
                                        onBack = if (canUseControls) ({ battleShowControls = true }) else null,
                                        foeTeam = snapshot.enemyParty,
                                        seenFoes = focusSeen.toSet(),
                                        shownFoe = focusShown,
                                        foeHeading = focusHeading,
                                        onSelectFoe = { if (foeOpens(it, focusSeen)) selectedFoe = if (it == focusShown && selectedFoe != null) null else it },
                                        dexTables = snapshot.pokedex?.tables,
                                        isDouble = snapshot.isDoubleBattle,
                                        foesOut = snapshot.battleOpponent,
                                        asking = askingIndex(snapshot, askedBattler),
                                    )
                                    // Back only while there are controls to go back to.
                                    else BattleInfoScreen(
                                        infoPlayer, infoFoes, snapshot.isDoubleBattle,
                                        showHints = showHints,
                                        onBack = if (canUseControls) ({ battleShowControls = true }) else null,
                                        onShowSuggestions = { showSuggestions = true },
                                        onShowStats = if (showFoeIvs && infoFoes.any { it.stats != null }) ({ showBattleStats = true }) else null,
                                        foeTeam = snapshot.enemyParty,
                                        seenFoes = seenFoes.toSet(),
                                        shownFoe = shownFoe,
                                        isCaught = { species ->
                                            snapshot.pokedex?.let { d -> com.pokedaisy.app.companion.data.PokedexSource.nationalOf(d.tables, species) in d.caught } == true
                                        },
                                        foeHeading = foeHeading,
                                        // Tapping the one shown goes back to following the battle.
                                        onSelectFoe = { if (foeOpens(it, seenFoes)) selectedFoe = if (it == shownFoe && selectedFoe != null) null else it },
                                        foeDetails = foeDetails,
                                        onToggleFoeDetails = { foeDetails = !foeDetails; settings?.setFoeDetails(foeDetails) },
                                        dexTables = snapshot.pokedex?.tables,
                                        // The foe that's out, not a FOE TEAM pick (a wild battle has no team anyway).
                                        catchChances = if (selectedFoe == null) com.pokedaisy.app.companion.data.CatchChance.forSnapshot(snapshot) else emptyList(),
                                        asking = askingIndex(snapshot, askedBattler),
                                    ) }
                                }
                            }
                        }
                    }
                    }
                    AchievementIndicators(achievements, Modifier.align(Alignment.BottomEnd).padding(8.dp))
                }
                if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.RIGHT) sideRail()
                }

                if (barPlace == com.pokedaisy.app.companion.ui.theme.TabBarPlace.BOTTOM) Box(
                    Modifier.fillMaxWidth().drawBehind {
                        // Out to the screen's edges, under the margin round the bar.
                        if (dock > 0f) {
                            val mPx = margin.toPx()
                            drawRect(Gen5Dock.copy(alpha = dock), androidx.compose.ui.geometry.Offset(-mPx, 0f),
                                androidx.compose.ui.geometry.Size(size.width + 2 * mPx, size.height + mPx))
                        }
                    },
                ) { tabBar() }
            }

            // Unlocks and the like, over every tab.
            AchievementPopupHost(
                achievements, Modifier.padding(top = 12.dp), initial = initialPopup,
                onOpen = { p ->
                    if (current != "ACHIEVEMENTS") popupReturn = current
                    selectedLabel = "ACHIEVEMENTS"; detailIndex = null; showSuggestions = false; showBattleStats = false; dexUi.open = null
                    dexReturn = null
                    achievementFocus = AchievementFocus(p.achievementId, unlocked = p.kind != AchievementPopup.Kind.PROGRESS)
                },
            )

            // A feature tip, when this companion has a screen of its own (one screen: it's over the game, the HUD's view).
            if (settings != null) {
                FeatureTipHost(
                    active = settings.showsTips, roomy = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), cardModifier = Modifier.fillMaxWidth(),
                    maxWidth = 1200.dp, keys = settings::tipKeys, onTry = settings::tryTip,
                )
                FlyStyleAskHost(
                    active = settings.showsTips, roomy = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), cardModifier = Modifier.fillMaxWidth(),
                    maxWidth = 1200.dp, onAnswer = settings::answerFlyStyle,
                )
                BattleRetryAskHost(
                    asking = settings.battleRetryAsking, active = settings.showsTips, roomy = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), cardModifier = Modifier.fillMaxWidth(),
                    maxWidth = 1200.dp, onAnswer = settings::answerBattleRetry,
                )
                SpoilerAskHost(
                    active = settings.showsTips, roomy = true, onCompanion = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), cardModifier = Modifier.fillMaxWidth(),
                    maxWidth = 1200.dp,
                )
            }

            // PLAY TOGETHER ONLY: the partner's proposal over whatever tab is open, on the touchable screen when the game screen isn't
            // (settings.coopProposalHere). BACK / a tap outside hides it until the next proposal; only NO declines.
            if (settings?.coopProposalHere == true && settings.coopEnabled) {
                var lockUi by remember { mutableStateOf(settings.coopLock) }
                LaunchedEffect(settings) { while (true) { lockUi = settings.coopLock; kotlinx.coroutines.delay(300) } }
                val proposed = lockUi?.partnerProposed == true
                var dismissed by remember(proposed) { mutableStateOf(false) }
                val actions = settings.coopLockActions
                if (proposed && !dismissed && actions != null) {
                    CoopLockProposal(coopPartnerName(settings.coopState), actions) { dismissed = true }
                }
            }

            // FAST FORWARD TOGETHER, in the same place: the pick-list, the partner's YES / NO, our waiting line and a NO / no
            // answer's notice (here for a few seconds, then cleared). Polled a little faster than the lock: the pick-list opens on a tap.
            if (settings?.coopProposalHere == true && settings.coopEnabled) {
                var speedUi by remember { mutableStateOf(settings.coopSpeed) }
                LaunchedEffect(settings) { while (true) { speedUi = settings.coopSpeed; kotlinx.coroutines.delay(100) } }
                val ui = speedUi
                val actions = settings.coopSpeedActions
                if (ui != null && actions != null) {
                    val name = coopPartnerName(settings.coopState)
                    // The line at the top, like the achievement popups: at the bottom it would cover the tab bar.
                    CoopSpeedPrompts(ui, name, actions, lineAt = Alignment.TopCenter)
                    ui.notice?.let { n ->
                        if (!ui.picking && ui.asked == null && ui.waitingFor == null) CoopSpeedLine(speedNoticeText(n, name), at = Alignment.TopCenter)
                        LaunchedEffect(n) { kotlinx.coroutines.delay(3_000); actions.clearNotice() }
                    }
                }
            }

            // A joined battle's join prompt, in the same place and over FAST FORWARD TOGETHER's (it runs out): the game's buttons
            // answer it too (CoopOverlayState.key, routed by the activity whichever screen draws it).
            if (settings?.coopProposalHere == true && settings.coopEnabled) {
                settings.coopJoinPrompt?.invoke()
            }

            // EXPAND's one-time offer, in a game it knows (the Library's "NOT NOW" doesn't stop this one, once).
            if (settings?.expandOffer == true) {
                ExpandIntro(
                    rememberGbaTextMetrics(), rememberGbaTextMetrics(textScale = 1f), inGame = true,
                    onTurnOn = { settings.answerExpandOffer(true) }, onNotNow = { settings.answerExpandOffer(false) },
                )
            }

            // BEST EFFORT's notices (a match it made, a party that doubts it) and WHICH GAME IS THIS? over the tabs.
            if (gamePick != null) {
                snapshot.bestEffort?.let { be -> if (!pickerOpen) BestEffortNotices(be, gamePick, shareBestEffort, onPick = { pickerOpen = true }) }
                snapshot.gamePicker?.takeIf { pickerOpen }?.let { picker ->
                    GamePickerOverlay(picker, gamePick, askForSupport, onDismiss = { pickerOpen = false })
                }
            }
        }
    } } } }
}

/**
 * The game hasn't been played yet this boot (the title screen, the intro, CONTINUE loading the save): the RAM holds no
 * party yet, or the last one, so PARTY / BAG / MAP / CARD show [WaitingView] instead ([WAITING_TABS]). Set by the game's
 * activity; false everywhere else (previews, tests).
 */
object GameStart {
    var waiting by androidx.compose.runtime.mutableStateOf(false)
}

/** Whether a tap on the foe team's [slot] opens it: always, but with SPOILERS on HIDE only a foe that's been out ([seen]),
 * as the game shows a trainer's others only as balls. */
private fun foeOpens(slot: Int, seen: List<Int>): Boolean = !com.pokedaisy.app.companion.Spoilers.hiding || slot in seen

/** The tabs that wait for the game ([GameStart]): what they show is the save's. */
/** Tabs drawn over the game's own party art (the rest, the app's own screens, over the theme's backdrop). */
private val GAME_ART_TABS = setOf("PARTY", "ITEMS", "BOXES", "BATTLE", "MAP", "CARD")

private val WAITING_TABS = setOf("HOME", "PARTY", "ITEMS", "MAP", "CARD")

/**
 * A tab id's label: the bag tab takes the game's own word from its START menu
 * (every ROM's checked headless, native-capture/menu-shots/<rom>/start.png) -
 * BAG nearly everywhere, Unbound's CUBE, R.O.W.E.'s INVENTORY, Super Mariomon's POCKETS. ACHIEVEMENTS
 * doesn't fit a chip: CHEEVOS, RetroAchievements' own nickname for them.
 */
internal fun companionTabLabel(id: String): String = when (id) {
    "ACHIEVEMENTS" -> tr("CHEEVOS")
    "HOME" -> tr("HOME")
    // Mystery Dungeon: its menu's own words (Team, Items) and the floor.
    "PARTY" -> if (activeGame.isPmd) tr("TEAM") else if (activeGame.isConquest) tr("ARMY") else tr("PARTY")
    "LINKS" -> tr("LINKS")
    "DUNGEON" -> tr("DUNGEON")
    "JOBS" -> tr("JOBS")
    "DEX" -> tr("DEX")
    "MAP" -> tr("MAP")
    "GUIDE" -> if (activeGame.isConquest) tr("GOALS") else tr("GUIDE")
    "NUZLOCKE" -> tr("NUZLOCKE")
    "HUNT" -> tr("HUNT")
    "TYPES" -> tr("TYPES")
    // The game's own log, in its own word: Unbound's START menu MISSION LOG (its entries Missions), Odyssey's QUESTS, Rhythm's Quest Menu.
    "MISSIONS" -> if (activeGame == GameKind.ODYSSEY || activeGame == GameKind.RHYTHM) tr("QUESTS") else tr("MISSIONS")
    "CARD" -> tr("CARD")
    "BOXES" -> tr("BOXES")
    "STATES" -> tr("STATES")
    "BATTLE" -> tr("BATTLE")
    "SETTINGS" -> tr("SETTINGS")
    // The hacks' own words for the bag stay theirs.
    "ITEMS" -> when (activeGame) {
        GameKind.PMD_RED, GameKind.PMD_SKY, GameKind.PMD_TIME, GameKind.PMD_DARKNESS, GameKind.CONQUEST -> tr("ITEMS")
        GameKind.UNBOUND -> "CUBE"
        GameKind.ROWE -> "INVENTORY"
        GameKind.MARIOMON -> "POCKETS"
        GameKind.CRYSTAL, GameKind.CRYSTAL_CLEAR, GameKind.PRISM, GameKind.GOLD, GameKind.SILVER, GameKind.CRYSTAL_LEGACY, GameKind.AMBROSIA ->
            if (romLanguage == 'D') "BEUTEL" else "PACK"   // German Crystal's START menu
        GameKind.YELLOW, GameKind.RED, GameKind.BLUE, GameKind.PURE_RED, GameKind.PURE_BLUE, GameKind.PURE_GREEN, GameKind.YELLOW_LEGACY,
        GameKind.BROWN, GameKind.GREEN_JP -> tr("ITEM")   // Gen 1's START menu (the European carts' own word)
        else -> tr("BAG")
    }
    else -> id
}

/**
 * Tab text: between the list and caption sizes. The tab bar's height also
 * decides the party slots' integer pixel scale (a FireRed/Emerald slot needs
 * 57 GBA px per row for 5x), so keep it lean - a taller bar once dropped the
 * slots to 4x on the Thor.
 */
@Composable
private fun rememberTabMetrics(): GbaTextMetrics {
    // A fixed-width game font (Gen 1's 8px letters, condensed): its own size at whole pixels, crisp.
    val wide = LocalGameFont.current != null
    // TAB BAR > SIZE COMPACT: the chips' words a size down.
    val compact = LocalTabBarCompact.current
    return rememberGbaTextMetrics(if (wide || compact) 1f else 1.15f, wholePixels = wide)
}

/** TAB BAR > SIZE COMPACT ([com.pokedaisy.app.companion.ui.theme.CustomLook.tabBarCompact]) round the tab bar's chips. */
internal val LocalTabBarCompact = androidx.compose.runtime.compositionLocalOf { false }

/** The gear and MORE chips' fixed width (narrower on a short screen, which is narrow too: the text tabs keep their words). */
internal val SETTINGS_CHIP_WIDTH: androidx.compose.ui.unit.Dp
    // The bar is as tall as these are wide: 52.dp was a little too tall (the user's call, 2026-12-20).
    @Composable get() = if (LocalShortCompanion.current || LocalTabBarCompact.current) 36.dp else 43.dp

/** VIEW MODERN's: the open tab's height inside the white bar, which is twice [MODERN_BAR_PAD] more. */
private val MODERN_CHIP_WIDTH: androidx.compose.ui.unit.Dp
    @Composable get() = if (LocalTabBarCompact.current) 32.dp else if (LocalShortCompanion.current) 36.dp else 42.dp

/** The tab bar is MODERN's white capsule: not under NAVIGATOR, whose keys sit on its own dark dock. */
private val modernTabs: Boolean get() = modernButtons && !OptionColors.navTabs

/** [modernBar] behind the tabs, and the room round them. */
private fun Modifier.modernTabBar(): Modifier =
    if (!modernTabs) this else drawBehind { modernBar() }.padding(start = MODERN_BAR_PAD, top = MODERN_BAR_PAD, end = MODERN_BAR_PAD, bottom = MODERN_BAR_PAD + ModernButtons.lift)

/** Tab switches closer together than this cut instead of sliding (see the tab AnimatedContent). */
private val RAPID_SWITCH = 300.milliseconds

/** The gap between tab chips, and above the tab bar. */
internal val TAB_GAP = 4.dp

/**
 * The companion is the window over the game (one screen, SidePanel): L / R hints at the tab bar's ends, and BATTLE is
 * INFO / SUGGESTIONS only - the window is over the game's own battle menu, which the player's buttons drive there.
 */
val LocalCompanionWindow = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * The companion on the other screen of a two-screen device has the game's buttons (X on the field, PokeDaisyActivity's
 * bottom focus): L / R hints at the tab bar's ends, as in [LocalCompanionWindow], but BATTLE keeps its controls.
 */
val LocalShoulderHints = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The companion's height in GBA pixels (rememberGbaTextMetrics' unit) below which its main text goes a step smaller: the
 * RG DS's 480 px are 240, the Thor's 1080 px 360, the Duo Lite's 960 px 320. */
private const val SHORT_COMPANION_UNITS = 316

/** How long a Game Boy battle menu read is held through a busy read (the ▶ off while the game redraws). */
private const val MENU_GAP_MS = 500L

/** The companion is on a short screen ([isShortCompanion]): its text a step smaller, its fixed-size buttons smaller too
 * ([NavButtonSize], [SETTINGS_CHIP_WIDTH]). */
val LocalShortCompanion = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * The companion's size class around [content]: on a short screen (the RG DS's 640x480, [isShortCompanion]) the main text
 * a step smaller ([LocalTextStep]), as the one-screen window does on a tall one - its pixel font can't go below two
 * screen pixels a GBA pixel, so at its usual size it was as large for the screen as on a GBA, and words, rows and the
 * battle panes didn't fit - and [LocalShortCompanion] for the layouts that squeeze. [CompanionScreen] runs in it; so do
 * the screenshot tests' panes drawn on their own.
 */
@Composable
fun CompanionScreenSize(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val short = isShortCompanion(constraints.maxHeight, LocalDensity.current.density)
        CompositionLocalProvider(
            LocalTextStep provides if (short) -1 else LocalTextStep.current,
            LocalShortCompanion provides short,
            content = content,
        )
    }
}

/** [heightPx] tall at [density] is short ([SHORT_COMPANION_UNITS]). */
fun isShortCompanion(heightPx: Int, density: Float): Boolean {
    val unit = kotlin.math.floor(20f * density / 16f + 0.5f).toInt().coerceAtLeast(2)
    return heightPx in 1 until SHORT_COMPANION_UNITS * unit
}

/** A [ShoulderHint]'s width. */
internal val SHOULDER_HINT_WIDTH = 30.dp

/** How long the L / R hints take to slide in / out. */
private const val SHOULDER_HINT_MS = 220

/**
 * L or R at an end of the tab bar while the companion is the window: the shoulder button that steps the tabs, drawn
 * as one - a small grey key whose top outer corner (L's left, R's right) is the big rounded one, like the buttons. A tap
 * steps the tabs too; not a D-pad stop (the buttons do it).
 */
@Composable
private fun ShoulderHint(letter: String, shown: Float, onClick: () -> Unit) {
    val m = rememberGbaTextMetrics(1f)
    val u = m.u
    val left = letter == "L"
    val noRipple = remember { MutableInteractionSource() }
    // [shown] < 1: on its way in or out - the room for it opens from the screen's side, the key sliding in from there.
    Box(
        contentAlignment = if (left) Alignment.CenterEnd else Alignment.CenterStart,
        modifier = Modifier
            .width(SHOULDER_HINT_WIDTH * shown)
            .fillMaxHeight()
            .clipToBounds()
            .graphicsLayer { alpha = shown }
            .focusProperties { canFocus = false }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .wrapContentWidth(if (left) Alignment.End else Alignment.Start, unbounded = true)
                .requiredSize(SHOULDER_HINT_WIDTH, m.lineHeight + u * 6)
                .shoulderKey(left, u),
        ) { GbaText(letter, OptionColors.label, OptionColors.labelShadow, m, bold = gameBoldLabels()) }
    }
}

/**
 * A tab in the OPTION-screen look (see GbaMenu): framed like [OptionButton],
 * grey when idle, white with the value-red label when selected. RAINBOW gives each a colour by its [slot] in the bar.
 */
@Composable
internal fun TabChip(label: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, slot: Int = 0, id: String? = null, onClick: () -> Unit) { KeepCaps {
    val m = rememberTabMetrics()
    // NAVIGATOR: a key of the tab's own colour, white letters (it takes the place of RAINBOW's and the style's keys).
    val nav = OptionColors.navKey(slot)
    val rainbow = if (nav != null) null else OptionColors.rainbow(slot)
    val key = if (rainbow == null && nav == null) OptionColors.tabKey(selected) else null
    // TAB BAR > SHOW AS ICONS: the tab's icon (MORE's pixel tile in RETRO, its glyph in MODERN) where it has one.
    if (id != null && com.pokedaisy.app.companion.ui.theme.CustomLook.tabIcons) {
        val modern = modernView
        val plain = com.pokedaisy.app.companion.ui.theme.CustomLook.tabIconsPlain
        val glyph = if (modern) ModernGlyph.forTab(id) else null
        val pixel = if (!modern) TabIcons.forTab(id) else null
        if (glyph != null || pixel != null) {
            val tint = tabTextColor(selected, nav, rainbow)
            // ICONS + NAMES (PLAIN ICONS + NAMES: the icon in the word's colour): the icon a step smaller, its name beside
            // it (narrowed, never cut, on a full bar).
            val named = com.pokedaisy.app.companion.ui.theme.CustomLook.tabIconsNamed
            val compact = LocalTabBarCompact.current
            TabChipShell(selected, m, modifier.fillMaxHeight().alpha(if (enabled) 1f else 0.4f).semantics { contentDescription = label }, onClick, enabled, rainbow, nav) {
                // A GBA pixel an icon pixel in RETRO (crisp); MODERN's glyph a little larger than a capital, in its own colours
                // with no tile behind it, or PLAIN ICONS: the glyph / the pixel drawing in the label's one colour.
                val side = m.u * if (named) (if (compact) 12 else 16) else if (compact) 15 else 22
                val pixelSide = m.u * if (compact) 12 else if (named) 14 else TabIcons.SIZE
                // The open tab's icon in its chip's own text colour (white on the blue key): the colours turned over, so it
                // stands out of the coloured chip (the user's call, 2026-11-29).
                val icon = @Composable {
                    when {
                        glyph != null && (plain || selected) -> ModernIcon(glyph, tint, Modifier.size(side))
                        glyph != null -> ModernColorIcon(glyph, Modifier.size(side))
                        plain || selected -> PixelArt(pixel!!.bitmap, plainPalette(pixel.palette, tint), Modifier.size(pixelSide))
                        else -> PixelArt(pixel!!.bitmap, pixel.palette, Modifier.size(pixelSide))
                    }
                }
                if (!named) icon()
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    icon()
                    Spacer(Modifier.width(m.u * 3))
                    GbaText(
                        label, tint,
                        if (nav != null) NAV_SHADOW else if (modernButtons) Color.Transparent else if (rainbow != null) rainbow.shadow else key?.shadow ?: if (selected) OptionColors.valueShadow else OptionColors.labelShadow,
                        m, bold = gameBoldLabels(), modifier = Modifier.weight(1f, fill = false).narrowToFit(m, start = true),
                    )
                }
            }
            return@KeepCaps
        }
    }
    TabChipShell(selected, m, modifier.fillMaxHeight().alpha(if (enabled) 1f else 0.4f), onClick, enabled, rainbow, nav) {
        GbaText(
            label,
            tabTextColor(selected, nav, rainbow),
            if (nav != null) NAV_SHADOW else if (modernButtons) Color.Transparent else if (rainbow != null) rainbow.shadow else key?.shadow ?: if (selected) OptionColors.valueShadow else OptionColors.labelShadow,
            m,
            bold = gameBoldLabels(),
            // A long label (NUZLOCKE on a full bar) narrows its letters rather than being cut short.
            modifier = Modifier.narrowToFit(m),
        )
    }
}}

/**
 * TAB BAR > SHOW AS PLAIN ICONS: a [TabIcons] drawing in one colour, [tint]: its dark outline solid, each other colour
 * the tint a little see-through by how light it was (a light fill faint, a dark one strong), so the drawing keeps its
 * shapes. Cached per palette and tint.
 */
internal fun plainPalette(palette: Map<Char, androidx.compose.ui.graphics.Color>, tint: androidx.compose.ui.graphics.Color): Map<Char, androidx.compose.ui.graphics.Color> =
    plainPalettes.getOrPut(palette to tint) {
        palette.mapValues { (_, c) ->
            if (c.alpha == 0f) c
            else {
                val light = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
                tint.copy(alpha = if (light < 0.25f) 1f else (0.95f - light * 0.6f).coerceIn(0.3f, 0.9f))
            }
        }
    }

private val plainPalettes = HashMap<Pair<Map<Char, androidx.compose.ui.graphics.Color>, androidx.compose.ui.graphics.Color>, Map<Char, androidx.compose.ui.graphics.Color>>()

/** A tab's words (or plain icon): NAVIGATOR's white, MODERN's white on the open tab and its bar's grey on the others
 * (RAINBOW's in their own colour), else the style's. */
private fun tabTextColor(selected: Boolean, nav: Color?, rainbow: RainbowColors?): Color = when {
    nav != null -> NAV_TEXT
    modernButtons -> if (selected) Color.White
        else if (rainbow != null) (if (OptionColors.dark) lerp(rainbow.fill, Color.White, 0.55f) else ModernButtons.shade(rainbow.fill, 0.55f))
        else ModernButtons.tabText
    rainbow != null -> rainbow.text
    else -> OptionColors.tabKey(selected)?.text ?: if (selected) OptionColors.value else OptionColors.label
}

/** The SETTINGS and MORE tabs: a fixed-width chip (narrower than the weighted text tabs)
 * showing only a pixel-art [icon] (the gear, MORE's nine squares) rather than a word. Same
 * height as the text tabs (the tab row stretches it). */
@Composable
private fun IconTabChip(icon: List<String>, description: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, slot: Int = 0, side: Boolean = false) {
    val m = rememberTabMetrics()
    val nav = OptionColors.navKey(slot)
    val rainbow = if (nav != null) null else OptionColors.rainbow(slot)
    val key = if (rainbow == null && nav == null) OptionColors.tabKey(selected) else null
    // A side rail's: as wide as the rail (its height its share); the bar's: square, as wide as the bar is tall (the user's
    // call, 2026-11-29: HOME, MORE and the gear never stretched).
    val shape = if (side) modifier else modifier.fillMaxHeight().squareByHeight(if (modernTabs) MODERN_CHIP_WIDTH else SETTINGS_CHIP_WIDTH)
    TabChipShell(selected, m, shape.semantics { contentDescription = description }, onClick, rainbow = rainbow, nav = nav) {
        PixelIcon(
            icon,
            color = tabTextColor(selected, nav, rainbow),
            modifier = Modifier.size(if (modernTabs) (if (LocalTabBarCompact.current) 18.dp else 22.dp) else m.u * if (LocalTabBarCompact.current) 15 else 17),
        )
    }
}

@Composable
private fun TabChipShell(
    selected: Boolean,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    enabled: Boolean = true,
    /** RAINBOW's colour for this chip; null = the OPTION look. */
    rainbow: RainbowColors? = null,
    /** NAVIGATOR's key colour for this chip ([OptionColors.navKey]); null = not that look. */
    nav: Color? = null,
    content: @Composable () -> Unit,
) {
    val u = m.u
    val noRipple = remember { MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    val smooth = modernView
    // A style's keys: idle ones stand on an edge, the open one sits down on it (its label a pixel lower).
    val key = if (rainbow == null && nav == null) OptionColors.tabKey(selected) else null
    val sink = if (key == null || modernTabs) 0 else if (key.pressed) 1 else 0
    val edge = if (key == null || modernTabs) 0 else if (key.pressed) 1 else 2
    Box(
        modifier = modifier
            // The D-pad's focus (the companion's window): a ring flush inside the chip's 3u corner.
            .gbaFocusRing(focused, if (modernTabs) androidx.compose.foundation.shape.RoundedCornerShape(BUTTON_CORNER) else PixelRoundedShape(u * 3))
            .drawBehind {
                // Idle tabs take the list window's frame + grey; the selected
                // one the title window's white, like the OPTION screen's cursor row.
                val px = u.toPx()
                if (modernTabs) {
                    if (selected) modernButton(rainbow?.fill ?: ModernButtons.accent, chip = true)
                    else if (rainbow != null) modernButton(null, chip = true, wash = rainbow.fill)
                }
                else if (nav != null) drawNavKey(nav, selected, px, smooth)
                else if (key != null) drawKey(key, px, 3 * px)
                else if (rainbow != null) drawLayeredBox((if (selected) rainbow.selectedFrame else rainbow.frame).inPx(px), rainbow.fill, radius = 3 * px, twoTone = true)
                else drawLayeredBox(OptionColors.chipLayers.inPx(px), if (selected) OptionColors.tabSelectedFill else OptionColors.tabIdleFill, radius = 3 * px, twoTone = true)
            }
            .soundClickable(interactionSource = noRipple, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = if (LocalGameFont.current != null) u else u * 2)
            // TAB BAR > SIZE COMPACT: half the room above and below the label.
            .let { val pad = if (modernTabs) (if (LocalTabBarCompact.current) 1 else 3) else if (LocalTabBarCompact.current) 3 else 4; it.padding(top = u * (pad + sink), bottom = u * (pad + edge - sink)) },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Every tab but SETTINGS while the running ROM is one the companion can't
 * read ([SnapshotView.unsupported]); [detail] is the reader's reason. */
@Composable
private fun UnsupportedView(
    detail: String?, askForSupport: (() -> Unit)?, pickGame: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    val m = rememberGbaTextMetrics()
    val big = rememberGbaTextMetrics(1.6f)
    val small = rememberGbaTextMetrics(1f)
    Column(modifier) {
        OptionTitleWindow(tr("NOT SUPPORTED"), m, Modifier.fillMaxWidth())
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = m.u * 16, vertical = m.u * 8),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GbaText(tr("THIS ROM ISN'T SUPPORTED"), OptionColors.value, OptionColors.valueShadow, big)
                Spacer(Modifier.height(m.u * 8))
                GbaText(
                    tr("The game plays normally on the top screen, but the second screen can't read its party, map, items or battles."),
                    OptionColors.label, OptionColors.labelShadow, m, maxLines = 4,
                )
                Spacer(Modifier.height(m.u * 6))
                GbaText(
                    if (pickGame == null) tr("SETTINGS (the gear below) and the type chart (TYPES, under MORE) still work.")
                    else tr("You said it's none of the games PokeDaisy knows. If it's a version of one, pick it."),
                    OptionColors.label, OptionColors.labelShadow, if (pickGame == null) m else small, maxLines = 3,
                )
                Spacer(Modifier.height(m.u * 6))
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 6)) {
                    pickGame?.let { OptionButton(tk("PICK A GAME"), m, emphasis = true, onClick = it) }
                    askForSupport?.let { OptionButton(tk("ASK FOR SUPPORT"), m, emphasis = pickGame == null, onClick = it) }
                }
                if (askForSupport != null) {
                    Spacer(Modifier.height(m.u * 4))
                    GbaText(
                        tr("Opens a game request with the ROM's file name and SHA-1 - never the ROM itself."),
                        OptionColors.label.copy(alpha = 0.7f), OptionColors.labelShadow, small, maxLines = 2,
                    )
                }
                if (!detail.isNullOrBlank()) {
                    Spacer(Modifier.height(m.u * 6))
                    GbaText(detail, OptionColors.label.copy(alpha = 0.7f), OptionColors.labelShadow, small, maxLines = 3)
                }
            }
        }
    }
}

/** Every tab but SETTINGS while the running ROM is one its makers asked PokeDaisy not to read
 * ([SnapshotView.blocked], [com.pokedaisy.app.companion.data.BlockedGames]): their reason and its one button. */
@Composable
private fun BlockedView(
    blocked: com.pokedaisy.app.companion.data.BlockedGame, openUrl: ((String) -> Unit)?, modifier: Modifier = Modifier,
) {
    val m = rememberGbaTextMetrics()
    val big = rememberGbaTextMetrics(1.6f)
    val small = rememberGbaTextMetrics(1f)
    Column(modifier) {
        OptionTitleWindow(tr("NOT AVAILABLE"), m, Modifier.fillMaxWidth())
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = m.u * 16, vertical = m.u * 8),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GbaText(blocked.title, OptionColors.value, OptionColors.valueShadow, big)
                Spacer(Modifier.height(m.u * 8))
                GbaText(tr(blocked.reason), OptionColors.label, OptionColors.labelShadow, m, maxLines = 5)
                Spacer(Modifier.height(m.u * 6))
                GbaText(
                    tr("The game still plays on its own, without the companion."),
                    OptionColors.label.copy(alpha = 0.7f), OptionColors.labelShadow, small, maxLines = 2,
                )
                val action = blocked.action
                if (action != null && openUrl != null) {
                    Spacer(Modifier.height(m.u * 8))
                    OptionButton(tk(action.label), m, emphasis = true, onClick = { openUrl(action.url) })
                }
            }
        }
    }
}

/** The tabs a 3DS game always has: its party, its bag and Azahar's states (MAP comes with the cart's Town Map). */
private val N3DS_TABS = setOf("HOME", "PARTY", "ITEMS", "TYPES", "STATES")

/** A PC fan game's tabs (PcGameActivity): the party with its summaries, and the bag. */
private val PC_GAME_TABS = setOf("HOME", "PARTY", "ITEMS", "TYPES")
private val PBR_TABS = setOf("PARTY", "TYPES")

/** The tabs that need nothing read from the game: open while it loads, and in a ROM the companion can't read. */
private val WITHOUT_GAME_DATA = setOf("ACHIEVEMENTS", "TYPES")

/** A Mystery Dungeon game's tabs: its team, the floor, its jobs (Red's so far), the toolbox, states and achievements. */
private val PMD_TABS = setOf("PARTY", "DUNGEON", "JOBS", "ITEMS", "STATES", "ACHIEVEMENTS")

/** Pokemon Conquest's tabs: army, Ransei, links, goals (GUIDE's id), items, then states and achievements under MORE. */
private val CONQUEST_OWN_TABS = setOf("PARTY", "MAP", "LINKS", "GUIDE")
private val CONQUEST_TABS = CONQUEST_OWN_TABS + setOf("ITEMS", "STATES", "ACHIEVEMENTS")

/** Mystery Dungeon's (and Conquest's) tabs that aren't bar fillers (on the bar only when the player picks them in TAB BAR). */
private val PMD_UNDER_MORE = setOf("STATES", "ACHIEVEMENTS")

/** The data tabs until the first telemetry arrives: a rocking Poké Ball and
 * "LOADING...". [status] (the reader's own message) only shows up if it
 * drags on, so a normal boot stays quiet. */
@Composable
private fun LoadingView(status: String?, modifier: Modifier = Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    // The dots count up with the ball's rock (same 1.4s cycle).
    val steps by rememberSteps(1400 / 4)
    val dots = (steps % 4).toInt()
    var showStatus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(10_000); showStatus = true }
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        RockingPokeBall(Modifier.size(m.u * 36))
        Spacer(Modifier.height(m.u * 6))
        // Fixed-width dots so the word doesn't shift as they appear.
        Box {
            BackdropText(tr("LOADING") + "...", m, Modifier.alpha(0f))
            BackdropText(tr("LOADING") + ".".repeat(dots), m)
        }
        if (showStatus && !status.isNullOrBlank()) {
            Spacer(Modifier.height(m.u * 4))
            GbaText(tr(status), OptionColors.onBackdrop.copy(alpha = 0.8f), OptionColors.onBackdropShadow, small, maxLines = 3)
        }
    }
}

/**
 * PARTY / BAG / MAP / CARD before the player is in the game ([GameStart]): the game's own party slots, empty and dimmed,
 * under an OPTION window - a rocking Poké Ball, what's coming, and a PRESS START blinking like the title screen's.
 */
@Composable
private fun WaitingView(modifier: Modifier = Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    // PRESS START: shown 720 ms, hidden 480 ms.
    val blink by rememberLoopPhase(1200, 10)
    Box(modifier) {
        // The game's look, none of its data: its slots with no one in them.
        Box(Modifier.fillMaxSize().alpha(0.45f)) { PartyScreen(emptyList(), onMonClick = {}) }
        OptionListWindow(m, Modifier.align(Alignment.Center).padding(horizontal = m.u * 16)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = m.u * 4)) {
                RockingPokeBall(Modifier.size(m.u * 28))
                Spacer(Modifier.height(m.u * 6))
                GbaText(
                    tr(if (activeGame.isConquest) "Your army shows up here once you're in the game." else "Your party shows up here once you're in the game."),
                    OptionColors.label, OptionColors.labelShadow, small, maxLines = 3,
                )
                Spacer(Modifier.height(m.u * 6))
                GbaText(tr("PRESS START"), OptionColors.value, OptionColors.valueShadow, m, modifier = Modifier.alpha(if (blink < 0.6f) 1f else 0f))
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PixelRoundedShape(6.dp))
            .background(AppColors.windowFrame)
            .padding(2.dp)
            .clip(PixelRoundedShape(4.dp))
            .background(if (OptionColors.dark) Color(0xFF3A2A1E) else Color(0xFFFCEFD8))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(tr(message), color = if (OptionColors.dark) Color(0xFFF2B48E) else Color(0xFF9A4A28), fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

/** Laid out [side] wider on both sides and [top] taller upwards than its room and drawn there: spilling over a margin
 * round it (GEN 5's battle controls over the tab area's). */
private fun Modifier.bleed(side: androidx.compose.ui.unit.Dp, top: androidx.compose.ui.unit.Dp): Modifier =
    this.then(Modifier.layout { measurable, c ->
        val h = side.roundToPx()
        val t = top.roundToPx()
        val w = if (c.hasBoundedWidth) c.maxWidth + 2 * h else c.maxWidth
        val ht = if (c.hasBoundedHeight) c.maxHeight + t else c.maxHeight
        val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, ht))
        layout(c.maxWidth, c.maxHeight) { p.place(-h, -t) }
    })

/** NAVIGATOR's tab letters: white over the key's colour and its dark corner alike, a dark shadow under them. */
private val NAV_TEXT = Color(0xFFFFFFFF)
private val NAV_SHADOW = Color(0xFF1A1418)

/** NAVIGATOR's dark dock behind the tab bar (or rail): a charcoal band a little wider than the keys, its top edge lit. */
private fun Modifier.navDock(): Modifier = composed {
    if (!OptionColors.navTabs) return@composed this
    drawBehind {
        val px = gbaPixelPx()
        val pad = px * 3
        val r = Rect(-pad, -pad, size.width + pad, size.height + pad)
        drawRect(Color(0xFF4E4B48), r.topLeft, r.size)
        drawRect(Color(0xFF8E8984), r.topLeft, Size(r.width, px * 2))
        drawRect(Color(0xFFC4BEB6), r.topLeft, Size(r.width, px))
        drawRect(Color(0xFF2C2A28), Offset(r.left, r.bottom - px), Size(r.width, px))
    }
}

/**
 * NAVIGATOR's tab key: a dark outline, a rim (gold on the open tab, white on the others), the tab's own colour with a shine
 * over its top, and a dark lower corner cut on a slant. Pixel-stepped corners in RETRO, smooth in MODERN ([smooth]).
 */
private fun DrawScope.drawNavKey(color: Color, selected: Boolean, px: Float, smooth: Boolean) {
    fun box(inset: Float, radius: Float): Path = if (smooth) Path().apply {
        addRoundRect(RoundRect(Rect(inset, inset, size.width - inset, size.height - inset), CornerRadius(radius)))
    } else pixelRoundRectPath(Size(size.width - 2 * inset, size.height - 2 * inset), radius, px, Offset(inset, inset))
    val r = 3 * px
    drawPath(box(0f, r), NAV_SHADOW)
    drawPath(box(px, r - px), if (selected) Color(0xFFFFD23C) else Color(0xFFF4F2EC))
    val face = box(if (selected) 3 * px else 2 * px, (r - 2 * px).coerceAtLeast(px))
    clipPath(face) {
        drawRect(if (selected) color else lerp(color, Color.Black, 0.2f))
        drawRect(Color.White.copy(alpha = if (selected) 0.24f else 0.14f), size = Size(size.width, size.height * 0.42f))
        val w = size.width
        val h = size.height
        val slant = h * 0.9f
        drawPath(Path().apply {
            moveTo(w, h * 0.4f)
            lineTo(w, h)
            lineTo(w - slant - w * 0.12f, h)
            lineTo(w - w * 0.12f, h * 0.4f)
            close()
        }, Color(0xFF221E24).copy(alpha = 0.92f))
    }
}


/** As wide as it's tall: the height the row gives it (else [fallback] squared). */
private fun Modifier.squareByHeight(fallback: androidx.compose.ui.unit.Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val h = if (constraints.hasBoundedHeight) constraints.maxHeight else fallback.roundToPx()
        val side = h.coerceIn(constraints.minWidth, if (constraints.hasBoundedWidth) constraints.maxWidth else h)
        val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(side, h))
        layout(side, h) { p.place(0, 0) }
    },
)

/** Where BACK on a DEX entry opened from another screen goes: its [tab], and [restore] puts that screen back up. */
private class DexReturn(val tab: String, val restore: () -> Unit)

/** The battle controls can act here: a single battle, or a double battle where the game's target screen can be picked
 * from the companion ([BattleInput.doubles]) and the four out are its own ([SnapshotView.unmappedDouble]). */
private fun SnapshotView.controlsFit(battleInput: com.pokedaisy.app.companion.BattleInput?): Boolean =
    !isDoubleBattle || battleInput?.doubles == true && !unmappedDouble

/** [SnapshotView.battlePlayer]'s place of the Pokémon the game's menu is for: its battler id ([SnapshotView.battleActiveBattler])
 * among [SnapshotView.battlePlayerIds] (the left one gone, the right one is the list's first), else the right one for the right
 * battler, the left one otherwise. */
internal fun askingIndex(snapshot: SnapshotView, battler: Int = snapshot.battleActiveBattler): Int =
    snapshot.battlePlayerIds.indexOf(battler).takeIf { it >= 0 }
        ?: if (battler == BATTLE_POS_PLAYER_RIGHT && snapshot.battlePlayer.size > 1) 1 else 0
