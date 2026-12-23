package it.mereu.tempofamiglia.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Gestione sicura del PIN genitore: hash salato PBKDF2WithHmacSHA256.
 * Il PIN in chiaro non viene mai salvato né scritto nei log.
 */
object PinCrypto {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val SALT_BYTES = 16
    private const val KEY_LENGTH_BITS = 256

    data class PinHash(val saltBase64: String, val hashBase64: String) {
        fun serialize(): String = "$ITERATIONS:$saltBase64:$hashBase64"

        companion object {
            fun parse(raw: String?): Pair<Int, PinHash>? {
                if (raw.isNullOrBlank()) return null
                val parts = raw.split(":")
                if (parts.size != 3) return null
                val iterations = parts[0].toIntOrNull() ?: return null
                if (iterations < 10_000) return null
                return iterations to PinHash(parts[1], parts[2])
            }
        }
    }

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in 4..6 && pin.all { it.isDigit() }

    fun hashPin(pin: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val derived = derive(pin, salt, ITERATIONS)
        val encoder = Base64.getEncoder()
        return PinHash(encoder.encodeToString(salt), encoder.encodeToString(derived)).serialize()
    }

    fun verifyPin(pin: String, serializedHash: String?): Boolean {
        val parsed = PinHash.parse(serializedHash) ?: return false
        val (iterations, pinHash) = parsed
        return try {
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(pinHash.saltBase64)
            val expected = decoder.decode(pinHash.hashBase64)
            val actual = derive(pin, salt, iterations)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Throwable) {
            false
        }
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
