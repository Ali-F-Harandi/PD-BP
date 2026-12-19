package com.pokedaisy.app.diag

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AnrRecordTest {
    private val trace = """
----- pid 4321 at 2026-12-11 18:52:57 -----
Cmd line: com.pokedaisy.app
${(1..120).joinToString("\n") { "Memory statistic $it" }}
DALVIK THREADS (3):
"Signal Catcher" daemon prio=10 tid=2 Runnable
  | group="system" sCount=0
  at nothing

"main" prio=5 tid=1 Blocked
  | group="main" sCount=1 ucsCount=0 flags=1
  | sysTid=4321 nice=-10
  at com.pokedaisy.app.Engine.stop(Engine.kt:10)
  - waiting to lock <0x0a> (a java.lang.Object) held by thread 31

"Thread-9" prio=5 tid=31 Native
  native: #00 pc 0004e0ac  /libc.so (syscall+28)
  at com.pokedaisy.app.Engine.run(Engine.kt:99)

"pokedaisy-emu" prio=5 tid=32 Native
  at com.pokedaisy.app.MgbaCore.pkRunFrame(Native method)

"OkHttp" prio=5 tid=33 Waiting
  at somewhere.else
""".trim()

    @Test
    fun keepsTheMainThreadWhoHeldItsLockAndTheGames() = assertEquals("""
  "main" prio=5 tid=1 Blocked
    at com.pokedaisy.app.Engine.stop(Engine.kt:10)
    - waiting to lock <0x0a> (a java.lang.Object) held by thread 31
  "Thread-9" prio=5 tid=31 Native
    native: #00 pc 0004e0ac  /libc.so (syscall+28)
    at com.pokedaisy.app.Engine.run(Engine.kt:99)
  "pokedaisy-emu" prio=5 tid=32 Native
    at com.pokedaisy.app.MgbaCore.pkRunFrame(Native method)
""".trim('\n'), AnrRecord.summary(trace.lineSequence()))

    @Test
    fun aRecordWithNoMainThreadSaysNothing() = assertNull(AnrRecord.summary(sequenceOf("Subject: Input dispatching timed out")))
}
