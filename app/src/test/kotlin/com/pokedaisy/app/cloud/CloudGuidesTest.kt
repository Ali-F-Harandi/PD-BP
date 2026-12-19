package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.data.GuideWebSheet
import org.junit.Assert.assertEquals
import org.junit.Test

/** [CloudGuides.send]: a sheet goes up once, the game names it, and only a moved progress is written again. */
class CloudGuidesTest {
    @Test
    fun aSheetGoesUpOnceAndProgressFollows() {
        val cloud = FakeCloud()
        val a = cloud.device("Thor")
        val gz = CloudRules.gzip("""{"v":1,"bosses":[]}""")
        val sha = SpriteSheet.sha256(gz)
        val key = "c".repeat(40)
        fun built(beaten: List<Int>) = CloudGuides.Built("k", gz, sha, GuideWebSheet.Progress(beaten, beaten.size, 3))

        CloudGuides.send(a, key, built(listOf(0)))
        assertEquals(1, cloud.guides.size)
        assertEquals(sha, cloud.gameGuide[key]!!.first)
        assertEquals(listOf(0), cloud.gameGuide[key]!!.second["beaten"])

        // The same again: nothing written (the fake's entry is left as a marker).
        cloud.gameGuide[key] = "unchanged" to emptyMap()
        CloudGuides.send(a, key, built(listOf(0)))
        assertEquals("unchanged", cloud.gameGuide[key]!!.first)

        // A boss beaten: the progress moves, the sheet isn't sent again.
        cloud.guides.clear()
        CloudGuides.send(a, key, built(listOf(0, 1)))
        assertEquals(0, cloud.guides.size)
        assertEquals(listOf(0, 1), cloud.gameGuide[key]!!.second["beaten"])
        assertEquals(2, cloud.gameGuide[key]!!.second["next"])
    }
}
