package com.example.crypto

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object NoteCrypto {

    private const val ITERATIONS = 100000
    private const val KEY_LENGTH = 256
    private const val GCM_TAG_LENGTH = 128
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12

    fun isEncrypted(content: String): Boolean {
        val trimmed = content.trim()
        return trimmed.startsWith("ENC:v1:") || trimmed.startsWith("ENC:v2:") ||
                trimmed.contains("data-enc=\"ENC:v") || trimmed.contains("<!-- ENC:v")
    }

    fun extractEncryptedString(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("ENC:v1:") || trimmed.startsWith("ENC:v2:")) {
            return trimmed
        }
        val commentRegex = Regex("""<!--\s*(ENC:v[12]:[A-Za-z0-9+/=:]+)\s*-->""")
        commentRegex.find(raw)?.let { return it.groupValues[1] }

        val dataEncRegex = Regex("""data-enc=["'](ENC:v[12]:[A-Za-z0-9+/=:]+)["']""")
        dataEncRegex.find(raw)?.let { return it.groupValues[1] }

        return null
    }

    fun encrypt(plainText: String, password: CharArray): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LENGTH)
        random.nextBytes(salt)

        val iv = ByteArray(IV_LENGTH)
        random.nextBytes(iv)

        val keySpec = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val secretKeyBytes = try {
            factory.generateSecret(keySpec).encoded
        } finally {
            keySpec.clearPassword()
        }
        val secretKey = SecretKeySpec(secretKeyBytes, "AES")

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)

        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

        val saltB64 = encodeB64(salt)
        val ivB64 = encodeB64(iv)
        val cipherB64 = encodeB64(cipherBytes)

        return "ENC:v1:$saltB64:$ivB64:$cipherB64"
    }

    fun encryptV2(plainText: String, password: CharArray): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LENGTH)
        random.nextBytes(salt)

        val iv = ByteArray(IV_LENGTH)
        random.nextBytes(iv)

        val plainBytes = plainText.toByteArray(Charsets.UTF_8)
        val keyBytes = deriveV2Key(password, salt)
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(keyBytes)
            md.update(plainBytes)
            val chk = md.digest().copyOfRange(0, 8)
            val cipher = xorCtr(plainBytes, keyBytes, iv)
            val saltB64 = encodeB64(salt)
            val ivB64 = encodeB64(iv)
            val chkB64 = encodeB64(chk)
            val cipherB64 = encodeB64(cipher)
            "ENC:v2:$saltB64:$ivB64:$chkB64:$cipherB64"
        } finally {
            keyBytes.fill(0)
        }
    }

    fun decrypt(encryptedString: String, password: CharArray): Result<String> {
        return try {
            val encPayload = extractEncryptedString(encryptedString)
                ?: return Result.failure(IllegalArgumentException("No se encontró carga cifrada válida"))

            val parts = encPayload.split(":")
            when {
                encPayload.startsWith("ENC:v1:") -> {
                    if (parts.size < 5) {
                        return Result.failure(IllegalArgumentException("Formato de carga cifrada v1 inválido"))
                    }
                    val salt = decodeB64(parts[2])
                    val iv = decodeB64(parts[3])
                    val cipherBytes = decodeB64(parts[4])

                    val keySpec = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH)
                    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    val secretKeyBytes = try {
                        factory.generateSecret(keySpec).encoded
                    } finally {
                        keySpec.clearPassword()
                    }
                    val secretKey = SecretKeySpec(secretKeyBytes, "AES")

                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
                    cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

                    val decryptedBytes = cipher.doFinal(cipherBytes)
                    Result.success(String(decryptedBytes, Charsets.UTF_8))
                }

                encPayload.startsWith("ENC:v2:") -> {
                    if (parts.size < 6) {
                        return Result.failure(IllegalArgumentException("Formato de carga cifrada v2 inválido"))
                    }
                    val salt = decodeB64(parts[2])
                    val iv = decodeB64(parts[3])
                    val chkExpected = decodeB64(parts[4])
                    val cipherBytes = decodeB64(parts[5])

                    val keyBytes = deriveV2Key(password, salt)
                    try {
                        val plainBytes = xorCtr(cipherBytes, keyBytes, iv)
                        val md = MessageDigest.getInstance("SHA-256")
                        md.update(keyBytes)
                        md.update(plainBytes)
                        val chkActual = md.digest().copyOfRange(0, 8)
                        if (!MessageDigest.isEqual(chkExpected, chkActual)) {
                            return Result.failure(Exception("Contraseña incorrecta o error de descifrado"))
                        }
                        Result.success(String(plainBytes, Charsets.UTF_8))
                    } finally {
                        keyBytes.fill(0)
                    }
                }

                else -> {
                    Result.failure(UnsupportedOperationException("Versión de cifrado no soportada"))
                }
            }
        } catch (e: Exception) {
            Result.failure(Exception("Contraseña incorrecta o error de descifrado"))
        }
    }

    private fun encodeB64(bytes: ByteArray): String {
        return try {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: RuntimeException) {
            pureEncodeBase64(bytes)
        }
    }

    private fun decodeB64(encoded: String): ByteArray {
        return try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (_: RuntimeException) {
            pureDecodeBase64(encoded)
        }
    }

    private fun pureEncodeBase64(data: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            out.append(alphabet[b0 ushr 2])
            out.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            out.append(if (hasB1) alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            out.append(if (hasB2) alphabet[b2 and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    private fun pureDecodeBase64(input: String): ByteArray {
        val clean = input.replace(Regex("""\s+"""), "")
        if (clean.isEmpty()) return ByteArray(0)
        val padding = clean.count { it == '=' }
        val out = ByteArray((clean.length * 3) / 4 - padding)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = base64Val(clean[i])
            val c1 = base64Val(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') 0 else base64Val(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') 0 else base64Val(clean[i + 3])
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIdx < out.size) out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (clean[i + 2] != '=' && outIdx < out.size) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (clean[i + 3] != '=' && outIdx < out.size) out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }

    private fun base64Val(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> 0
    }

    private fun deriveV2Key(password: CharArray, salt: ByteArray): ByteArray {
        val passString = password.concatToString()
        val passBytes = passString.toByteArray(Charsets.UTF_8)
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(passBytes)
            md.update(salt)
            md.digest()
        } finally {
            passBytes.fill(0)
        }
    }

    private fun xorCtr(input: ByteArray, keyBytes: ByteArray, iv: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        val md = MessageDigest.getInstance("SHA-256")
        val blockInput = ByteArray(keyBytes.size + iv.size + 4)
        System.arraycopy(keyBytes, 0, blockInput, 0, keyBytes.size)
        System.arraycopy(iv, 0, blockInput, keyBytes.size, iv.size)

        var counter = 0
        var offset = 0
        while (offset < input.size) {
            val idx = keyBytes.size + iv.size
            blockInput[idx] = ((counter ushr 24) and 0xff).toByte()
            blockInput[idx + 1] = ((counter ushr 16) and 0xff).toByte()
            blockInput[idx + 2] = ((counter ushr 8) and 0xff).toByte()
            blockInput[idx + 3] = (counter and 0xff).toByte()
            counter++

            md.reset()
            val keystream = md.digest(blockInput)
            val limit = minOf(32, input.size - offset)
            for (j in 0 until limit) {
                out[offset + j] = (input[offset + j].toInt() xor keystream[j].toInt()).toByte()
            }
            offset += 32
        }
        return out
    }
}
