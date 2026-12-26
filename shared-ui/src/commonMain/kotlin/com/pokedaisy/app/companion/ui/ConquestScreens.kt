package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.Conquest
import com.pokedaisy.app.companion.data.ConquestArt
import com.pokedaisy.app.companion.data.ConquestBattle
import com.pokedaisy.app.companion.data.ConquestCheck
import com.pokedaisy.app.companion.data.ConquestCondition
import com.pokedaisy.app.companion.data.ConquestMon
import com.pokedaisy.app.companion.data.ConquestSpecies
import com.pokedaisy.app.companion.data.ConquestState
import com.pokedaisy.app.companion.data.ConquestTables
import com.pokedaisy.app.companion.data.ConquestUnit
import com.pokedaisy.app.companion.data.ConquestWarrior
import com.pokedaisy.app.companion.data.TYPE_NONE
import com.pokedaisy.app.companion.data.activeTypeNames
import com.pokedaisy.app.companion.data.conquestChances
import com.pokedaisy.app.companion.data.conquestDamage
import com.pokedaisy.app.companion.data.conquestEvolutionChecks
import com.pokedaisy.app.companion.data.conquestGoal
import com.pokedaisy.app.companion.data.conquestPartners
import com.pokedaisy.app.companion.data.conquestRankChecks
import com.pokedaisy.app.companion.data.conquestRecruits
import com.pokedaisy.app.companion.data.conquestWildNow
import com.pokedaisy.app.companion.i18n.tr

/*
 * Pokemon Conquest's tabs, in the game's look (ConquestLook.kt): ARMY (its Warriors, each with a page of their own), MAP
 * (Ransei's kingdoms and what's in them this month), LINKS (who links best with whom), GOALS (the story, what can rise or
 * evolve, the gallery) and BATTLE. What's on them is what players of this game ask for most: the perfect links, why a
 * Pokemon isn't evolving, what a Warlord still needs, where everyone is.
 */

/** Where the player is in the game's tabs; kept while they're on another. */
@Stable
class ConquestUiState {
    /** The Warrior whose page is open (a story index). */
    var warrior by mutableStateOf<Int?>(null)
    var mon by mutableStateOf(-1)
    var sort by mutableStateOf(0)
    var kingdom by mutableStateOf<Int?>(null)
    var linkMode by mutableStateOf(0)
    var linkSpecies by mutableStateOf<Int?>(null)
    var linkWarrior by mutableStateOf<Int?>(null)
    var unit by mutableStateOf<Int?>(null)
}

private val c get() = ConquestColors.now

/** A row of keys when the player can pick, else nothing: the page's way to say what it shows. */
@Composable
private fun CqKeys(labels: List<String>, picked: Int, m: GbaTextMetrics, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(m.u * 3)) { labels.forEachIndexed { i, l -> CqKey(l, m, on = i == picked) { onPick(i) } } }
}

@Composable
private fun cqMonth(s: ConquestState): String = tr(
    "{0}, Year {1}",
    listOf(tr("January"), tr("February"), tr("March"), tr("April"), tr("May"), tr("June"), tr("July"), tr("August"), tr("September"), tr("October"), tr("November"), tr("December"))[s.month % 12],
    s.year,
)

/** The bar over every tab: the army's plate, the date and the gold, as the game's own top line. */
@Composable
private fun CqTopLine(s: ConquestState, t: ConquestTables, title: String? = null, foe: Boolean = false) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) { CqPlate(title ?: tr("{0}'s army", cqLeaderName(s, t)), m, foe = foe) }
        CqSlip(cqMonth(s), small)
        Spacer(Modifier.width(m.u * 2))
        CqSlip("${s.myArmy?.gold ?: 0}", small, coin = true)
    }
}

internal fun cqLeaderName(s: ConquestState, t: ConquestTables): String = s.leader?.let { cqName(it, s, t) } ?: s.playerName

/** [w]'s name; the player's own is the one they typed. */
internal fun cqName(w: ConquestWarrior, s: ConquestState, t: ConquestTables): String =
    if (w.index == 0 && s.playerName.isNotEmpty()) s.playerName else t.warriors.getOrNull(w.id)?.name.orEmpty()

private fun types(sp: ConquestSpecies) = listOf(sp.type1, sp.type2).filter { it != TYPE_NONE }

/** Nothing to show yet: the title, a menu, or the story just starting. */
@Composable
internal fun ConquestWaiting() {
    val m = rememberGbaTextMetrics()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CqCard { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
            CqText(tr("No story yet"), m, c.key)
            CqText(tr("Your army shows here once a story is loaded."), rememberGbaTextMetrics(1f), maxLines = 3)
        } }
    }
}

// ---- ARMY ----

@Composable
fun ConquestArmyScreen(s: ConquestState, t: ConquestTables, ui: ConquestUiState, modifier: Modifier = Modifier) {
    ui.warrior?.let { i -> s.warrior(i) }?.let { w ->
        CompanionBackHandler { ui.warrior = null }
        ConquestWarriorPage(w, s, t, ui, modifier)
        return
    }
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val mine = s.mine
    val rows = remember(s, ui.sort) {
        when (ui.sort) {
            1 -> mine.sortedByDescending { it.lead?.strength ?: 0 }
            2 -> mine.filter { !it.acted }.sortedWith(compareBy<ConquestWarrior> { it.kingdom }.thenByDescending { it.lead?.strength ?: 0 })
            else -> mine.sortedWith(compareBy<ConquestWarrior> { it.kingdom != s.leader?.kingdom }.thenBy { it.kingdom }.thenBy { it.role }.thenByDescending { it.lead?.strength ?: 0 })
        }
    }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        CqTopLine(s, t)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CqKeys(listOf(tr("KINGDOM"), tr("STRENGTH"), tr("CAN ACT")), ui.sort, small, Modifier.weight(1f)) { ui.sort = it }
            CqSlip(tr("{0} Warriors", mine.size), small)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val cols = (maxWidth / (u * 150)).toInt().coerceIn(1, 3)
            LazyVerticalGrid(
                GridCells.Fixed(cols), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = u * 4),
                horizontalArrangement = Arrangement.spacedBy(u * 4), verticalArrangement = Arrangement.spacedBy(u * 4),
            ) {
                items(rows, key = { it.index }) { w -> CqWarriorCard(w, s, t) { ui.warrior = w.index; ui.mon = -1 } }
            }
        }
    }
}

/**
 * A Warrior as the game lists one: the face, the Pokemon they fight with, its energy, types and strength; under them the
 * link as it is and as far as it can go, which the game keeps a menu away. Greyed once they've acted this month.
 */
@Composable
internal fun CqWarriorCard(w: ConquestWarrior, s: ConquestState, t: ConquestTables, onClick: () -> Unit) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val lead = w.lead
    val sp = lead?.let { t.species.getOrNull(it.species) }
    CqCard(Modifier.fillMaxWidth().cqTap(onClick), pad = PaddingValues(start = u * 3, end = u * 5, top = u * 3, bottom = u * 5)) {
        BoxWithConstraints {
            val wide = maxWidth >= u * 172
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                CqFace(t.warriors[w.id].sprite, u, small = !wide, dim = w.acted)
                if (lead != null) CqMon(lead.species, u, dim = w.acted)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                        CqText(cqName(w, s, t), small, if (w.acted) c.muted else c.text, Modifier.weight(1f), fit = true)
                        if (lead != null) CqNumber(lead.strength, small)
                    }
                    if (lead != null && sp != null) {
                        val max = t.maxLink(w.id, lead.species)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                            CqText(sp.name, small, if (w.acted) c.muted else c.mine, Modifier.weight(1f), fit = true)
                            CqTypes(types(sp), u * 7)
                            CqEnergy(lead.energy, u * 9)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                            CqBar(lead.link, 100, LINK, Modifier.weight(1f).height(u * 5), back = LINK_BACK, mark = max)
                            CqText("${lead.link}/$max%", small, if (max >= 100) c.good else c.muted)
                        }
                    }
                }
            }
        }
    }
}

private val LINK = Color(0xFFE8A018)
private val LINK_BACK = Color(0xFF403428)

/** A Warrior's page: who they are and what they need to rise on the left, their Pokemon on the right, the picked one opened. */
@Composable
private fun ConquestWarriorPage(w: ConquestWarrior, s: ConquestState, t: ConquestTables, ui: ConquestUiState, modifier: Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val b = t.warriors[w.id]
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { CqPlate(cqName(w, s, t), m, foe = w.army >= 0 && w.army != s.army, note = t.kingdoms[w.kingdom].name) }
            CqKey(tr("Back"), small) { ui.warrior = null }
        }
        val who: @Composable (Modifier) -> Unit = { mod -> CqScroll(mod, u * 4) {
            CqCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(u * 3)) {
                BoxWithConstraints { val narrow = maxWidth < u * 132; Row(horizontalArrangement = Arrangement.spacedBy(u * 5)) {
                    CqFace(b.sprite, u, small = narrow, dim = w.acted)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                        CqLine(tr("Power"), "${b.power}", small)
                        CqLine(tr("Wisdom"), "${b.wisdom}", small)
                        CqLine(tr("Charisma"), "${b.charisma}", small)
                    }
                } }
                CqTypeLine(tr("Good with"), b.specialties, small)
                CqTypeLine(tr("Bad with"), b.weaknesses, small)
                CqLine(tr("Links"), "${w.mons.size}/${b.capacity}", small, if (w.mons.size >= b.capacity) c.key else c.text)
                CqLine(tr("Holds"), w.item.takeIf { it >= 0 }?.let { t.items[it].name } ?: tr("Nothing"), small)
                CqRule(small)
                CqText(tr("Warrior Skill"), small, c.muted)
                CqText(t.skills.getOrNull(b.skill)?.name.orEmpty(), small, c.mine)
                ConquestArt.skillDescription(b.skill).takeIf { it.isNotEmpty() }?.let { CqText(it, small, maxLines = 6) }
            } }
            val rank = conquestRankChecks(w, s, t)
            if (rank.isNotEmpty()) CqSection(tr("Rank up"), Modifier.fillMaxWidth()) {
                CqText(tr("Link with {0}", b.rankUpSpecies.joinToString(" / ") { t.species[it].name }), small, maxLines = 2)
                rank.forEach { CqCheckLine(it, s, t, small) }
            }
            CqSection(tr("Perfect links"), Modifier.fillMaxWidth()) { CqPerfectLinks(w, s, t, small) }
        } }
        val mons: @Composable (Modifier) -> Unit = { mod -> CqScroll(mod, u * 4) {
            val picked = w.mons.getOrNull(ui.mon) ?: w.lead
            w.mons.forEachIndexed { i, mon ->
                CqMonRow(mon, w, t, picked = mon === picked) { ui.mon = i }
                if (mon === picked) CqMonDetail(mon, w, s, t)
            }
        } }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight * 0.95f) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(u * 5)) {
                who(Modifier.weight(0.82f).fillMaxHeight()); mons(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 5)) {
                mons(Modifier.weight(1f).fillMaxWidth()); who(Modifier.weight(0.9f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CqTypeLine(label: String, types: List<Int>, m: GbaTextMetrics) {
    if (types.isEmpty()) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 3)) {
        CqText(label, m, c.muted, Modifier.weight(1f))
        types.forEach { t -> activeTypeNames[t]?.let { TypeBadge(it) } }
    }
}

/** The species a Warrior links with fully, as icons: lit where they have it, with the ones out this month marked. */
@Composable
private fun CqPerfectLinks(w: ConquestWarrior, s: ConquestState, t: ConquestTables, m: GbaTextMetrics) {
    val u = m.u
    val perfect = remember(w.id) { t.perfectSpecies(w.id) }
    if (perfect.isEmpty()) { CqText(tr("None reach 100%."), m, c.muted); return }
    BoxWithConstraints {
        val cols = (maxWidth / (u * 66)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(u * 2)) {
            perfect.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 2)) {
                    row.forEach { sp ->
                        val has = w.mons.any { it.species == sp }
                        val near = !has && conquestWildNow(sp, s).any { (k, _) -> s.kingdoms[k].army == s.army }
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            CqMon(sp, u, size = 24)
                            Column {
                                CqText(t.species[sp].name, m)
                                if (has || near) CqText(if (has) tr("Linked") else tr("Out now"), m, if (has) c.good else c.key)
                            }
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CqMonRow(mon: ConquestMon, w: ConquestWarrior, t: ConquestTables, picked: Boolean, onClick: () -> Unit) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val sp = t.species[mon.species]
    val max = t.maxLink(w.id, mon.species)
    CqCard(Modifier.fillMaxWidth().cqTap(onClick), picked = picked, pad = PaddingValues(start = u * 3, end = u * 5, top = u * 2, bottom = u * 4)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
            CqMon(mon.species, u)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqText(sp.name, small)
                    CqTypes(types(sp), u * 7)
                    Spacer(Modifier.weight(1f))
                    CqEnergy(mon.energy, u * 9)
                    CqNumber(mon.strength, small)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqText(tr("Link"), small, c.muted)
                    CqBar(mon.link, 100, LINK, Modifier.weight(1f).height(u * 5), back = LINK_BACK, mark = max)
                    CqText("${mon.link}/$max%", small, if (max >= 100) c.good else c.text)
                }
            }
        }
    }
}

/** The picked Pokemon opened: its four numbers, its move with the tiles it reaches, its ability, what it evolves into and what's missing. */
@Composable
private fun CqMonDetail(mon: ConquestMon, w: ConquestWarrior, s: ConquestState, t: ConquestTables) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val sp = t.species[mon.species]
    val move = t.moves.getOrNull(sp.move)
    CqCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(u * 3)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 6)) {
            Column(Modifier.weight(1f)) { CqLine(tr("HP"), "${mon.hp}", small); CqLine(tr("Attack"), "${mon.attack}", small) }
            Column(Modifier.weight(1f)) { CqLine(tr("Defense"), "${mon.defense}", small); CqLine(tr("Speed"), "${mon.speed}", small) }
        }
        CqRule(small)
        if (move != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 6)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                    CqText(move.name, small, c.mine); activeTypeNames[move.type]?.let { TypeBadge(it) }
                }
                CqText(tr("Power {0}  Hits {1}%", move.power, move.accuracy), small)
                ConquestArt.moveDescription(move.id).takeIf { it.isNotEmpty() }?.let { CqText(it, small, c.muted, maxLines = 8) }
            }
            CqRange(move.range, u * 7)
        }
        t.abilities.getOrNull(mon.ability)?.let { a ->
            CqRule(small)
            CqLine(tr("Ability"), a, small, c.mine)
            ConquestArt.abilityDescription(mon.ability).takeIf { it.isNotEmpty() }?.let { CqText(it, small, c.muted, maxLines = 8) }
        }
        sp.evolutions.forEach { e ->
            CqRule(small)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                CqMon(e.into, u, size = 24)
                Column(Modifier.weight(1f)) {
                    CqText(tr("Evolves into {0}", t.species[e.into].name), small)
                    conquestEvolutionChecks(e.needs, mon, w, t).forEach { CqCheckLine(it, s, t, small) }
                }
            }
        }
    } }
}

/** A move's reach on a small grid: the attacker in blue facing up, the tiles it hits in red. */
@Composable
private fun CqRange(mask: Int, cell: Dp) {
    val p = c
    Canvas(Modifier.size(cell * 5, cell * 6)) {
        val px = size.width / 5
        val u = gbaPixelPx()
        Conquest.RANGE_GRID.forEachIndexed { i, bit ->
            val at = Offset(i % 5 * px, i / 5 * px)
            drawRect(p.cardEdge, at, Size(px, px))
            drawRect(if (bit == 0) p.mine else if (mask shr bit and 1 != 0) p.foe else p.cardLow, at + Offset(u / 2, u / 2), Size(px - u, px - u))
        }
    }
}

/** One condition with a tick, a cross or (the game won't say until then) a dot, and how far along it is. */
@Composable
private fun CqCheckLine(check: ConquestCheck, s: ConquestState, t: ConquestTables, m: GbaTextMetrics) {
    val color = when (check.met) { true -> c.good; false -> c.key; null -> c.muted }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 3)) {
        Box(Modifier.size(m.u * 8), contentAlignment = Alignment.Center) {
            when (check.met) {
                true -> PixelIcon(PixelIcons.check, color, Modifier.fillMaxSize())
                false -> PixelIcon(PixelIcons.close, color, Modifier.fillMaxSize())
                null -> Canvas(Modifier.size(m.u * 3)) { drawRect(color) }
            }
        }
        CqText(cqNeed(check, s, t), m, color, maxLines = 3)
    }
}

/** [check] in words. */
internal fun cqNeed(check: ConquestCheck, s: ConquestState, t: ConquestTables): String {
    val v = check.need.value
    val now = check.now ?: 0
    fun who(i: Int) = s.warrior(i)?.let { cqName(it, s, t) } ?: t.warriors.getOrNull(i)?.name ?: "?"
    return when (check.need.kind) {
        ConquestCondition.HP -> tr("HP {0}/{1}", now, v)
        ConquestCondition.ATTACK -> tr("Attack {0}/{1}", now, v)
        ConquestCondition.DEFENSE -> tr("Defense {0}/{1}", now, v)
        ConquestCondition.SPEED -> tr("Speed {0}/{1}", now, v)
        ConquestCondition.LINK -> tr("Link {0}/{1}%", now, v)
        ConquestCondition.KINGDOM -> tr("Win a battle in {0}", t.kingdoms.getOrNull(v)?.name ?: "?")
        ConquestCondition.GENDER -> if (v == Conquest.WOMAN) tr("Linked with a woman") else tr("Linked with a man")
        ConquestCondition.ITEM -> tr("The Warrior holds {0}", t.items.getOrNull(v)?.name ?: "?")
        ConquestCondition.JOIN_OFFER -> tr("A Warrior offers to join after its battle")
        ConquestCondition.AFTER_EPISODE -> tr("Finish {0}", cqEpisode(v, t))
        ConquestCondition.DURING_EPISODE -> tr("Play {0}", cqEpisode(v, t))
        ConquestCondition.WARRIOR_AWAY -> tr("{0} in your army, in another kingdom", who(v))
        ConquestCondition.WARRIOR_HERE -> tr("{0} in the same kingdom", who(v))
        ConquestCondition.WOMEN_HERE -> tr("Female Warlords in the same kingdom {0}/{1}", now, v)
        ConquestCondition.GALLERY_POKEMON -> tr("Pokémon linked with so far {0}/{1}", now, v)
        ConquestCondition.GALLERY_TYPE -> tr("Every {0} Pokémon linked with ({1} so far)", activeTypeNames[v]?.let { com.pokedaisy.app.companion.data.typeLabel(it) } ?: "?", now)
        ConquestCondition.GALLERY_WARRIORS -> tr("Warriors in the gallery {0}/{1}", now, v)
    }
}

/** A story's name from the cart, else its Warlord's. */
internal fun cqEpisode(id: Int, t: ConquestTables): String = ConquestArt.episodeName(id).ifEmpty {
    t.episodes.getOrNull(id)?.warrior?.let { t.warriors.getOrNull(it)?.name }.orEmpty().ifEmpty { tr("Story {0}", id + 1) }
}

// ---- MAP ----

/** Ransei from the cart, each castle flying its owner's colour; the picked kingdom's people, places and wild Pokemon beside it. */
@Composable
fun ConquestMapScreen(s: ConquestState, t: ConquestTables, ui: ConquestUiState, onWarrior: (Int) -> Unit, modifier: Modifier = Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val k = ui.kingdom ?: s.battle?.kingdom?.takeIf { it >= 0 } ?: s.leader?.kingdom ?: 0
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        val now = s.kingdoms[k]
        val foe = now.army >= 0 && now.army != s.army
        CqTopLine(s, t, title = t.kingdoms[k].name, foe = foe)
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight * 0.95f) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(u * 5)) {
                CqRansei(s, t, k, Modifier.weight(1.12f).fillMaxHeight()) { ui.kingdom = it }
                CqKingdom(k, s, t, onWarrior, Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 5)) {
                CqRansei(s, t, k, Modifier.fillMaxWidth().aspectRatio(1.15f)) { ui.kingdom = it }
                CqKingdom(k, s, t, onWarrior, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CqRansei(s: ConquestState, t: ConquestTables, picked: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    CqCard(modifier, pad = PaddingValues(start = u * 2, end = u * 4, top = u * 2, bottom = u * 4)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The land fills 25..513 x 20..440 of the game's 544 x 448 picture: it's shown whole, as large as it fits.
            val scale = minOf(maxWidth / ConquestArt.MAP_W.dp, maxHeight / ConquestArt.MAP_H.dp)
            val w = ConquestArt.MAP_W.dp * scale
            val h = ConquestArt.MAP_H.dp * scale
            val left = (maxWidth - w) / 2
            val top = (maxHeight - h) / 2
            Canvas(Modifier.fillMaxSize()) { drawRect(Color(0xFF00398B)) }
            CqPicture(ConquestArt.MAP, Modifier.offset(left, top).size(w, h), scale = ContentScale.FillBounds)
            fun spot(k: Int) = ConquestArt.KINGDOM_SPOTS[k].let { (x, y) -> left + w * (x / ConquestArt.MAP_W.toFloat()) to top + h * (y / ConquestArt.MAP_H.toFloat()) }
            // The roads: the picked kingdom's in gold, the rest faint.
            Canvas(Modifier.fillMaxSize()) {
                val px = gbaPixelPx()
                for (k in t.kingdoms) for (n in k.neighbours) if (n > k.id) {
                    val on = k.id == picked || n == picked
                    val a = spot(k.id).let { Offset(it.first.toPx(), it.second.toPx()) }
                    val b = spot(n).let { Offset(it.first.toPx(), it.second.toPx()) }
                    drawLine(Color(0x90182038), a, b, 3 * px)
                    drawLine(if (on) ConquestColors.GOLD else Color(0x90F0E8D0), a, b, px * if (on) 2 else 1)
                }
            }
            val mark = u * 15
            for (k in t.kingdoms) {
                val (x, y) = spot(k.id)
                val now = s.kingdoms[k.id]
                val color = when {
                    !now.inPlay -> Color(0xFF808080)
                    now.army == s.army -> Color(0xFF2848D8)
                    now.army >= 0 -> Color(0xFFD02818)
                    else -> Color(0xFFE8E0C8)
                }
                Box(Modifier.offset(x - mark / 2, y - mark / 2).size(mark).cqTap { onPick(k.id) }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val px = gbaPixelPx()
                        drawPixelRoundRect(if (k.id == picked) ConquestColors.CURSOR else Color(0xFF202020), Offset.Zero, size, 3 * px)
                        drawPixelRoundRect(color, Offset(2 * px, 2 * px), Size(size.width - 4 * px, size.height - 4 * px), 2 * px)
                    }
                    val people = s.warriors.count { it.kingdom == k.id && it.army == now.army && it.army >= 0 }
                    if (people > 0) CqText("$people", small, Color.White, shadow = Color(0xFF202020))
                }
            }
            // What the colours say, in the sea under the land where there's room for a line.
            if (top > u * 12) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = u * 3), horizontalArrangement = Arrangement.spacedBy(u * 4), verticalAlignment = Alignment.CenterVertically,
            ) {
                fun count(yours: Boolean) = s.kingdoms.count { it.inPlay && it.army >= 0 && (it.army == s.army) == yours }
                for ((color, label) in listOf(Color(0xFF2848D8) to tr("Yours: {0}", count(true)), Color(0xFFD02818) to tr("Others: {0}", count(false)))) {
                    Canvas(Modifier.size(u * 8)) { drawPixelRoundRect(Color(0xFF202020), Offset.Zero, size, 2 * gbaPixelPx()); drawPixelRoundRect(color, Offset(gbaPixelPx(), gbaPixelPx()), Size(size.width - 2 * gbaPixelPx(), size.height - 2 * gbaPixelPx()), gbaPixelPx()) }
                    CqText(label, small, Color.White, shadow = Color(0xFF101830))
                }
            }
            // The picked one's name, under its castle as the game's label.
            val (px, py) = spot(picked)
            Box(Modifier.offset((px - u * 34).coerceIn(0.dp, (maxWidth - u * 68).coerceAtLeast(0.dp)), (py + mark * 0.62f).coerceAtMost(maxHeight - u * 20)).width(u * 68), contentAlignment = Alignment.TopCenter) {
                CqCard(pad = PaddingValues(start = u * 5, end = u * 6, top = u, bottom = u * 3)) { CqText(t.kingdoms[picked].name, small) }
            }
        }
    }
}

@Composable
private fun CqKingdom(k: Int, s: ConquestState, t: ConquestTables, onWarrior: (Int) -> Unit, modifier: Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val about = t.kingdoms[k]
    val now = s.kingdoms[k]
    val owner = s.armies.firstOrNull { it.id == now.army }
    val people = s.warriors.filter { it.kingdom == k && it.army >= 0 && it.army == now.army }.sortedByDescending { it.lead?.strength ?: 0 }
    val free = s.warriors.filter { it.kingdom == k && now.sites.any { site -> it.index in site.warriors } && it.army != now.army }
    CqScroll(modifier, u * 4) {
        CqCard(Modifier.fillMaxWidth(), pad = PaddingValues(start = u * 2, end = u * 4, top = u * 2, bottom = u * 5)) { Column(verticalArrangement = Arrangement.spacedBy(u * 2)) {
            CqPicture(ConquestArt.kingdom(k), Modifier.fillMaxWidth().aspectRatio(256f / 104f), scale = ContentScale.Crop)
            Column(Modifier.padding(horizontal = u * 4), verticalArrangement = Arrangement.spacedBy(u)) {
                val holder = owner?.let { a -> s.warrior(a.leader)?.let { cqName(it, s, t) } }
                CqLine(tr("Held by"), holder ?: if (now.inPlay) tr("No one") else tr("Not in this story"), small, if (now.army == s.army) c.mine else if (now.army >= 0) c.foe else c.muted)
                CqLine(tr("Battle here"), tr("{0} turns", about.turns), small)
                CqLine(tr("To win"), if (about.banners) tr("Take the banners") else tr("Beat everyone"), small)
                about.swarm.let { sp -> t.species.getOrNull(sp)?.let { CqLine(tr("Swarms of"), it.name, small) } }
                CqLine(tr("Next to"), about.neighbours.joinToString(", ") { t.kingdoms[it].name }, small)
            }
        } }
        if (people.isNotEmpty()) CqSection(tr("Warriors"), Modifier.fillMaxWidth(), note = tr("Strength {0}", people.sumOf { it.lead?.strength ?: 0 }), foe = now.army != s.army) {
            people.take(6).forEach { CqPersonLine(it, s, t, small, onWarrior) }
            if (people.size > 6) CqText(tr("and {0} more", people.size - 6), small, c.muted)
        }
        val wild = now.sites.filter { it.open && it.wild.isNotEmpty() }
        if (wild.isNotEmpty()) CqSection(tr("Out this month"), Modifier.fillMaxWidth()) {
            wild.forEach { site ->
                CqLine(t.sites[site.id].name, tr("Lv{0}", site.level), small)
                site.wild.chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth()) { pair.forEach { sp ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 2)) {
                        CqMon(sp, u, size = 24)
                        Column {
                            CqText(t.species[sp].name, small)
                            s.mine.maxByOrNull { t.maxLink(it.id, sp) }?.let { best -> t.maxLink(best.id, sp).takeIf { it >= 70 }?.let { CqText("${cqName(best, s, t)} $it%", small, if (it >= 100) c.good else c.muted) } }
                        }
                    }
                }; if (pair.size < 2) Spacer(Modifier.weight(1f)) } }
            }
        }
        if (free.isNotEmpty()) CqSection(tr("Could join you"), Modifier.fillMaxWidth()) { free.forEach { CqPersonLine(it, s, t, small, onWarrior) } }
        val shops = now.sites.filter { it.open && it.wild.isEmpty() && t.sites[it.id].name.isNotBlank() }
        if (shops.isNotEmpty()) CqSection(tr("Places"), Modifier.fillMaxWidth()) { shops.forEach { CqLine(t.sites[it.id].name, tr("Lv{0}", it.level), small) } }
        // What can ever be found here: the rest of the month's lottery.
        val ever = t.species.filter { it.appearsIn(k) && now.sites.none { site -> it.id in site.wild } }
        if (ever.isNotEmpty()) CqSection(tr("Other months"), Modifier.fillMaxWidth()) {
            CqText(ever.joinToString(", ") { if (it.needsLevel2(k)) "${it.name} (${tr("Lv{0}", 2)}+)" else it.name }, small, maxLines = 12)
        }
    }
}

@Composable
private fun CqPersonLine(w: ConquestWarrior, s: ConquestState, t: ConquestTables, m: GbaTextMetrics, onWarrior: (Int) -> Unit) {
    val u = m.u
    Row(Modifier.fillMaxWidth().cqTap { onWarrior(w.index) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
        CqPicture(ConquestArt.smallFace(t.warriors[w.id].sprite), Modifier.size(u * 22), w.acted)
        w.lead?.let { CqMon(it.species, u, size = 22) }
        Column(Modifier.weight(1f)) {
            CqText(cqName(w, s, t), m, fit = true)
            w.lead?.let { CqText(t.species[it.species].name, m, c.muted, fit = true) }
        }
        w.lead?.let { mon -> CqTypes(types(t.species[mon.species]), u * 6); CqNumber(mon.strength, m) }
    }
}

// ---- LINKS ----

/** Who links best with whom: worth doing this month, by Pokemon, by Warrior. The game has it only in the title's gallery. */
@Composable
fun ConquestLinksScreen(s: ConquestState, t: ConquestTables, ui: ConquestUiState, onWarrior: (Int) -> Unit, modifier: Modifier = Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        CqKeys(listOf(tr("THIS MONTH"), tr("BY POKéMON"), tr("BY WARRIOR")), ui.linkMode, small) { ui.linkMode = it }
        when (ui.linkMode) {
            0 -> CqChances(s, t, ui, onWarrior, Modifier.weight(1f))
            1 -> CqSplit(Modifier.weight(1f), small, {
                CqPickGrid(t.species.map { it.id }, (ui.linkSpecies ?: s.leader?.lead?.species ?: 0), small, { t.species[it].name }, { CqMon(it, u, size = 28) }) { ui.linkSpecies = it }
            }) { CqPartners(ui.linkSpecies ?: s.leader?.lead?.species ?: 0, s, t, onWarrior, it) }
            else -> {
                val people = remember(s) { s.warriors.sortedWith(compareBy<ConquestWarrior> { it.army != s.army || it.role == com.pokedaisy.app.companion.data.ConquestRole.FREE }.thenBy { cqName(it, s, t) }) }
                val who = s.warrior(ui.linkWarrior ?: -1) ?: s.leader ?: people.firstOrNull()
                CqSplit(Modifier.weight(1f), small, {
                    CqPickGrid(people.map { it.index }, who?.index ?: -1, small, { i -> s.warrior(i)?.let { cqName(it, s, t) }.orEmpty() }, { i ->
                        s.warrior(i)?.let { CqPicture(ConquestArt.smallFace(t.warriors[it.id].sprite), Modifier.size(u * 28)) }
                    }) { ui.linkWarrior = it }
                }) { if (who != null) CqWarriorLinks(who, s, t, it) }
            }
        }
    }
}

@Composable
private fun CqSplit(modifier: Modifier, m: GbaTextMetrics, list: @Composable () -> Unit, detail: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(modifier) {
        if (maxWidth > maxHeight * 0.95f) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(m.u * 5)) {
            Box(Modifier.weight(0.9f).fillMaxHeight()) { list() }; detail(Modifier.weight(1f).fillMaxHeight())
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(m.u * 5)) {
            Box(Modifier.weight(0.8f).fillMaxWidth()) { list() }; detail(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun CqPickGrid(ids: List<Int>, picked: Int, m: GbaTextMetrics, name: (Int) -> String, icon: @Composable (Int) -> Unit, onPick: (Int) -> Unit) {
    val u = m.u
    BoxWithConstraints {
        val state = androidx.compose.foundation.lazy.grid.rememberLazyGridState(ids.indexOf(picked).coerceAtLeast(0))
        LazyVerticalGrid(
            GridCells.Fixed((maxWidth / (u * 56)).toInt().coerceAtLeast(2)), Modifier.fillMaxSize(), state, PaddingValues(bottom = u * 4),
            horizontalArrangement = Arrangement.spacedBy(u * 3), verticalArrangement = Arrangement.spacedBy(u * 3),
        ) {
            items(ids, key = { it }) { id ->
                CqCard(Modifier.fillMaxWidth().cqTap { onPick(id) }, picked = id == picked, pad = PaddingValues(start = u * 2, end = u * 4, top = u, bottom = u * 3)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { icon(id); FittedGbaText(name(id), c.text, c.textShadow, m) }
                }
            }
        }
    }
}

@Composable
private fun CqChances(s: ConquestState, t: ConquestTables, ui: ConquestUiState, onWarrior: (Int) -> Unit, modifier: Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val chances = remember(s) { conquestChances(s, t) }
    val recruits = remember(s) { conquestRecruits(s) }
    val wild: @Composable (Modifier) -> Unit = { mod ->
        CqSection(tr("Better links out now"), mod) {
            if (chances.isEmpty()) CqText(tr("Nothing in your kingdoms beats the links you have."), small, c.muted, maxLines = 3)
            chances.take(14).forEach { ch ->
                Row(Modifier.fillMaxWidth().cqTap { ui.linkSpecies = ch.species; ui.linkMode = 1 }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqMon(ch.species, u, size = 26)
                    CqPicture(ConquestArt.smallFace(t.warriors[ch.warrior.id].sprite), Modifier.size(u * 26))
                    Column(Modifier.weight(1f)) {
                        CqText(tr("{0} with {1}", t.species[ch.species].name, cqName(ch.warrior, s, t)), small)
                        CqText(
                            "${t.kingdoms[ch.kingdom].name}, ${t.sites[ch.site].name}" + if (ch.near) "" else "  " + tr("({0} is in {1})", cqName(ch.warrior, s, t), t.kingdoms[ch.warrior.kingdom].name),
                            small, c.muted, maxLines = 2,
                        )
                    }
                    CqText("${ch.maxLink}%", small, if (ch.maxLink >= 100) c.good else c.text, bold = true)
                }
            }
        }
    }
    val people: @Composable (Modifier) -> Unit = { mod ->
        CqSection(tr("Could join you"), mod) {
            if (recruits.isEmpty()) CqText(tr("No Warrior is wandering in your kingdoms."), small, c.muted, maxLines = 3)
            recruits.forEach { w -> Column {
                CqPersonLine(w, s, t, small, onWarrior)
                CqText(t.kingdoms[w.kingdom].name, small, c.muted)
            } }
            CqRule(small)
            CqText(tr("They may join if you beat them fast, with a super effective hit, or without taking damage."), small, c.muted, maxLines = 4)
        }
    }
    BoxWithConstraints(modifier) {
        if (maxWidth > maxHeight * 0.95f) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(u * 5)) {
            CqScroll(Modifier.weight(1.2f).fillMaxHeight(), u * 4) { wild(Modifier.fillMaxWidth()) }
            CqScroll(Modifier.weight(1f).fillMaxHeight(), u * 4) { people(Modifier.fillMaxWidth()) }
        } else CqScroll(Modifier.fillMaxSize(), u * 5) { wild(Modifier.fillMaxWidth()); people(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun CqPartners(species: Int, s: ConquestState, t: ConquestTables, onWarrior: (Int) -> Unit, modifier: Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val sp = t.species[species]
    val partners = remember(s, species) { conquestPartners(species, s, t) }
    CqScroll(modifier, u * 4) {
        CqSection(sp.name, Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                CqMon(species, u)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(u * 3)) { types(sp).forEach { ty -> activeTypeNames[ty]?.let { TypeBadge(it) } } }
                    CqText(
                        conquestWildNow(species, s).joinToString(", ") { (k, _) -> t.kingdoms[k].name }.let { if (it.isEmpty()) tr("Not out this month") else tr("Out now: {0}", it) },
                        small, if (conquestWildNow(species, s).any { (k, _) -> s.kingdoms[k].army == s.army }) c.good else c.muted, maxLines = 2,
                    )
                }
            }
            val ever = t.kingdoms.filter { sp.appearsIn(it.id) }
            if (ever.isNotEmpty()) CqText(tr("Lives in {0}", ever.joinToString(", ") { it.name }), small, c.muted, maxLines = 4)
        }
        CqSection(tr("Best partners"), Modifier.fillMaxWidth()) {
            partners.take(12).forEach { (w, max) ->
                Row(Modifier.fillMaxWidth().cqTap { onWarrior(w.index) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqPicture(ConquestArt.smallFace(t.warriors[w.id].sprite), Modifier.size(u * 24))
                    Column(Modifier.weight(1f)) {
                        CqText(cqName(w, s, t), small, if (w.army == s.army) c.mine else c.text)
                        CqText(cqWhere(w, s, t), small, c.muted)
                    }
                    if (w.mons.any { it.species == species }) CqText(tr("Linked"), small, c.good)
                    CqText("$max%", small, if (max >= 100) c.good else c.text, bold = true)
                }
            }
        }
    }
}

/** Where a Warrior is and whose: "Aurora", "Ignis, Hideyoshi's army", "Ignis, free". */
internal fun cqWhere(w: ConquestWarrior, s: ConquestState, t: ConquestTables): String {
    val place = t.kingdoms[w.kingdom].name
    if (w.role == com.pokedaisy.app.companion.data.ConquestRole.FREE) return tr("{0}, no army", place)
    if (w.army == s.army) return tr("{0}, yours", place)
    val leader = s.armies.firstOrNull { it.id == w.army }?.let { s.warrior(it.leader) }
    return if (leader == null) place else tr("{0}, {1}'s army", place, cqName(leader, s, t))
}

@Composable
private fun CqWarriorLinks(w: ConquestWarrior, s: ConquestState, t: ConquestTables, modifier: Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val best = remember(w.id) { t.species.map { it.id to t.maxLink(w.id, it.id) }.sortedByDescending { it.second }.take(24) }
    CqScroll(modifier, u * 4) {
        CqSection(cqName(w, s, t), Modifier.fillMaxWidth(), foe = w.army >= 0 && w.army != s.army) {
            CqText(cqWhere(w, s, t), small, c.muted)
            CqTypeLine(tr("Good with"), t.warriors[w.id].specialties, small)
        }
        CqSection(tr("Best links"), Modifier.fillMaxWidth()) {
            best.forEach { (sp, max) ->
                val out = conquestWildNow(sp, s)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqMon(sp, u, size = 24)
                    Column(Modifier.weight(1f)) {
                        CqText(t.species[sp].name, small)
                        if (out.isNotEmpty()) CqText(tr("Out now: {0}", out.joinToString(", ") { (k, _) -> t.kingdoms[k].name }), small, c.muted)
                    }
                    if (w.mons.any { it.species == sp }) CqText(tr("Linked"), small, c.good)
                    CqTypes(types(t.species[sp]), u * 6)
                    CqText("$max%", small, if (max >= 100) c.good else c.text, bold = true)
                }
            }
        }
    }
}

// ---- GOALS ----

/** The story and what's left of it, the Warlords who can rise, the Pokemon that can evolve, the gallery, the other stories. */
@Composable
fun ConquestGoalsScreen(s: ConquestState, t: ConquestTables, onWarrior: (Int) -> Unit, modifier: Modifier = Modifier) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val story: @Composable () -> Unit = {
        CqSection(cqEpisode(s.episode.coerceAtLeast(0), t), Modifier.fillMaxWidth()) {
            ConquestArt.episodeText(s.episode).takeIf { it.isNotEmpty() }?.let { CqText(it, small, maxLines = 8) }
            CqRule(small)
            CqText(cqGoalWords(t.episodes.getOrNull(s.episode)?.goal), small, c.key, maxLines = 2)
            conquestGoal(s, t)?.let { (now, of) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                    CqBar(now, of, ConquestColors.HP, Modifier.weight(1f).height(u * 6)); CqText("$now/$of", small)
                }
            }
            CqLine(tr("Your strength"), "${s.mine.sumOf { it.lead?.strength ?: 0 }}", small)
        }
        CqSection(tr("Gallery"), Modifier.fillMaxWidth()) {
            CqLine(tr("Pokémon linked with"), "${s.linked.size}/${t.species.size}", small)
            CqLine(tr("Pokémon seen"), "${s.seen.size}/${t.species.size}", small)
            CqLine(tr("Stories finished"), "${s.episodesDone.size}/${t.episodes.size}", small)
            val missing = t.species.filter { it.id !in s.linked && conquestWildNow(it.id, s).any { (k, _) -> s.kingdoms[k].army == s.army } }
            if (missing.isNotEmpty()) {
                CqText(tr("New to you and out in your kingdoms:"), small, c.muted, maxLines = 2)
                missing.take(12).chunked(2).forEach { pair -> Row(Modifier.fillMaxWidth()) { pair.forEach { sp ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { CqMon(sp.id, u, size = 22); CqText(sp.name, small) }
                }; if (pair.size < 2) Spacer(Modifier.weight(1f)) } }
            }
        }
    }
    val growth: @Composable () -> Unit = {
        val rising = s.mine.mapNotNull { w -> conquestRankChecks(w, s, t).takeIf { it.isNotEmpty() }?.let { w to it } }.sortedByDescending { (_, l) -> l.count { it.met == true } * 100 / l.size }
        CqSection(tr("Warlords' next ranks"), Modifier.fillMaxWidth()) {
            if (rising.isEmpty()) CqText(tr("None in your army."), small, c.muted)
            rising.take(6).forEach { (w, checks) ->
                Row(Modifier.fillMaxWidth().cqTap { onWarrior(w.index) }, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                    CqPicture(ConquestArt.smallFace(t.warriors[w.id].sprite), Modifier.size(u * 26))
                    Column(Modifier.weight(1f)) {
                        CqText(tr("{0} with {1}", cqName(w, s, t), t.warriors[w.id].rankUpSpecies.joinToString(" / ") { t.species[it].name }), small, maxLines = 2)
                        checks.forEach { CqCheckLine(it, s, t, small) }
                    }
                }
            }
        }
        val evolving = s.mine.flatMap { w -> w.mons.flatMap { mon -> t.species[mon.species].evolutions.map { e -> Triple(w, mon, e) } } }
            .map { (w, mon, e) -> Triple(w, mon to e, conquestEvolutionChecks(e.needs, mon, w, t)) }
            .sortedByDescending { (_, _, l) -> l.map { ch -> if (ch.met == true) 100 else if (ch.need.value > 0) ((ch.now ?: 0) * 99 / ch.need.value).coerceAtMost(99) else 0 }.average() }
        CqSection(tr("Closest to evolving"), Modifier.fillMaxWidth()) {
            if (evolving.isEmpty()) CqText(tr("None of your Pokémon evolve."), small, c.muted)
            evolving.take(8).forEach { (w, what, checks) ->
                val (mon, e) = what
                Row(Modifier.fillMaxWidth().cqTap { onWarrior(w.index) }, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                    CqMon(mon.species, u, size = 26)
                    Column(Modifier.weight(1f)) {
                        CqText(tr("{0}'s {1} into {2}", cqName(w, s, t), t.species[mon.species].name, t.species[e.into].name), small, maxLines = 2)
                        checks.forEach { CqCheckLine(it, s, t, small) }
                    }
                }
            }
        }
    }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        CqTopLine(s, t)
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight * 0.95f) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(u * 5)) {
                CqScroll(Modifier.weight(1f).fillMaxHeight(), u * 4) { story() }
                CqScroll(Modifier.weight(1.1f).fillMaxHeight(), u * 4) { growth() }
            } else CqScroll(Modifier.fillMaxSize(), u * 4) { story(); growth() }
        }
    }
}

private fun cqGoalWords(goal: Int?): String = when (goal) {
    2 -> tr("Link with 100 kinds of Pokémon")
    3 -> tr("Have 40 Warriors in your army")
    4 -> tr("Win five battles")
    5 -> tr("Unite Ransei before January, Year 4")
    else -> tr("Unite the kingdoms")
}

// ---- BATTLE ----

/**
 * The battle: both sides with HP, and for the picked one of the player's what its move does to each foe and what each does
 * back, worked out the way the game's own preview is (which shows one target at a time, after moving).
 */
@Composable
fun ConquestBattleScreen(b: ConquestBattle, s: ConquestState, t: ConquestTables, ui: ConquestUiState, modifier: Modifier = Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val mine = b.mine
    val unit = mine.firstOrNull { it.slot == ui.unit && it.hp > 0 } ?: mine.firstOrNull { it.hp > 0 } ?: mine.firstOrNull()
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 4)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) { CqPlate(t.kingdoms.getOrNull(b.kingdom)?.name ?: tr("Battle"), m, note = if (b.banners) tr("Take the banners") else tr("Beat everyone")) }
            CqSlip(tr("Turns left: {0}", b.turnsLeft), m)
        }
        val ours: @Composable (Modifier) -> Unit = { mod -> CqScroll(mod, u * 3) {
            mine.forEach { o -> CqUnitCard(o, s, t, picked = o === unit, onClick = { ui.unit = o.slot }) }
            unit?.let { o ->
                val move = t.moves.getOrNull(t.species[o.mon.species].move)
                if (move != null) CqCard(Modifier.fillMaxWidth()) { Row(horizontalArrangement = Arrangement.spacedBy(u * 6)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 2)) {
                        CqText(move.name, small, c.mine)
                        activeTypeNames[move.type]?.let { TypeBadge(it) }
                        CqText(tr("Power {0}  Hits {1}%", move.power, move.accuracy), small, maxLines = 2)
                        CqText(t.abilities.getOrNull(o.mon.ability).orEmpty(), small, c.muted)
                    }
                    CqRange(move.range, u * 7)
                } }
            }
        } }
        val theirs: @Composable (Modifier) -> Unit = { mod -> CqScroll(mod, u * 3) {
            b.foes.sortedBy { it.hp == 0 }.forEach { f -> CqUnitCard(f, s, t, picked = false, versus = unit) }
            CqText(tr("Damage is a close guess: height, sides and stat changes aren't counted."), small, c.muted, maxLines = 3)
        } }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth > maxHeight * 0.95f) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(u * 5)) {
                ours(Modifier.weight(0.85f).fillMaxHeight()); theirs(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(u * 5)) {
                ours(Modifier.weight(1f).fillMaxWidth()); theirs(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CqUnitCard(x: ConquestUnit, s: ConquestState, t: ConquestTables, picked: Boolean, versus: ConquestUnit? = null, onClick: (() -> Unit)? = null) {
    val small = rememberGbaTextMetrics(1f)
    val u = small.u
    val sp = t.species[x.mon.species]
    val w = s.warrior(x.warrior)
    val out = x.hp == 0
    CqCard(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.cqTap(onClick) else Modifier), picked = picked,
        pad = PaddingValues(start = u * 3, end = u * 5, top = u * 2, bottom = u * 4),
    ) { Column(verticalArrangement = Arrangement.spacedBy(u * 2)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
            if (w != null) CqPicture(ConquestArt.smallFace(t.warriors[w.id].sprite), Modifier.size(u * 28), dim = out)
            CqMon(x.mon.species, u, dim = out, size = 28)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqText(if (w != null) "${cqName(w, s, t)} / ${sp.name}" else sp.name, small, if (out) c.muted else if (x.mine) c.mine else c.foe, Modifier.weight(1f), fit = true)
                    CqTypes(types(sp), u * 7)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                    CqBar(x.hp, x.maxHp, if (x.mine) ConquestColors.HP else ConquestColors.HP_FOE, Modifier.weight(1f).height(u * 5), back = Color(0xFF403848))
                    CqText("${x.hp}/${x.maxHp}", small)
                }
            }
        }
        if (versus != null && !out && versus.hp > 0) {
            val deal = conquestDamage(s, t, versus, x)
            val take = conquestDamage(s, t, x, versus)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 4)) {
                CqVerdict(tr("You deal"), deal, x.hp, c.good, small, Modifier.weight(1f))
                CqVerdict(tr("You take"), take, versus.hp, c.foe, small, Modifier.weight(1f))
            }
        }
    } }
}

/** "You deal 26", with the type verdict, in [strong] when it's enough to win outright. */
@Composable
private fun CqVerdict(label: String, hit: Pair<Int, Int>?, hp: Int, strong: Color, m: GbaTextMetrics, modifier: Modifier) {
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(m.u * 3)) {
            CqText(label, m, c.muted)
            CqText(hit?.let { "${it.first}" } ?: "-", m, if (hit != null && hit.first >= hp) strong else c.text, bold = true)
        }
        hit?.let { (dmg, pct) ->
            val word = when { pct == 0 -> tr("No effect"); pct > 100 -> tr("Super effective"); pct < 100 -> tr("Not very effective"); else -> null }
            val ko = if (dmg >= hp) tr("Enough to beat it") else null
            (ko ?: word)?.let { CqText(it, m, if (ko != null) strong else c.muted, fit = true) }
        }
    }
}

/** The tab [tab] of a Conquest game ([ConquestUiState] keeps what's picked in it); [onWarrior] opens a Warrior's page in ARMY. */
@Composable
internal fun ConquestTab(tab: String, s: ConquestState?, ui: ConquestUiState, onWarrior: (Int) -> Unit) {
    val t = Conquest.tables
    if (s == null || t == null || !s.inStory) { ConquestWaiting(); return }
    when (tab) {
        "PARTY" -> ConquestArmyScreen(s, t, ui)
        "MAP" -> ConquestMapScreen(s, t, ui, onWarrior)
        "LINKS" -> ConquestLinksScreen(s, t, ui, onWarrior)
        "GUIDE" -> ConquestGoalsScreen(s, t, onWarrior)
        "BATTLE" -> s.battle?.let { ConquestBattleScreen(it, s, t, ui) } ?: ConquestWaiting()
    }
}
