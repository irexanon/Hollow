package com.hollow.app.isolation.util

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PBKDF2-HMAC-SHA256 password/PIN hashing and constant-time verification helper.
 * Format: pbkdf2_sha256$<iterations>$<base64Salt>$<base64Digest>
 */
object PinSecurityHelper {

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PREFIX = "pbkdf2_sha256$"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun isHashedPin(stored: String): Boolean {
        return stored.startsWith(PREFIX)
    }

    fun hashPin(pin: String): String {
        val clean = pin.trim()
        require(clean.isNotEmpty()) { "PIN cannot be empty" }
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val digest = pbkdf2(clean.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val encoder = Base64.getEncoder()
        return "$PREFIX$ITERATIONS$${encoder.encodeToString(salt)}$${encoder.encodeToString(digest)}"
    }

    fun verifyPin(candidate: String, stored: String): Boolean {
        val cleanCandidate = candidate.trim()
        if (cleanCandidate.isEmpty() || stored.isBlank()) return false

        if (!isHashedPin(stored)) {
            return MessageDigest.isEqual(
                cleanCandidate.toByteArray(StandardCharsets.UTF_8),
                stored.toByteArray(StandardCharsets.UTF_8)
            )
        }

        val parts = stored.split("$")
        if (parts.size != 4 || parts[0] != "pbkdf2_sha256") return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 10_000..1_000_000 } ?: return false
        val decoder = Base64.getDecoder()
        val salt = try {
            decoder.decode(parts[2])
        } catch (_: IllegalArgumentException) {
            return false
        }
        val expectedDigest = try {
            decoder.decode(parts[3])
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (salt.isEmpty() || expectedDigest.isEmpty()) return false

        val candidateDigest = pbkdf2(cleanCandidate.toCharArray(), salt, iterations, expectedDigest.size * 8)
        return MessageDigest.isEqual(candidateDigest, expectedDigest)
    }

    private fun pbkdf2(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBits: Int
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyLengthBits)
        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
