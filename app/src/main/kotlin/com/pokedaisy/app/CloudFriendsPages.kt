package com.pokedaisy.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pokedaisy.app.cloud.Cloud
import com.pokedaisy.app.cloud.CloudException
import com.pokedaisy.app.cloud.CloudFriend
import com.pokedaisy.app.cloud.CloudHead
import com.pokedaisy.app.cloud.CloudTrade
import com.pokedaisy.app.cloud.CloudTrades
import com.pokedaisy.app.cloud.FriendInfo
import com.pokedaisy.app.cloud.SharedGame
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.SaveMon
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.GroupedRows
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionTextField
import com.pokedaisy.app.companion.ui.SettingRow
import com.pokedaisy.app.companion.ui.groupTitle
import java.io.File

/**
 * CLOUD SYNC > FRIENDS in the app (the website's /cloud/#friends, the same calls): your friend code and the name friends
 * see, adding a friend by code, each friend's shown games, and trades between your FireRed / LeafGreen / Ruby / Sapphire /
 * Emerald saves and theirs, PC to PC ([CloudTrades]; each step syncs the game on this device before and after, Cloud.trade).
 * Showing a game to friends stays on the website (its page reads the save to write what friends see). DS games trade only on a
 * device with their cart (their rules come from it).
 */
class CloudFriendsPages(
    private val activity: androidx.activity.ComponentActivity,
    private val library: () -> List<File>,
) {
    enum class Page { FRIENDS, FRIEND, PICK_GAME, PICK_MON }

    var page by mutableStateOf(Page.FRIENDS)
    private var info by mutableStateOf<FriendInfo?>(null)
    private var friends by mutableStateOf<List<CloudFriend>?>(null)
    private var trades by mutableStateOf<List<CloudTrade>>(emptyList())
    private var friend by mutableStateOf<CloudFriend?>(null)
    private var shown by mutableStateOf<List<SharedGame>?>(null)
    private var heads by mutableStateOf<List<CloudHead>>(emptyList())
    /** The games that may trade from this device ([canTrade]), worked out with [heads]. */
    private var tradeKeys by mutableStateOf<Set<String>>(emptySet())
    private var code by mutableStateOf("")
    private var name by mutableStateOf("")
    private var note by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)
    private var confirm by mutableStateOf<Confirm?>(null)
    private var me by mutableStateOf("")

    /** What a game / Pokémon pick is for: an offer to a friend, or the answer to an offer. */
    private sealed class Flow {
        class Offer(val to: CloudFriend) : Flow()
        class Answer(val t: CloudTrade) : Flow()
    }
    private var flow by mutableStateOf<Flow?>(null)
    private var opened by mutableStateOf<CloudTrades.Opened?>(null)

    private sealed class Confirm {
        class Send(val head: CloudHead, val at: BoxSlot, val mon: SaveMon, val name: String) : Confirm()
        class Remove(val f: CloudFriend, val report: Boolean) : Confirm()
        class Decline(val t: CloudTrade) : Confirm()
    }

    fun title(): String = when (page) {
        Page.FRIENDS -> tk("FRIENDS")
        Page.FRIEND -> friend?.name ?: tk("FRIENDS")
        Page.PICK_GAME -> tk("PICK A GAME")
        Page.PICK_MON -> opened?.head?.title ?: tk("PICK A GAME")
    }

    /** BACK within FRIENDS; false = leave it. */
    fun back(): Boolean {
        note = null
        when {
            confirm != null -> confirm = null
            page == Page.PICK_MON -> { page = Page.PICK_GAME; opened = null }
            page == Page.PICK_GAME -> page = if (flow is Flow.Offer) Page.FRIEND else Page.FRIENDS
            page == Page.FRIEND -> page = Page.FRIENDS
            else -> return false
        }
        return true
    }

    fun open() { page = Page.FRIENDS; note = null; load() }

    private fun load() {
        Cloud.query({ it.api.friendInfo() }) { i, why -> info = i ?: info; if (i != null) name = i.name; why?.let { note = CloudSettingsPages.reasonText(it) } }
        Cloud.query({ it.api.friends() }) { f, _ -> friends = f ?: friends ?: emptyList() }
        Cloud.query({ it.api.trades() }) { t, _ -> trades = t ?: trades }
        val roms = library()
        Cloud.query({ e -> e.api.heads().let { h -> val cart = Cloud.cartFinder(activity, roms); h to h.filter { canTrade(it, cart) }.map { it.gameKey }.toSet() } }) { r, _ ->
            if (r != null) { heads = r.first; tradeKeys = r.second }
        }
        Cloud.query({ it.api.accountUid }) { u, _ -> if (u != null) me = u }
    }

    /** A refusal in words: a trade the games refuse, or what the server said. */
    private fun said(why: CloudException.Reason?, words: String?): String? = when {
        words == "no such code" -> tr("No one has that code")
        words == "already friends" -> tr("You're friends already")
        words == "yourself" -> tr("That's your own code")
        words?.startsWith("moved") == true -> tr("That trade moved on meanwhile. Look again.")
        words == "not friends" -> tr("You're not friends any more")
        words != null && why == null -> words
        why == CloudException.Reason.LIMIT -> tr("Too many tries or too many friends. Wait a few minutes.")
        why != null -> CloudSettingsPages.reasonText(why)
        else -> null
    }

    /** Runs a trade step through Cloud.trade (the game synced before and after), then reloads. */
    private fun step(keys: Set<String>, done: String, block: (CloudTrades) -> Unit) {
        busy = true
        Cloud.trade(activity, library(), keys, { t -> block(t) }) { r, why, words ->
            busy = false
            note = if (r != null) done else said(why, words)
            load()
        }
    }

    /**
     * Retail GBA and DS games trade here (a DS game only on a device that has its cart: Cloud.cartFinder), and a ROM hack
     * the save editor reads, from a device that has it (its rules come from its cart). Blocking: on the worker.
     */
    private fun canTrade(h: CloudHead, cart: (String) -> java.io.File?): Boolean = when {
        h.platform != "gba" && h.platform != "nds" -> false
        GameTitles.isRetail(h.gameKey) -> true
        h.platform == "gba" -> cart(h.gameKey)?.let { runCatching { SaveFileEdits.formatFor(it) }.getOrNull() } != null
        else -> false
    }
    private val tradeGames get() = heads.filter { it.gameKey in tradeKeys }

    @Composable
    fun Content(m: GbaTextMetrics, small: GbaTextMetrics) {
        LaunchedEffect(Unit) { load() }
        note?.let { GbaText(it.uppercase(), OptionColors.value, OptionColors.valueShadow, small, Modifier.padding(bottom = m.u * 4), maxLines = 3) }
        when (page) {
            Page.FRIENDS -> FriendsPage(m, small)
            Page.FRIEND -> FriendPage(m, small)
            Page.PICK_GAME -> PickGamePage(m)
            Page.PICK_MON -> PickMonPage(m)
        }
    }

    @Composable
    private fun FriendsPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        OptionListWindow(m, Modifier.fillMaxWidth().padding(bottom = m.u * 4)) {
            Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
                GbaText(tr("Friends you add with a code see the games you show them on the website, and trade with you, PC to PC."),
                    OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                GbaText(tr("YOUR FRIEND CODE: {0}", info?.code ?: "…"), OptionColors.label, OptionColors.labelShadow, m)
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                    OptionTextField(name, { name = it.take(20) }, m, Modifier.weight(1f), placeholder = tk("FRIENDS SEE YOU AS"))
                    OptionButton(tk("SAVE"), m, enabled = !busy && name.isNotBlank(), onClick = {
                        Cloud.query({ it.api.setFriendName(name) }) { n, why -> note = n?.let { v -> tr("Friends see you as {0}", v) } ?: said(why, null) }
                    })
                    OptionButton(tk("NEW CODE"), m, enabled = !busy, onClick = {
                        Cloud.query({ it.api.newFriendCode() }) { c, why -> if (c != null) info = info?.copy(code = c) else note = said(why, null) }
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                    OptionTextField(code, { code = it.uppercase().take(11) }, m, Modifier.weight(1f), placeholder = "XXXXX-XXXXX", code = true)
                    OptionButton(tk("ADD"), m, emphasis = true, enabled = !busy && code.length >= 10, onClick = {
                        busy = true
                        Cloud.ask({ it.api.addFriend(code) }) { f, why, words ->
                            busy = false
                            if (f != null) { code = ""; note = tr("{0} is your friend now", f.name); load() }
                            else note = said(why, words)
                        }
                    })
                }
            }
        }
        val rows = buildList {
            val open = trades.filter { it.state !in listOf("closed", "done") }
            if (open.isNotEmpty()) {
                add(groupTitle(tk("TRADES")))
                open.forEach { t -> add(tradeRow(t)) }
            }
            add(groupTitle(tk("FRIENDS")))
            val list = friends
            if (list != null && list.isEmpty()) add(SettingRow(tr("No friends yet. Swap codes with someone you know."), null) {})
            list?.forEach { f ->
                add(SettingRow(f.name.ifBlank { "Trainer" }, null, opensPage = true) {
                    friend = f; shown = null; page = Page.FRIEND
                    Cloud.query({ it.api.sharedGames(f.uid) }) { g, _ -> shown = g ?: emptyList() }
                })
            }
        }
        OptionListWindow(m, Modifier.fillMaxWidth()) { GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() }) }
        Confirms(m)
    }

    private fun stateText(t: CloudTrade): String {
        val mine = t.from == me
        return when (t.state) {
            "escrow" -> tr("Not sent yet: finish it")
            "offered" -> if (mine) tr("Waiting for an answer") else tr("Offered to you")
            "declined" -> tr("Not taken: take it back")
            "returning" -> tr("Coming back: finish it")
            "accepting" -> if (mine) tr("Being traded") else tr("Being traded: finish it")
            "accepted" -> if (mine) tr("Traded: take yours in") else tr("Traded: waiting on them")
            else -> t.state
        }
    }

    private fun tradeRow(t: CloudTrade): SettingRow {
        val mine = t.from == me
        val mon = t.offer.mon
        val label = (if (mine) tr("TO {0}", t.toName) else tr("FROM {0}", t.fromName)) + ": " + (mon?.shown?.uppercase() ?: "?")
        val back = t.answer?.mon?.let { " ⇄ " + it.shown.uppercase() } ?: ""
        return SettingRow(label + back, null, subtitle = stateText(t) + (t.offer.game?.title?.let { " · $it" } ?: "")) {
            val offerKey = t.offer.game?.key
            when {
                !mine && t.state == "offered" -> { flow = Flow.Answer(t); page = Page.PICK_GAME }
                !mine && t.state == "accepting" -> step(setOfNotNull(t.answer?.game?.key), tr("Done")) { c ->
                    c.settleAnswer(t, t.answer?.game?.key?.let { k -> c.open(c.head(k)) })
                }
                mine && t.state in listOf("escrow", "declined", "returning", "offered") && offerKey != null ->
                    step(setOf(offerKey), tr("It's back in your PC")) { c -> c.takeBack(t, c.open(c.head(offerKey))) }
                mine && t.state == "accepted" && offerKey != null ->
                    step(setOf(offerKey), tr("{0} is in your PC. Your devices get the save the next time they sync.", t.answer?.mon?.shown ?: "")) { c ->
                        c.takeIn(t, c.open(c.head(offerKey)))
                    }
            }
        }
    }

    @Composable
    private fun FriendPage(m: GbaTextMetrics, small: GbaTextMetrics) {
        val f = friend ?: return
        val rows = buildList {
            add(groupTitle(tk("GAMES")))
            val g = shown
            if (g != null && g.isEmpty()) add(SettingRow(tr("They haven't shown any games yet"), null) {})
            g?.forEach { s ->
                val facts = listOfNotNull(s.trainer, s.badges?.let { tr("{0} badges", it) }, s.playMinutes?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" })
                add(SettingRow(s.title, null, subtitle = (facts + s.party.joinToString(", ") { it.shown.uppercase() }).joinToString(" · ")) {})
            }
            add(groupTitle(tk("TRADES")))
            add(SettingRow(tk("OFFER A TRADE"), null, opensPage = true) { flow = Flow.Offer(f); page = Page.PICK_GAME })
            add(SettingRow(tk("REMOVE"), null) { confirm = Confirm.Remove(f, report = false) })
            add(SettingRow(tk("REPORT"), null) { confirm = Confirm.Remove(f, report = true) })
        }
        OptionListWindow(m, Modifier.fillMaxWidth()) { GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() }) }
        Confirms(m)
    }

    @Composable
    private fun PickGamePage(m: GbaTextMetrics) {
        val games = tradeGames
        val decline = (flow as? Flow.Answer)?.let { a -> listOf(SettingRow(tk("NO THANKS"), null, subtitle = tr("It goes back to {0}.", a.t.fromName)) { confirm = Confirm.Decline(a.t) }) }.orEmpty()
        val rows = decline + if (games.isEmpty()) listOf(SettingRow(tr("No game of yours can trade from this device"), null) {})
        else games.map { h ->
            SettingRow(h.title, null, opensPage = true, subtitle = tr("From {0}", h.deviceName)) {
                busy = true
                Cloud.ask({ CloudTrades(it.api, Cloud.cartFinder(activity, library())).open(h) }) { o, why, words ->
                    busy = false
                    if (o == null) { note = said(why, words); return@ask }
                    val f = flow
                    val blocked = if (f is Flow.Answer) CloudTrades.incomingBlocker(f.t, o) else null
                    if (blocked != null) { note = blocked; return@ask }
                    opened = o; page = Page.PICK_MON
                }
            }
        }
        OptionListWindow(m, Modifier.fillMaxWidth()) { GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() }) }
        Confirms(m)
    }

    @Composable
    private fun PickMonPage(m: GbaTextMetrics) {
        val o = opened ?: return
        val f = flow ?: return
        val rows = o.pc.map { (at, mon) ->
            val why = when (f) {
                // An offer: what this game would refuse to send anywhere; the friend's game is checked when they answer.
                is Flow.Offer -> o.save.outgoingBlocker(mon, o.save.facts)
                is Flow.Answer -> CloudTrades.outgoingBlocker(f.t, o, mon)
            }
            val name = o.save.nameOf(mon).uppercase()
            SettingRow("$name${if (mon.isEgg) "" else "  LV ${CloudTrades.levelOf(mon)}"}", null,
                subtitle = listOfNotNull(tr("BOX {0}", at.box + 1), why).joinToString(" · ")) {
                if (why == null) confirm = Confirm.Send(o.head, at, mon, name)
            }
        }
        OptionListWindow(m, Modifier.fillMaxWidth()) { GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() }) }
        Confirms(m)
    }

    @Composable
    private fun Confirms(m: GbaTextMetrics) {
        when (val c = confirm) {
            is Confirm.Send -> {
                val f = flow
                val monName = c.name
                val (title, text) = when (f) {
                    is Flow.Offer -> tr("OFFER {0}?", monName) to tr("It leaves {0}'s PC now and waits for {1}. Until they answer, you can take it back.", c.head.title, f.to.name)
                    is Flow.Answer -> tr("TRADE {0}?", monName) to tr("{0} comes to {1}'s PC for it. Your devices get the save the next time they sync.", f.t.offer.mon?.shown?.uppercase() ?: "", c.head.title)
                    null -> "" to ""
                }
                OptionConfirm(title, text, tk("TRADE"), m, onConfirm = {
                    confirm = null
                    val key = c.head.gameKey
                    when (f) {
                        is Flow.Offer -> step(setOf(key), tr("Offered to {0}", f.to.name)) { t ->
                            val o = t.open(t.head(key))
                            if (o.pc.firstOrNull { it.first == c.at }?.second?.personality != c.mon.personality) throw com.pokedaisy.app.companion.data.save.TradeRefused(tr("The PC changed: pick again"))
                            t.sendOffer(f.to.uid, o, c.at)
                        }
                        is Flow.Answer -> step(setOf(key), tr("Traded. Your devices get the save the next time they sync.")) { t ->
                            val o = t.open(t.head(key))
                            if (o.pc.firstOrNull { it.first == c.at }?.second?.personality != c.mon.personality) throw com.pokedaisy.app.companion.data.save.TradeRefused(tr("The PC changed: pick again"))
                            t.accept(f.t, o, c.at)
                        }
                        null -> {}
                    }
                    flow = null; opened = null; page = Page.FRIENDS
                }, onDismiss = { confirm = null })
            }
            is Confirm.Remove -> OptionConfirm(
                if (c.report) tr("REPORT {0}?", c.f.name.uppercase()) else tr("REMOVE {0}?", c.f.name.uppercase()),
                if (c.report) tr("PokeDaisy looks into it, and they're removed from your friends now.")
                else tr("You stop seeing each other's games. Offers between you go back to their senders."),
                if (c.report) tk("REPORT") else tk("REMOVE"), m,
                onConfirm = {
                    confirm = null
                    Cloud.query({ if (c.report) it.api.reportFriend(c.f.uid) else it.api.removeFriend(c.f.uid) }) { _, why ->
                        note = said(why, null); page = Page.FRIENDS; load()
                    }
                }, onDismiss = { confirm = null })
            is Confirm.Decline -> OptionConfirm(tk("NO THANKS"), tr("It goes back to {0}.", c.t.fromName), tk("NO THANKS"), m,
                onConfirm = { confirm = null; flow = null; page = Page.FRIENDS; Cloud.ask({ CloudTrades(it.api).decline(c.t) }) { _, why, words -> note = said(why, words); load() } },
                onDismiss = { confirm = null })
            null -> {}
        }
    }
}
