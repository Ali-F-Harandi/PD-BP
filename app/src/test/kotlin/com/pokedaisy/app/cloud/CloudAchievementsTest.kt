package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.Achievement
import com.pokedaisy.app.companion.AchievementGame
import com.pokedaisy.app.companion.AchievementsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** [RaSnapshot]: what CLOUD SYNC sends of a game's RetroAchievements, within the cloud's rules (rules/cloud.rules). */
class CloudAchievementsTest {
    private fun ach(id: Int, unlocked: Boolean, points: Int = 5, at: Long = 0) = Achievement(
        id = id, title = "Title $id", description = "Do thing $id", points = points, unlocked = unlocked, section = "LOCKED",
        badgeUrl = "https://media.retroachievements.org/Badge/$id.png",
        lockedBadgeUrl = "https://media.retroachievements.org/Badge/${id}_lock.png", unlockedAt = at,
    )

    private fun state(vararg a: Achievement, user: String? = "alice", gameId: Int = 515) = AchievementsState(
        user = user, game = AchievementGame(gameId, "Pokemon FireRed", "abc", a.size, 0, 0, 0), achievements = a.toList(),
    )

    @Test
    fun countsComeFromTheList() {
        val s = RaSnapshot.of(state(ach(1, true, 10, 1_700_000_000), ach(2, false, 25), ach(3, true, 5)))!!
        assertEquals(RaCounts(total = 3, unlocked = 2, points = 40, pointsUnlocked = 15), s.counts)
        val items = s.itemFields()
        assertEquals("1", items[0]["b"])
        assertEquals(1_700_000_000L, items[0]["at"])
        assertEquals(0, items[1]["u"])
        assertEquals(0L, items[1]["at"])
        assertEquals(mapOf("gameId" to 515, "title" to "Pokemon FireRed", "raUser" to "alice", "total" to 3, "unlocked" to 2,
            "points" to 40, "pointsUnlocked" to 15), s.summaryFields())
    }

    @Test
    fun nothingWithoutASetOrASignIn() {
        assertNull(RaSnapshot.of(state(ach(1, true), user = null)))
        assertNull(RaSnapshot.of(state(ach(1, true), gameId = 0)))
        assertNull(RaSnapshot.of(state()))
        assertNull(RaSnapshot.of(AchievementsState(user = "alice")))
    }

    @Test
    fun badgeNamesOnly() {
        assertEquals("12345", RaSnapshot.badgeName("https://media.retroachievements.org/Badge/12345.png"))
        assertEquals("12345", RaSnapshot.badgeName("https://media.retroachievements.org/Badge/12345_lock.png"))
        assertEquals("00123", RaSnapshot.badgeName("http://127.0.0.1:8090/Badge/00123.png"))
        assertNull(RaSnapshot.badgeName("https://example.com/x.png"))
        assertNull(RaSnapshot.badgeName("https://media.retroachievements.org/Badge/../../x.png"))
        assertNull(RaSnapshot.badgeName(null))
    }

    @Test
    fun withinTheRulesCaps() {
        val many = (1..1200).map { ach(it, it % 2 == 0, points = 200) }.toTypedArray()
        val s = RaSnapshot.of(state(*many))!!
        assertEquals(RaSnapshot.MAX_ITEMS, s.items.size)
        assertEquals(RaSnapshot.MAX_POINTS, s.counts.points)
        assertEquals(100_000, s.counts.pointsUnlocked)
        val long = RaSnapshot.of(state(ach(1, true).copy(title = "x".repeat(500), description = "y".repeat(900))))!!
        assertEquals(120, (long.itemFields()[0]["t"] as String).length)
        assertEquals(400, (long.itemFields()[0]["d"] as String).length)
    }

    @Test
    fun anUnlockChangesTheFingerprintRarityDoesNot() {
        val a = RaSnapshot.of(state(ach(1, false), ach(2, false)))!!
        val sameButRarer = RaSnapshot.of(state(ach(1, false).copy(rarity = 3f), ach(2, false).copy(progress = "2/10")))!!
        val unlocked = RaSnapshot.of(state(ach(1, true), ach(2, false)))!!
        assertEquals(a.fingerprint, sameButRarer.fingerprint)
        assertNotEquals(a.fingerprint, unlocked.fingerprint)
    }

    @Test
    fun fakeCloudKeepsThemAndTheServersPace() {
        val cloud = FakeCloud()
        val thor = cloud.device("Thor")
        val key = "a".repeat(40)
        thor.putAchievements(key, RaSnapshot.of(state(ach(1, true)))!!)
        assertEquals(1, thor.achievements().single().counts.unlocked)
        assertThrows(CloudException::class.java) { thor.putAchievements(key, RaSnapshot.of(state(ach(1, true), ach(2, true)))!!) }
        cloud.now += 11_000
        thor.putAchievements(key, RaSnapshot.of(state(ach(1, true), ach(2, true)))!!)
        assertEquals("Thor", thor.achievements().single().deviceName)
        assertEquals(2, thor.achievements().single().counts.unlocked)
    }
}
