package at.oe1cko.nextcwtrainer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The adaptive straight-key decoder (port of MorseDecoder.cpp, V9.0) with a
 * hand-fed clock. From 20 WPM: dit average 60 ms, dah average 180 ms, so exact
 * 60/180 ms keying leaves the averages where they are.
 */
class StraightKeyDecoderTest {

    private class Rig(startWpm: Int = 20) {
        val d = StraightKeyDecoder().also { it.reset(startWpm) }
        var t = 1_000L
        val out = StringBuilder()

        fun down(ms: Long) {
            d.keyDown(t)
            t += ms
            d.keyUp(t)?.let { out.append(it) }
        }

        /** Key up for [ms], ticking every millisecond. */
        fun up(ms: Long) {
            repeat(ms.toInt()) {
                t += 1
                d.tick(t)?.let { out.append(it) }
            }
        }

        fun key(pattern: String, dit: Long, dah: Long = dit * 3) {
            for ((i, c) in pattern.withIndex()) {
                if (i > 0) up(dit)
                down(if (c == '.') dit else dah)
            }
        }
    }

    @Test fun ditAndDahAreToldApart() {
        val r = Rig()
        r.key(".-", 60)
        assertEquals("·—", r.out.toString())
    }

    @Test fun characterEndsAfter2Point2Dits() {
        val r = Rig()
        r.down(60)
        r.up(132)            // 2.2 x 60
        assertEquals("·", r.out.toString())
        r.up(1)
        assertEquals("· ", r.out.toString())
    }

    @Test fun wordEndsOnceAfter5Dits() {
        val r = Rig()
        r.down(60)
        r.up(300)
        assertEquals("· ", r.out.toString())
        r.up(1)
        assertEquals("·   ", r.out.toString())   // symbol, " ", "  "
        r.up(2000)
        assertEquals("·   ", r.out.toString())
    }

    @Test fun echoWordGapReplacesThe5Dits() {
        val r = Rig()
        r.d.echoWordGapDits = 8
        r.down(60)
        r.up(480)
        assertEquals("· ", r.out.toString())
        r.up(1)
        assertEquals("·   ", r.out.toString())
    }

    @Test fun above30WpmTheEchoWordGapIsIgnored() {
        val r = Rig(35)      // dit 34 ms, word gap 5.5 dits = 187 ms
        r.d.echoWordGapDits = 12
        r.down(34)
        r.up(188)
        assertEquals("·   ", r.out.toString())
    }

    @Test fun veryShortAndVeryLongPressesAreIgnored() {
        val r = Rig()
        r.down(30)           // not over half a dit
        r.up(1000)
        r.down(450)          // not under 2.5 dahs
        r.up(1000)
        assertEquals("", r.out.toString())
    }

    @Test fun adaptsToASlowerFist() {
        val r = Rig(20)
        repeat(12) { r.key("-.-.", 100); r.up(300) }
        assertTrue("wpm ${r.d.wpm}", r.d.wpm in 11..13)
        r.out.clear()
        r.key("-.-.", 100)
        assertEquals("—·—·", r.out.toString())
    }

    @Test fun adaptsToAFasterFist() {
        val r = Rig(20)
        repeat(12) { r.key(".-.-", 40); r.up(120) }
        assertTrue("wpm ${r.d.wpm}", r.d.wpm in 27..31)
        r.out.clear()
        r.key(".-.-", 40)
        assertEquals("·—·—", r.out.toString())
    }

    @Test fun softResetKeepsTheSpeedAndDropsTheOpenCharacter() {
        val r = Rig(20)
        repeat(12) { r.key("-.-.", 100); r.up(300) }
        val learnt = r.d.wpm
        r.down(100)
        r.d.softReset()
        r.out.clear()
        r.up(2000)
        assertEquals("", r.out.toString())
        assertEquals(learnt, r.d.wpm)
    }

    @Test fun resetRestartsFromTheGivenSpeedWithinLimits() {
        val d = StraightKeyDecoder()
        d.reset(25); assertEquals(25, d.wpm)
        d.reset(1); assertEquals(5, d.wpm)
        d.reset(99); assertEquals(60, d.wpm)
    }

    @Test fun keyUpWithoutKeyDownDoesNothing() {
        assertNull(StraightKeyDecoder().keyUp(1_000))
    }

    @Test fun repeatedKeyDownKeepsTheFirstStart() {
        val d = StraightKeyDecoder().also { it.reset(20) }
        d.keyDown(1_000)
        d.keyDown(1_150)
        assertEquals("—", d.keyUp(1_180))
    }
}
