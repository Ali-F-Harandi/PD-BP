package com.pokedaisy.app

import com.pokedaisy.app.companion.data.Gen3Text
import com.pokedaisy.app.companion.data.coop.CoopJoinRules
import com.pokedaisy.app.companion.data.coop.CoopStory
import com.pokedaisy.app.companion.data.coop.CoopStorySpots
import com.pokedaisy.app.companion.data.coop.PresenceUpdate
import com.pokedaisy.app.companion.data.save.Gen3BoxMon

interface CoopBattleField {
    fun mySpot(): CoopJoinRules.Spot?
    fun partnerSpot(): CoopJoinRules.Spot?
    fun hostParty(): List<ByteArray>
    fun foeSpecies(): Int
    fun storyAt(): CoopJoinRules.StoryAt = CoopJoinRules.StoryAt.NONE
    /** "YOUNGSTER ALLEN": the trainer's class and name from the ROM's own tables, for the join prompt; null = unreadable. */
    fun trainerTitle(trainerId: Int): String? = null
}

/** Reads the Emerald field between frames for joined battles and story locks. */
class EmeraldBattleField(
    private val read: (Long, Int) -> ByteArray?,
    private val position: () -> IntArray?,
    private val partner: () -> PresenceUpdate?,
    private val heldStory: () -> Int?,
) : CoopBattleField {
    override fun mySpot(): CoopJoinRules.Spot? {
        val p = position() ?: return null
        if (p.size < 5 || p[0] == 0) return null
        return CoopJoinRules.Spot(p[1], p[2], p[3] / 16, p[4] / 16)
    }

    override fun partnerSpot() = partner()?.takeIf { it.valid }?.let {
        CoopJoinRules.Spot(it.mapGroup, it.mapNum, it.fineX / 16, it.fineY / 16)
    }

    fun partySize(): Int? = read(CoopEmeraldRam.PLAYER_PARTY_COUNT, 1)?.firstOrNull()?.toInt()?.and(0xff)

    override fun hostParty(): List<ByteArray> {
        val count = partySize()?.coerceAtMost(6) ?: return emptyList()
        if (count == 0) return emptyList()
        val size = CoopEmeraldRam.MON_SIZE
        val bytes = read(CoopEmeraldRam.PLAYER_PARTY, count * size) ?: return emptyList()
        if (bytes.size < count * size) return emptyList()
        return List(count) { bytes.copyOfRange(it * size, (it + 1) * size) }
    }

    override fun foeSpecies(): Int {
        val bytes = read(CoopEmeraldRam.ENEMY_PARTY, CoopEmeraldRam.MON_SIZE) ?: return 0
        return runCatching { Gen3BoxMon.read(bytes, 0).species }.getOrDefault(0)
    }

    override fun trainerTitle(trainerId: Int): String? {
        if (trainerId !in 1 until CoopEmeraldRam.TRAINER_COUNT) return null
        val rec = read(CoopEmeraldRam.TRAINERS + trainerId * CoopEmeraldRam.TRAINER_SIZE, CoopEmeraldRam.TRAINER_SIZE)
            ?.takeIf { it.size == CoopEmeraldRam.TRAINER_SIZE } ?: return null
        val cls = rec[1].toInt() and 0xFF
        val clsName = if (cls < CoopEmeraldRam.TRAINER_CLASS_COUNT) {
            read(CoopEmeraldRam.TRAINER_CLASS_NAMES + cls * CoopEmeraldRam.TRAINER_CLASS_NAME_LEN, CoopEmeraldRam.TRAINER_CLASS_NAME_LEN)
                ?.let { Gen3Text.decode(it) } ?: ""
        } else ""
        val name = Gen3Text.decode(rec, CoopEmeraldRam.TRAINER_NAME_OFF, CoopEmeraldRam.TRAINER_NAME_LEN)
        // SWIMMER♂ / ♀: the pixel font has no gender signs (they'd fall back to the system font)
        return "$clsName $name".replace("♂", "").replace("♀", "").trim()
            .takeIf { name.isNotBlank() && Gen3Text.UNKNOWN !in it }
    }

    override fun storyAt(): CoopJoinRules.StoryAt {
        val held = heldStory()
        val event = if (held != null && held != 0) CoopStory.byId(held) else CoopStorySpots.at(mySpot())
        return CoopStorySpots.storyAt(event) { trainer ->
            CoopStorySpots.trainerBeaten(trainer) { address, length -> read(address, length)?.takeIf { it.size == length } }
        }
    }
}

/** The retail Emerald's RAM addresses the app side reads (the co-op bridge's own are in pk_coop_emerald.h). */
object CoopEmeraldRam {
    const val PLAYER_PARTY = 0x020244ECL
    const val PLAYER_PARTY_COUNT = 0x020244E9L
    const val ENEMY_PARTY = 0x02024744L
    const val MON_SIZE = 100
    // ROM: gTrainers (struct Trainer, 0x28 bytes: class +1, name[12] +4; pk_coop_emerald.h's COOP_EM_gTrainers) and
    // gTrainerClassNames ([66][13]), from the decomp's ELF.
    const val TRAINERS = 0x08310030L
    const val TRAINER_SIZE = 0x28
    const val TRAINER_COUNT = 855
    const val TRAINER_NAME_OFF = 4
    const val TRAINER_NAME_LEN = 12
    const val TRAINER_CLASS_NAMES = 0x0830FCD4L
    const val TRAINER_CLASS_COUNT = 66
    const val TRAINER_CLASS_NAME_LEN = 13
}
