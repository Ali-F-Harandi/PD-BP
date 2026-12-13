package com.pokedaisy.app.companion.data

internal data class QuetzalGermanText(
    val species: Map<Int, String>,
    val moves: Map<Int, MoveInfo>,
    val items: Map<Int, String>,
)

/** The German patch replaces labels in Alpha 9 v1's English tables at the same addresses. */
internal fun readQuetzalGermanText(reader: MemoryReader): QuetzalGermanText {
    fun names(base: Long, stride: Int, count: Int): Map<Int, String> {
        val records = reader.readCoreMemory(base, count * stride)
        return buildMap {
            for (id in 1 until count) {
                val name = Gen3Text.decode(records, id * stride, stride)
                if (name.isNotEmpty() && Gen3Text.UNKNOWN !in name && name != "-" && name.any { it != '?' }) put(id, name)
            }
        }
    }

    val species = names(0x085181BCL, 13, 1529)
    val moveNames = names(0x08521D06L, 17, 849)
    val items = names(0x091EFDC4L, 20, 890)
    val moves = moveDataQuetzal.mapValues { (id, move) ->
        moveNames[id]?.let { move.copy(name = it) } ?: move
    }
    return QuetzalGermanText(speciesNamesQuetzal + species, moves, itemNamesQuetzal + items)
}
