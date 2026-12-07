package com.example.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupDecryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Streaming AES-256-GCM per-chunk encryption/decryption backed by PBKDF2WithHmacSHA256 (>= 600,000 iterations)
 * and a random per-backup salt. Passwords are NEVER persisted to disk.
 *
 * Binary Envelope Format:
 * - Magic: "KASCRYPT1" (9 bytes ASCII)
 * - Format version: 1 byte (0x01)
 * - PBKDF2 iterations: 4 bytes big-endian (default 600_000)
 * - Salt: 16 bytes
 * - Base IV prefix: 8 bytes (chunk IV = basePrefix[8] || chunkIndex[4])
 * - Chunk plain size: 4 bytes big-endian (default 65_536)
 * - Repeated chunks:
 *     [4 bytes ciphertextLen][1 byte isFinal (0 or 1)][ciphertextLen bytes AES-256-GCM(chunk, AAD)]
 *   terminated by a chunk with isFinal == 1.
 */
object KasCryptoStream {

    private val MAGIC_BYTES = "KASCRYPT1".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION: Byte = 1
    const val DEFAULT_ITERATIONS = 600_000
    const val SALT_LEN = 16
    private const val IV_PREFIX_LEN = 8
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val DEFAULT_CHUNK_SIZE = 64 * 1024

    fun isEncryptedBytes(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC_BYTES.size) return false
        for (i in MAGIC_BYTES.indices) {
            if (bytes[i] != MAGIC_BYTES[i]) return false
        }
        return true
    }

    fun encryptBytes(
        plainBytes: ByteArray,
        password: String,
        iterations: Int = DEFAULT_ITERATIONS
    ): ByteArray {
        val out = ByteArrayOutputStream(plainBytes.size + 256)
        encryptStream(
            input = ByteArrayInputStream(plainBytes),
            output = out,
            password = password,
            iterations = iterations
        )
        return out.toByteArray()
    }

    fun decryptBytes(
        encryptedBytes: ByteArray,
        password: String
    ): ByteArray {
        val out = ByteArrayOutputStream(encryptedBytes.size)
        decryptStream(
            input = ByteArrayInputStream(encryptedBytes),
            output = out,
            password = password
        )
        return out.toByteArray()
    }

    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        password: String,
        iterations: Int = DEFAULT_ITERATIONS,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ) {
        require(password.isNotEmpty()) { "Password enkripsi tidak boleh kosong." }
        val safeIterations = iterations.coerceAtLeast(DEFAULT_ITERATIONS)
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val ivPrefix = ByteArray(IV_PREFIX_LEN).also { rng.nextBytes(it) }

        val pwChars = password.toCharArray()
        val keySpec = try {
            deriveAes256Key(pwChars, salt, safeIterations)
        } finally {
            pwChars.fill('\u0000')
        }

        output.write(MAGIC_BYTES)
        output.write(FORMAT_VERSION.toInt())
        output.write(intToBytes(safeIterations))
        output.write(salt)
        output.write(ivPrefix)
        output.write(intToBytes(chunkSize))

        val buffer = ByteArray(chunkSize)
        var chunkIndex = 0

        // Read first block; handle empty input cleanly as 1 empty final chunk
        var currentCount = readFullyUpTo(input, buffer)
        while (true) {
            val nextBuffer = ByteArray(chunkSize)
            val nextCount = if (currentCount == chunkSize) readFullyUpTo(input, nextBuffer) else 0
            val isFinal = nextCount <= 0

            val plainSlice = if (currentCount <= 0) ByteArray(0) else buffer.copyOf(currentCount)
            val iv = buildChunkIv(ivPrefix, chunkIndex)
            val aad = buildChunkAad(chunkIndex, isFinal)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            val ciphertext = cipher.doFinal(plainSlice)

            output.write(intToBytes(ciphertext.size))
            output.write(if (isFinal) 1 else 0)
            output.write(ciphertext)

            if (isFinal) break
            System.arraycopy(nextBuffer, 0, buffer, 0, nextCount)
            currentCount = nextCount
            chunkIndex++
        }
        output.flush()
    }

    fun decryptStream(
        input: InputStream,
        output: OutputStream,
        password: String
    ) {
        if (password.isEmpty()) {
            throw BackupDecryptionException("Password diperlukan untuk membuka file backup terenkripsi.")
        }

        try {
            val magic = readExactBytes(input, MAGIC_BYTES.size)
            if (!magic.contentEquals(MAGIC_BYTES)) {
                throw BackupDecryptionException("Format header file terenkripsi tidak dikenali.")
            }
            val versionByte = input.read()
            if (versionByte != FORMAT_VERSION.toInt()) {
                throw BackupDecryptionException("Versi enkripsi backup ($versionByte) tidak didukung.")
            }

            val iterations = bytesToInt(readExactBytes(input, 4))
            if (iterations < 100_000 || iterations > 10_000_000) {
                throw BackupDecryptionException("Parameter PBKDF2 pada file backup tidak valid.")
            }
            val salt = readExactBytes(input, SALT_LEN)
            val ivPrefix = readExactBytes(input, IV_PREFIX_LEN)
            val chunkSize = bytesToInt(readExactBytes(input, 4))
            if (chunkSize <= 0 || chunkSize > 8 * 1024 * 1024) {
                throw BackupDecryptionException("Ukuran chunk backup terenkripsi tidak valid.")
            }

            val pwChars = password.toCharArray()
            val keySpec = try {
                deriveAes256Key(pwChars, salt, iterations)
            } finally {
                pwChars.fill('\u0000')
            }

            var chunkIndex = 0
            while (true) {
                val lenBytes = readOptionalExactBytes(input, 4)
                    ?: throw BackupDecryptionException("File backup terpotong atau rusak (EOF sebelum blok akhir).")
                val cipherLen = bytesToInt(lenBytes)
                if (cipherLen < 16 || cipherLen > chunkSize + 1024) {
                    throw BackupDecryptionException("Ukuran blok terenkripsi tidak valid.")
                }
                val isFinalInt = input.read()
                if (isFinalInt != 0 && isFinalInt != 1) {
                    throw BackupDecryptionException("Penanda akhir blok terenkripsi tidak valid.")
                }
                val isFinal = isFinalInt == 1
                val cipherBytes = readExactBytes(input, cipherLen)

                val iv = buildChunkIv(ivPrefix, chunkIndex)
                val aad = buildChunkAad(chunkIndex, isFinal)

                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(aad)
                val plain = cipher.doFinal(cipherBytes)
                output.write(plain)

                if (isFinal) {
                    // Reject trailing unauthenticated garbage
                    if (input.read() != -1) {
                        throw BackupDecryptionException("Terdapat data tambahan tidak sah setelah akhir backup.")
                    }
                    break
                }
                chunkIndex++
            }
            output.flush()
        } catch (e: BackupDecryptionException) {
            throw e
        } catch (e: Exception) {
            throw BackupDecryptionException(
                "Password salah atau file backup terenkripsi rusak.",
                e
            )
        }
    }

    internal fun deriveAes256Key(
        password: CharArray,
        salt: ByteArray,
        iterations: Int
    ): SecretKeySpec {
        val keyBytes = runCatching {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val spec = PBEKeySpec(password, salt, iterations, 256)
            factory.generateSecret(spec).encoded
        }.getOrElse {
            derivePbkdf2HmacSha256Pure(password, salt, iterations, 32)
        }
        return SecretKeySpec(keyBytes, "AES")
    }

    /**
     * Pure RFC 2898 PBKDF2-HMAC-SHA256 using JCA HmacSHA256 (available on Android API 1+),
     * ensuring identical 256-bit derived keys even on Android API 24-25 where PBKDF2WithHmacSHA256
     * is missing from SecretKeyFactory.
     */
    internal fun derivePbkdf2HmacSha256Pure(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        dkLenBytes: Int
    ): ByteArray {
        val pwBytes = String(password).toByteArray(Charsets.UTF_8)
        return try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(pwBytes, "HmacSHA256"))
            val hLen = mac.macLength
            val blocks = (dkLenBytes + hLen - 1) / hLen
            val output = ByteArray(blocks * hLen)
            val intBlock = ByteArray(4)

            for (blockIdx in 1..blocks) {
                intBlock[0] = (blockIdx ushr 24).toByte()
                intBlock[1] = (blockIdx ushr 16).toByte()
                intBlock[2] = (blockIdx ushr 8).toByte()
                intBlock[3] = blockIdx.toByte()

                mac.reset()
                mac.update(salt)
                mac.update(intBlock)
                var u = mac.doFinal()
                val t = u.copyOf()

                var iter = 1
                while (iter < iterations) {
                    mac.reset()
                    u = mac.doFinal(u)
                    for (j in t.indices) {
                        t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                    }
                    iter++
                }
                System.arraycopy(t, 0, output, (blockIdx - 1) * hLen, hLen)
            }
            output.copyOf(dkLenBytes)
        } finally {
            pwBytes.fill(0)
        }
    }

    private fun buildChunkIv(ivPrefix: ByteArray, chunkIndex: Int): ByteArray {
        val bb = ByteBuffer.allocate(GCM_IV_LEN)
        bb.put(ivPrefix)
        bb.putInt(chunkIndex)
        return bb.array()
    }

    private fun buildChunkAad(chunkIndex: Int, isFinal: Boolean): ByteArray {
        val bb = ByteBuffer.allocate(MAGIC_BYTES.size + 5)
        bb.put(MAGIC_BYTES)
        bb.putInt(chunkIndex)
        bb.put(if (isFinal) 1 else 0)
        return bb.array()
    }

    private fun intToBytes(value: Int): ByteArray {
        return ByteBuffer.allocate(4).putInt(value).array()
    }

    private fun bytesToInt(bytes: ByteArray): Int {
        return ByteBuffer.wrap(bytes).int
    }

    private fun readFullyUpTo(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var total = 0
        while (total < count) {
            val read = input.read(buf, total, count - total)
            if (read < 0) throw EOFException("Unexpected end of encrypted stream")
            total += read
        }
        return buf
    }

    private fun readOptionalExactBytes(input: InputStream, count: Int): ByteArray? {
        val first = input.read()
        if (first < 0) return null
        val buf = ByteArray(count)
        buf[0] = first.toByte()
        var total = 1
        while (total < count) {
            val read = input.read(buf, total, count - total)
            if (read < 0) throw EOFException("Unexpected end of encrypted stream")
            total += read
        }
        return buf
    }
}
