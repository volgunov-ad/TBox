package vad.dashing.tbox

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.adb.AdbAuthKeys
import java.math.BigInteger
import java.nio.file.Files
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

class AdbPubkeyFormatTest {

    private val keyPair = AdbAuthKeys.generateKeyPair()
    private val modulus: BigInteger
    private val exponent: BigInteger
    private val two32 = BigInteger.ONE.shiftLeft(32)

    init {
        val pair = AdbAuthKeys.modulusAndExponent(keyPair.public)
        modulus = pair.first
        exponent = pair.second
    }

    @Test
    fun androidPublicKey_layout() {
        val out = AdbAuthKeys.androidPublicKey(modulus, exponent)
        assertEquals(AdbAuthKeys.ENCODED_SIZE, out.size)
        assertEquals(524, out.size)

        val lenField = (out[0].toInt() and 0xFF) or
            ((out[1].toInt() and 0xFF) shl 8) or
            ((out[2].toInt() and 0xFF) shl 16) or
            ((out[3].toInt() and 0xFF) shl 24)
        assertEquals(64, lenField)

        assertEquals(2048, modulus.bitLength())

        val n0inv = littleEndianUnsigned(out.copyOfRange(4, 8))
        val n0 = modulus.mod(two32)
        assertEquals(two32.subtract(BigInteger.ONE), n0.multiply(n0inv).mod(two32))

        assertEquals(modulus, littleEndianUnsigned(out.copyOfRange(8, 264)))
        assertEquals(
            BigInteger.valueOf(2).pow(4096).mod(modulus),
            littleEndianUnsigned(out.copyOfRange(264, 520)),
        )

        assertArrayEquals(byteArrayOf(1, 0, 1, 0), out.copyOfRange(520, 524))
        assertEquals(exponent, littleEndianUnsigned(out.copyOfRange(520, 524)))
    }

    @Test
    fun androidPublicKeyPayload_format() {
        val payload = AdbAuthKeys.androidPublicKeyPayload(keyPair.public, "tbox@test")
        val text = payload.toString(Charsets.UTF_8)
        assertEquals(0, payload.last().toInt())
        assertFalse(text.dropLast(1).contains('\u0000'))
        val expectedBody = Base64.getEncoder().encodeToString(AdbAuthKeys.androidPublicKey(modulus, exponent))
        assertTrue(text.startsWith("$expectedBody tbox@test\u0000"))
        assertEquals(expectedBody.length + 1 + "tbox@test".length + 1, payload.size)

        val decoded = Base64.getDecoder().decode(text.substringBefore(" "))
        assertArrayEquals(AdbAuthKeys.androidPublicKey(modulus, exponent), decoded)
    }

    @Test
    fun signToken_rsaSha1DigestInfoWithoutHashingToken() {
        val token = ByteArray(AdbAuthKeys.TOKEN_SIZE_BYTES) { it.toByte() }
        val signature = AdbAuthKeys.signToken(keyPair.private, token)
        assertTrue(AdbAuthKeys.verifyTokenSignature(keyPair.public, token, signature))
        assertFalse(
            AdbAuthKeys.verifyTokenSignature(
                keyPair.public,
                ByteArray(AdbAuthKeys.TOKEN_SIZE_BYTES) { (it + 1).toByte() },
                signature,
            ),
        )
        assertTrue(adbdStyleVerify(token, signature))
        assertFalse(sha1WithRsaVerify(token, signature))
        assertFalse(adbdStyleVerify(MessageDigest.getInstance("SHA-1").digest(token), signature))
    }

    @Test
    fun signToken_rejectsHashedTokenSignature() {
        val token = ByteArray(AdbAuthKeys.TOKEN_SIZE_BYTES) { it.toByte() }
        val hashedSignature = Signature.getInstance("SHA1withRSA").run {
            initSign(keyPair.private)
            update(token)
            sign()
        }
        assertFalse(AdbAuthKeys.verifyTokenSignature(keyPair.public, token, hashedSignature))
        assertFalse(adbdStyleVerify(token, hashedSignature))
    }

    @Test
    fun loadOrCreate_generatesPersistsAndReloads() {
        val dir = Files.createTempDirectory("adbkeys").toFile()
        val first = AdbAuthKeys.loadOrCreate(dir)
        val second = AdbAuthKeys.loadOrCreate(dir)
        assertEquals(
            AdbAuthKeys.modulusAndExponent(first.public).first,
            AdbAuthKeys.modulusAndExponent(second.public).first,
        )
        assertTrue(dir.resolve("adb_key").isFile)
        assertTrue(dir.resolve("adb_key.pub").isFile)
    }

    @Test
    fun loadOrCreate_regeneratesOnCorruptFiles() {
        val dir = Files.createTempDirectory("adbkeys_bad").toFile()
        val first = AdbAuthKeys.loadOrCreate(dir)
        dir.resolve("adb_key").writeText("not base64 !!!")
        val second = AdbAuthKeys.loadOrCreate(dir)
        assertNotEquals(
            AdbAuthKeys.modulusAndExponent(first.public).first,
            AdbAuthKeys.modulusAndExponent(second.public).first,
        )
        val third = AdbAuthKeys.loadOrCreate(dir)
        assertTrue(third.private.encoded.isNotEmpty())
    }

    private fun littleEndianUnsigned(bytes: ByteArray): BigInteger =
        BigInteger(1, bytes.reversedArray())

    private fun adbdStyleVerify(token: ByteArray, signatureBytes: ByteArray): Boolean {
        val digestInfo = SHA1_DIGEST_INFO_PREFIX + token
        val signature = Signature.getInstance("NONEwithRSA")
        signature.initVerify(keyPair.public)
        signature.update(digestInfo)
        return signature.verify(signatureBytes)
    }

    private fun sha1WithRsaVerify(token: ByteArray, signatureBytes: ByteArray): Boolean {
        val signature = Signature.getInstance("SHA1withRSA")
        signature.initVerify(keyPair.public)
        signature.update(token)
        return signature.verify(signatureBytes)
    }

    companion object {
        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )
    }
}
