package app.voxilume.phone

import android.annotation.SuppressLint
import android.net.ssl.SSLSockets
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.math.BigInteger
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.security.GeneralSecurityException
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/** The phone does not know our key (any more): it has to be paired again. */
internal class NotPaired(cause: Throwable) : IOException("not paired", cause)

/** The code was wrong, or it was no longer on the screen. */
internal class WrongCode(cause: Throwable) : IOException("wrong code", cause)

private const val WAIT_MS = 10_000
private const val MAX_PACKET = 1 shl 16

/**
 * Talks to the phone's own debugging service, from inside the phone and only there: this is the one place in Voxilume that opens a
 * connection, and it goes to [here]. The protocol is the one of a computer that runs "adb pair" and "adb shell".
 */
internal class Adb(private val key: PrivateKey, private val certificate: X509Certificate) {
    private val here: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

    /** Makes the phone trust our key. [port] and [code] are those of the "Pair device with pairing code" window. */
    fun pair(port: Int, code: String) = connect(port).use { socket ->
        val tls = secure(socket, port)
        val input = DataInputStream(tls.inputStream)
        fun send(type: Int, data: ByteArray) =
            tls.outputStream.write(ByteBuffer.allocate(6 + data.size).put(1).put(type.toByte()).putInt(data.size).put(data).array())
        fun receive(type: Int): ByteArray {
            val version = input.readByte().toInt()
            val got = input.readByte().toInt()
            val size = input.readInt()
            if (version != 1 || got != type || size !in 1..MAX_PACKET) throw IOException("unexpected pairing answer: $version $got $size")
            return ByteArray(size).also(input::readFully)
        }

        val spake = Spake2(code.toByteArray() + SSLSockets.exportKeyingMaterial(tls, "adb-label\u0000", null, 64)!!)
        send(0, spake.message)
        val secret = pairingKey(spake.key(receive(0)))
        val us = ByteArray(8192) // the first byte, 0, says that a public key follows
        (Base64.getEncoder().encodeToString(adbKey(certificate.publicKey as RSAPublicKey)) + " Voxilume").toByteArray().copyInto(us, 1)
        try {
            send(1, crypt(Cipher.ENCRYPT_MODE, secret, us))
            crypt(Cipher.DECRYPT_MODE, secret, receive(1))
        } catch (e: IOException) { // with a wrong code the phone hangs up
            throw WrongCode(e)
        } catch (e: GeneralSecurityException) {
            throw WrongCode(e)
        }
        Unit
    }

    /** Runs [command] with the rights of the ADB shell and returns what it prints. */
    fun run(port: Int, command: String): String = connect(port).use { socket ->
        socket.send(CNXN, 0x01000000, 4096, "host::")
        if (socket.receive().command != STLS) throw IOException("no wireless debugging here")
        socket.send(STLS, 0x01000000, 0)
        val tls = secure(socket, port)
        try {
            if (tls.receive().command != CNXN) throw IOException("the phone refused the connection")
        } catch (e: SSLException) {
            throw NotPaired(e)
        } catch (e: EOFException) {
            throw NotPaired(e)
        }
        tls.send(OPEN, 1, 0, "exec:$command")
        val said = StringBuilder()
        while (true) {
            val message = tls.receive()
            when (message.command) {
                WRTE -> {
                    said.append(String(message.data))
                    tls.send(OKAY, 1, message.from)
                }
                CLSE -> break
            }
        }
        said.toString()
    }

    private fun connect(port: Int) = Socket().apply {
        soTimeout = WAIT_MS
        connect(InetSocketAddress(here, port), WAIT_MS)
        tcpNoDelay = true
    }

    private fun secure(socket: Socket, port: Int): SSLSocket {
        val context = SSLContext.getInstance("TLSv1.3")
        context.init(arrayOf(Ours()), arrayOf(Anyone), null)
        return (context.socketFactory.createSocket(socket, here.hostAddress, port, true) as SSLSocket).apply { startHandshake() }
    }

    /** The phone asks for a certificate and then only looks at the key in it. */
    private inner class Ours : X509ExtendedKeyManager() {
        override fun chooseClientAlias(types: Array<String>?, issuers: Array<Principal>?, socket: Socket?) = "ours"
        override fun getClientAliases(type: String?, issuers: Array<Principal>?) = arrayOf("ours")
        override fun getCertificateChain(alias: String?) = arrayOf(certificate)
        override fun getPrivateKey(alias: String?) = key
        override fun getServerAliases(type: String?, issuers: Array<Principal>?): Array<String>? = null
        override fun chooseServerAlias(type: String?, issuers: Array<Principal>?, socket: Socket?): String? = null
    }

    /**
     * The phone's certificate is made up on the spot, so there is nothing to compare it with. Another app in its place would learn nothing:
     * we send no secret, the pairing proves the code to both sides, and an engine is only accepted from the shell itself.
     */
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private object Anyone : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>?, type: String?) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>?, type: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private class Message(val command: Int, val from: Int, val data: ByteArray)

    private fun Socket.send(command: Int, first: Int, second: Int, text: String? = null) {
        val data = text?.let { (it + "\u0000").toByteArray() } ?: ByteArray(0)
        outputStream.write(
            ByteBuffer.allocate(24 + data.size).order(LITTLE_ENDIAN).putInt(command).putInt(first).putInt(second)
                .putInt(data.size).putInt(data.sumOf { it.toInt() and 0xff }).putInt(command.inv()).put(data).array(),
        )
    }

    private fun Socket.receive(): Message {
        val input = DataInputStream(inputStream)
        val head = ByteBuffer.wrap(ByteArray(24).also(input::readFully)).order(LITTLE_ENDIAN)
        val size = head.getInt(12)
        if (size !in 0..MAX_PACKET || head.getInt(20) != head.getInt(0).inv()) throw IOException("not a debugging service")
        return Message(head.getInt(0), head.getInt(4), ByteArray(size).also(input::readFully))
    }

    private companion object {
        const val CNXN = 0x4e584e43
        const val STLS = 0x534c5453
        const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f
        const val WRTE = 0x45545257
        const val CLSE = 0x45534c43
    }
}

/** HKDF with SHA-256, one block of it. */
internal fun pairingKey(shared: ByteArray): ByteArray {
    fun mac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, algorithm)); doFinal(data) }
    return mac(mac(ByteArray(32), shared), "adb pairing_auth aes-128-gcm key".toByteArray() + 1).copyOf(16)
}

/** Each side uses a key once per direction, so the counter in the nonce stays 0. */
internal fun crypt(mode: Int, key: ByteArray, data: ByteArray): ByteArray =
    Cipher.getInstance("AES/GCM/NoPadding").run { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, ByteArray(12))); doFinal(data) }

/** A public key the way Android's debugging stores it: with the numbers that make its arithmetic faster. */
internal fun adbKey(key: RSAPublicKey): ByteArray {
    val word = BigInteger.ONE.shiftLeft(32)
    return ByteBuffer.allocate(524).order(LITTLE_ENDIAN).putInt(64).putInt((word - key.modulus.modInverse(word)).toInt())
        .put(key.modulus.littleEndian(256)).put(BigInteger.ONE.shiftLeft(4096).mod(key.modulus).littleEndian(256))
        .putInt(key.publicExponent.toInt()).array()
}
