package app.voxilume.phone

import java.math.BigInteger
import java.math.BigInteger.ONE
import java.math.BigInteger.TWO
import java.math.BigInteger.ZERO
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * SPAKE2: both sides prove that they know the pairing code without sending it. Exactly as BoringSSL does it, because the phone does.
 * [client] is false only in tests. Used once per pairing with a code that is used once, so it does not have to hide how long it takes.
 */
internal class Spake2(password: ByteArray, private val client: Boolean = true, random: ByteArray = ByteArray(64).also(SecureRandom()::nextBytes)) {
    private val hash = sha512(password)
    private val secret = number(random).mod(ORDER) * EIGHT

    /** A multiple of 8 on the prime-order part of the curve. BoringSSL adds multiples of the order until the last three bits are 0. */
    private val mask = generateSequence(number(hash).mod(ORDER)) { it + ORDER }.first { it.mod(EIGHT) == ZERO }

    val message: ByteArray = (BASE * secret + (if (client) M else N) * mask).encoded()

    /** Throws when [theirs] is not a point on the curve. */
    fun key(theirs: ByteArray): ByteArray {
        val shared = (Point.decoded(theirs) + -((if (client) N else M) * mask)) * secret
        val both = if (client) listOf(message, theirs) else listOf(theirs, message)
        val parts = listOf("adb pair client\u0000".toByteArray(), "adb pair server\u0000".toByteArray()) + both + listOf(shared.encoded(), hash)
        return sha512(*parts.flatMap { listOf(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(it.size.toLong()).array(), it) }.toTypedArray())
    }

    /** On edwards25519. */
    private class Point(val x: BigInteger, val y: BigInteger) {
        operator fun plus(o: Point): Point {
            val d = D * x * o.x * y * o.y % P
            return Point((x * o.y + o.x * y) * (ONE + d).modInverse(P) % P, (y * o.y + x * o.x) * (ONE - d).modInverse(P) % P)
        }

        operator fun unaryMinus() = Point(P - x, y)

        operator fun times(n: BigInteger): Point =
            (n.bitLength() - 1 downTo 0).fold(Point(ZERO, ONE)) { sum, bit -> (sum + sum).let { if (n.testBit(bit)) it + this else it } }

        fun encoded() = (if (x.testBit(0)) y.setBit(255) else y).littleEndian(32)

        companion object {
            fun decoded(bytes: ByteArray): Point {
                require(bytes.size == 32)
                val all = number(bytes)
                val y = all.clearBit(255).mod(P)
                val square = (y * y - ONE) * (D * y * y + ONE).modInverse(P) % P
                var x = square.modPow((P + 3.big) / EIGHT, P)
                if ((x * x - square).mod(P) != ZERO) x = x * TWO.modPow((P - ONE) / 4.big, P) % P
                require((x * x - square).mod(P) == ZERO) { "not on the curve" }
                return Point(if (x.testBit(0) == all.testBit(255)) x else P - x, y)
            }
        }
    }

    private companion object {
        val Int.big: BigInteger get() = BigInteger.valueOf(toLong())
        val EIGHT = 8.big
        val P: BigInteger = TWO.pow(255) - 19.big
        val ORDER: BigInteger = TWO.pow(252) + BigInteger("27742317777372353535851937790883648493")
        val D: BigInteger = (-121665).big * 121666.big.modInverse(P) % P
        val BASE = Point.decoded(ByteArray(32) { if (it == 0) 0x58 else 0x66 })
        val M = Point.decoded(BigInteger("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e", 16).toByteArray())
        val N = Point.decoded(BigInteger("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778", 16).toByteArray())

        fun number(littleEndian: ByteArray) = BigInteger(1, littleEndian.reversedArray())
        fun sha512(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-512").run { parts.forEach(::update); digest() }
    }
}

internal fun BigInteger.littleEndian(size: Int): ByteArray = toByteArray().reversedArray().copyOf(size)
