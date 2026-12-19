package com.pokedaisy.app.companion.coop.speed

/** Speeds are x100 (150 = 1.5x). */
sealed interface SpeedMsg {
    data class Request(val id: Int, val speed: Int) : SpeedMsg
    data class Answer(val id: Int, val accepted: Boolean) : SpeedMsg
    data class Slowed(val on: Boolean) : SpeedMsg
    data class State(val speed: Int) : SpeedMsg
}

/** The shared speed's messages (types 0x0400-0x04FF), little-endian, byte 0 = [VERSION]. Anything off is dropped whole. */
object CoopSpeedWire {
    const val VERSION = 1
    const val REQUEST = 0x0401
    const val ANSWER = 0x0402
    const val SLOWED = 0x0403
    const val STATE = 0x0404

    /** The speeds a pair can share, x100. */
    val SPEEDS = listOf(100, 150, 200, 300, 400, 500, 600, 800, 1000)

    fun encode(m: SpeedMsg): Pair<Int, ByteArray> = when (m) {
        is SpeedMsg.Request -> REQUEST to byteArrayOf(VERSION.toByte(), m.id.toByte(), lo(m.speed), hi(m.speed))
        is SpeedMsg.Answer -> ANSWER to byteArrayOf(VERSION.toByte(), m.id.toByte(), if (m.accepted) 1 else 0)
        is SpeedMsg.Slowed -> SLOWED to byteArrayOf(VERSION.toByte(), if (m.on) 1 else 0)
        is SpeedMsg.State -> STATE to byteArrayOf(VERSION.toByte(), lo(m.speed), hi(m.speed))
    }

    fun decode(type: Int, payload: ByteArray): SpeedMsg? {
        val expected = when (type) {
            REQUEST -> 4
            ANSWER -> 3
            SLOWED -> 2
            STATE -> 3
            else -> return null
        }
        if (payload.size != expected || u8(payload, 0) != VERSION) return null
        return when (type) {
            REQUEST -> speed(payload, 2)?.let { SpeedMsg.Request(u8(payload, 1), it) }
            ANSWER -> flag(payload, 2)?.let { SpeedMsg.Answer(u8(payload, 1), it) }
            SLOWED -> flag(payload, 1)?.let { SpeedMsg.Slowed(it) }
            else -> speed(payload, 1)?.let { SpeedMsg.State(it) }
        }
    }

    private fun lo(v: Int) = (v and 0xFF).toByte()
    private fun hi(v: Int) = ((v shr 8) and 0xFF).toByte()
    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun flag(b: ByteArray, i: Int): Boolean? = when (u8(b, i)) { 0 -> false; 1 -> true; else -> null }
    private fun speed(b: ByteArray, i: Int): Int? = (u8(b, i) or (u8(b, i + 1) shl 8)).takeIf { it in SPEEDS }
}
