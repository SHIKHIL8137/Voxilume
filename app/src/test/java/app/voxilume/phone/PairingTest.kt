package app.voxilume.phone

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher

@OptIn(ExperimentalStdlibApi::class)
class PairingTest {
    @Test fun `same key as Google's adb in a recorded pairing`() {
        val phone = Spake2(
            ("313233343536b1143c7b5f4a93726eecf21633158fe69ba46f8336d5fbadd1c45a3cd0e3edfcff612f89565065d32ee1" +
                "c02e1ead4299cd558236d1c6553b6f2571c07f949fd0").hexToByteArray(),
            client = false,
            random = ("5d5fcd0e7fe78f339a9935a82d39dc3fddf6cb7c370cd056e74d7168f28968c3" +
                "6fe9510e6a6de79a5a77f71c6b85c3a06bec16729c5919a24923b860338173e5").hexToByteArray(),
        )
        assertEquals("952644a5bdede32437453d8201df67f255bfab26b0d3beb4fe2bd40da80402dd", phone.message.toHexString())
        assertEquals(
            "6b2d7ebd4892a08444a3199e5d80af296e48d6290adcc2021e521e541d6d566f5ed14f79223ccd92d12c1e6f158f64e3f3fb1836933fdf2c834d93962b5daf86",
            phone.key("03ad7f6c0e571fea7f41693196c80f01208c10ac0973704e67f04f1a226653f3".hexToByteArray()).toHexString(),
        )
    }

    @Test fun `both sides agree only with the same code`() {
        fun keys(ours: String, theirs: String): Pair<ByteArray, ByteArray> {
            val us = Spake2(ours.toByteArray())
            val phone = Spake2(theirs.toByteArray(), client = false)
            return pairingKey(us.key(phone.message)) to pairingKey(phone.key(us.message))
        }
        val (a, b) = keys("123456", "123456")
        assertArrayEquals(a, b)
        assertEquals("hello", String(crypt(Cipher.DECRYPT_MODE, b, crypt(Cipher.ENCRYPT_MODE, a, "hello".toByteArray()))))

        val (c, d) = keys("123456", "123457")
        assertFalse(c.contentEquals(d))
        assertThrows(AEADBadTagException::class.java) { crypt(Cipher.DECRYPT_MODE, d, crypt(Cipher.ENCRYPT_MODE, c, "hello".toByteArray())) }
    }

    @Test fun `a message that is no point on the curve is refused`() {
        val us = Spake2("123456".toByteArray())
        assertThrows(IllegalArgumentException::class.java) { us.key(ByteArray(32).also { it[0] = 2 }) }
        assertThrows(IllegalArgumentException::class.java) { us.key(ByteArray(31)) }
    }

    @Test fun `our public key has the form that the phone stores`() {
        val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public as RSAPublicKey
        val out = ByteBuffer.wrap(adbKey(key)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(524, out.capacity())
        assertEquals(64, out.getInt(0))
        assertEquals(-1, key.modulus.toInt() * out.getInt(4)) // what the second number is for
        val modulus = ByteArray(256).also { out.get(8, it) }
        assertEquals(key.modulus, BigInteger(1, modulus.reversedArray()))
        assertEquals(65537, out.getInt(520))
    }
}
