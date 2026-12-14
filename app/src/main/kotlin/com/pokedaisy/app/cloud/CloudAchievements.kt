package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.AchievementsState

/** One achievement as the cloud keeps it: no URLs, only the badge's name on RetroAchievements' own badge host. */
data class CloudAchievement(
    val id: Int,
    val title: String,
    val description: String,
    val points: Int,
    /** rcheevos' unlocked bits: 1 softcore, 2 hardcore; 0 = locked. */
    val unlockedBits: Int,
    /** Unix seconds, 0 = locked or not known. */
    val unlockedAt: Long,
    /** `12345` for media.retroachievements.org/Badge/12345.png. */
    val badge: String?,
) {
    val unlocked get() = unlockedBits != 0
}

/** A game's RetroAchievements counts (the cloud's summary document, SHOW TO FRIENDS' copy). */
data class RaCounts(val total: Int, val unlocked: Int, val points: Int, val pointsUnlocked: Int) {
    fun toMap(): Map<String, Any?> = mapOf("total" to total, "unlocked" to unlocked, "points" to points, "pointsUnlocked" to pointsUnlocked)
}

/** A game's achievements in the cloud, as the lists read them: the counts, when, and from which device. */
data class CloudAchievementsInfo(val gameKey: String, val gameId: Int, val counts: RaCounts, val deviceName: String, val updatedAt: Long)

/**
 * A game's RetroAchievements as rcheevos holds them while it runs (users/{uid}/achievements/{game} + its list/current),
 * sent beside the game's save by [Cloud.afterPlay]. Its counts come from its own list, so they always agree.
 */
data class RaSnapshot(val gameId: Int, val title: String, val raUser: String?, val items: List<CloudAchievement>) {
    val counts: RaCounts = RaCounts(
        total = items.size,
        unlocked = items.count { it.unlocked },
        points = items.sumOf { it.points }.coerceAtMost(MAX_POINTS),
        pointsUnlocked = items.filter { it.unlocked }.sumOf { it.points }.coerceAtMost(MAX_POINTS),
    )

    /** What an unlock changes (not rarity or a progress count): sent again only when this does. */
    val fingerprint: String get() = "$gameId:${raUser.orEmpty()}:" + items.joinToString(",") { "${it.id}.${it.unlockedBits}" }

    fun summaryFields(): Map<String, Any?> = buildMap {
        put("gameId", gameId)
        put("title", title.take(120))
        raUser?.let { put("raUser", it.take(40)) }
        putAll(counts.toMap())
    }

    fun itemFields(): List<Map<String, Any?>> = items.map {
        buildMap {
            put("i", it.id); put("t", it.title.take(120)); put("d", it.description.take(400)); put("p", it.points)
            put("u", it.unlockedBits); put("at", it.unlockedAt)
            it.badge?.let { b -> put("b", b) }
        }
    }

    companion object {
        /** firestore.rules' caps (the cloud repo's rules/cloud.rules: achievementCounts). */
        const val MAX_ITEMS = 1000
        const val MAX_POINTS = 100_000

        private val BADGE = Regex("""/Badge/([A-Za-z0-9_]{1,40}?)(?:_lock)?\.png""")

        /** `12345` from any of rcheevos' badge URLs (RAOfflineProxy's local host included), else null. */
        fun badgeName(url: String?): String? = url?.let { BADGE.find(it)?.groupValues?.get(1) }

        /** The running game's, or null: signed out, still loading, or RetroAchievements has no set for this ROM. */
        fun of(state: AchievementsState): RaSnapshot? {
            val game = state.game ?: return null
            if (state.user == null || game.id <= 0 || state.achievements.isEmpty()) return null
            val items = state.achievements.distinctBy { it.id }.take(MAX_ITEMS).map {
                CloudAchievement(
                    id = it.id, title = it.title, description = it.description, points = it.points.coerceIn(0, 10_000),
                    unlockedBits = if (it.unlocked) it.unlockedBits.coerceIn(1, 3) else 0,
                    unlockedAt = if (it.unlocked) it.unlockedAt.coerceAtLeast(0) else 0L,
                    badge = badgeName(it.badgeUrl) ?: badgeName(it.lockedBadgeUrl),
                )
            }
            return RaSnapshot(game.id, game.title.orEmpty(), state.user, items)
        }
    }
}
