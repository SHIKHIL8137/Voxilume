package app.voxilume.engine

import app.voxilume.voice.BLOCK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineRulesTest {
    private val app = 10500
    private val shell = 2000
    private val name = 0x5f4e5446 // IBinder.INTERFACE_TRANSACTION, asked by Shizuku before it ends us
    private val destroy = 1 + 16777114
    private val configure = 1 + 1

    @Test fun `Shizuku can ask for our name and end us, but nothing else`() {
        assertTrue(mayCall(name, shell, app, shell))
        assertTrue(mayCall(destroy, shell, app, shell))
        assertFalse(mayCall(configure, shell, app, shell))
    }

    @Test fun `only our app may use the engine`() {
        assertTrue(mayCall(configure, app, app, shell))
        for (code in listOf(configure, destroy)) assertFalse(mayCall(code, 10999, app, shell))
    }

    /** Hands out [waiting] samples, numbered from 1, in pieces of at most [piece]. */
    private fun newestOf(waiting: Int, piece: Int = 160): List<Int> {
        val block = ShortArray(160)
        var at = 0
        val filled = newest(block, ShortArray(160)) { to, start, size ->
            val n = minOf(size, piece, waiting - at)
            for (i in 0 until n) to[start + i] = (++at).toShort()
            n
        }
        assertEquals("everything old is taken out", waiting, at)
        return block.take(filled).map { it.toInt() }
    }

    @Test fun `after a stall only the newest block is kept, in order`() {
        assertEquals(emptyList<Int>(), newestOf(0))
        assertEquals((1..100).toList(), newestOf(100))
        assertEquals((1..160).toList(), newestOf(160))
        assertEquals((341..500).toList(), newestOf(500))
        assertEquals((341..500).toList(), newestOf(500, piece = 70))
    }

    @Test fun `a test recording starts and ends with the speech in it`() {
        val sound = ShortArray(500 * BLOCK) { if (it / BLOCK in 200 until 300) (if (it % 2 == 0) 4000 else -4000) else 40 }
        val spoken = trim(sound, sound.size)
        assertEquals(129 * BLOCK, spoken.size) // 10 blocks before, 19 after
        assertEquals(40, spoken[10 * BLOCK - 1].toInt())
        assertEquals(4000, spoken[10 * BLOCK].toInt())
        assertEquals(500 * BLOCK, trim(ShortArray(500 * BLOCK) { 4000 }, 500 * BLOCK).size)
        assertEquals("only the filled part counts", 100 * BLOCK, trim(ShortArray(500 * BLOCK) { 4000 }, 100 * BLOCK).size)
    }

    @Test fun `silence is no test recording`() {
        assertEquals(0, trim(ShortArray(500 * BLOCK) { 40 }, 500 * BLOCK).size)
        assertEquals(0, trim(ShortArray(500 * BLOCK), 0).size)
    }
}
