package com.pokedaisy.app.companion.data

/** Whose voice READ ALOUD says a box in. [OTHER]: a sign, an item, a Pokémon, or nobody we can name for sure. */
enum class Speaker { MALE, FEMALE, OTHER }

/**
 * Who is talking, a box at a time, the first of these that answers:
 *  1. a name at the start of a line ("MOM: ..."), which holds for the message's next boxes: others join in once a talk has begun;
 *  2. FireRed / LeafGreen: the ink the message starts in, blue for a man and red for a woman (the game picks it by the sprite of
 *     whoever was talked to, and a scene's script by hand);
 *  3. Emerald, which marks nobody: the sprite of the person talked to, where the sprites are the cart's own ([ownSprites]).
 * When unsure it's [Speaker.OTHER]: a plain voice is better than the wrong one.
 */
class Speakers(private val letters: DialogueLetters, private val mem: MemoryReader, private val ownSprites: () -> Boolean = { false }) {
    private var message: DialogueMessage? = null
    private var named: Speaker? = null
    private var seen = Speaker.OTHER
    private val cell = ByteArray(1)

    /** Who says [lines], the box of [message] that has just come up. */
    fun of(message: DialogueMessage, lines: List<String>): Speaker {
        if (message !== this.message) {
            this.message = message
            named = null
            seen = if (letters === DialogueLetters.EMERALD) talkedTo() else byInk(message.ink)
        }
        lines.firstNotNullOfOrNull(::byName)?.let { named = it }
        return named ?: seen
    }

    private fun talkedTo(): Speaker {
        if (!ownSprites() || !mem.readInto(SELECTED, cell)) return Speaker.OTHER
        // 0 is nobody (the player's own slot): the game sets it back every frame the player can walk.
        val slot = cell[0].toInt() and 0xFF
        if (slot !in 1 until OBJECTS || !mem.readInto(OBJECT_EVENTS + slot * OBJECT_SIZE + GRAPHICS, cell)) return Speaker.OTHER
        return bySprite(cell[0].toInt() and 0xFF)
    }

    companion object {
        // Emerald (every Western language): gSelectedObjectEvent, gObjectEvents, a slot's size and its graphicsId.
        internal const val SELECTED = 0x03005DF0L
        internal const val OBJECT_EVENTS = 0x02037350L
        internal const val OBJECT_SIZE = 0x24
        internal const val GRAPHICS = 0x05
        private const val OBJECTS = 16

        private const val BLUE = 8
        private const val RED = 4

        internal fun byInk(ink: Int): Speaker = when (ink) {
            BLUE -> Speaker.MALE
            RED -> Speaker.FEMALE
            else -> Speaker.OTHER
        }

        /** The one a line starts with the name of, "MOM: Hi!"; null without one we know. */
        internal fun byName(line: String): Speaker? {
            val colon = line.indexOf(':')
            if (colon !in 1..MAX_NAME) return null
            val name = line.substring(0, colon).trim()
            return when (name) {
                in MEN -> Speaker.MALE
                in WOMEN -> Speaker.FEMALE
                // Somebody else is named ("GUIDE: ..."): not the one who was talking before, and not known.
                in EITHER -> Speaker.OTHER
                else -> null
            }
        }

        internal fun bySprite(id: Int): Speaker = when {
            MALE_SPRITES.any { id in it } -> Speaker.MALE
            FEMALE_SPRITES.any { id in it } -> Speaker.FEMALE
            else -> Speaker.OTHER
        }

        private const val MAX_NAME = 14

        /** The people the English games name at the start of a line. */
        private val MEN = names(
            "OAK BILL CELIO WARDEN CAPTAIN PRESIDENT MAN KOGA ERIK PA DAD NORMAN BRENDAN WALLY SCOTT STEVEN ARCHIE MAXIE WALLACE JUAN " +
                "WATTSON BRAWLY TATE BRINEY RYDEL UNCLE SPENSER TUCKER NOLAND BRANDON SIDNEY DRAKE DOCK TY DAN JAY ROY JED LUKE RAY PAUL MEL " +
                "IAN LUC LEX MIK GEB JON JES RON",
        ) + setOf("MR. FUJI", "PROF. BIRCH", "PROF. COZMO", "PROF. OAK", "MR. BRINEY", "MR. STONE", "CAPT. STERN", "BIG BRO")
        private val WOMEN = names(
            "MOM DAISY LORELEI SELPHY LOSTELLE COPYCAT GIRL SARA MAY LIZA ROXANNE FLANNERY WINONA PHOEBE GLACIA ANABEL GRETA LUCY WANDA LANETTE " +
                "GABBY BEAUTY KIRA LIV ANNA AMY MEG LILA LEA DEZ GINA MIA LISA TORI TIA TYRA IVY KATE JOY MIU YUKI KIM IRIS RELI " +
                "LIA LIL NYA KIA AVA KIRI JAN EVE GIA MYA ELI ANNE",
        ) + "BIG SIS"
        private val EITHER = names("MC JOHN GUIDE CLERK JUDGE REFEREE ANNOUNCER REPORTER INTERVIEWER SECRETARY GRUNT FANS LEADER") + "BLEND MASTER"

        private fun names(words: String) = words.split(' ').toSet()

        /** Emerald's sprites by number (OBJ_EVENT_GFX_*), the player's and the rival's included; the rest are things and Pokémon. */
        private val MALE_SPRITES = listOf(
            0..3, 5..5, 7..7, 9..9, 11..11, 13..13, 15..15, 17..17, 19..19, 21..21, 23..23, 25..25, 27..27, 29..29, 31..31, 33..33, 35..39, 42..42,
            44..44, 46..46, 48..51, 54..56, 63..67, 69..69, 71..71, 73..74, 83..83, 99..104, 110..111, 115..117, 119..119, 121..121, 124..124,
            126..127, 129..129, 132..137, 189..191, 193..193, 195..196, 213..213, 216..216, 218..219, 223..223, 230..230, 234..235,
        )
        private val FEMALE_SPRITES = listOf(
            6..6, 8..8, 10..10, 12..12, 14..14, 16..16, 18..18, 20..20, 22..22, 24..24, 26..26, 28..28, 30..30, 32..32, 34..34, 40..40, 43..43,
            45..45, 47..47, 52..53, 57..58, 68..68, 70..70, 72..72, 75..75, 84..85, 89..93, 105..109, 112..112, 118..118, 120..120, 122..123,
            125..125, 128..128, 130..131, 138..139, 192..192, 194..194, 215..215, 217..217, 227..227, 231..231, 236..236,
        )
    }
}
