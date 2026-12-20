package com.example.firebase

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val ciphertextBase64: String,
    val ivBase64: String,
    val keyFingerprint: String
)

/**
 * Client-side AES-256-GCM encryption helper for the private DMXplay Encrypted Support Inbox.
 * Per-thread symmetric keys are wrapped with an Android Keystore master key at rest and
 * never uploaded to Firestore. Only the short SHA-256 fingerprint is stored in Firestore.
 */
object E2eeCrypto {
    private const val PREFS_NAME = "dmxplay_e2ee_keystore_prefs"
    private const val MASTER_KEY_ALIAS = "dmxplay_e2ee_master_key_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    const val WHATSAPP_BUSINESS_NUMBER = "256707756855"
    const val OFFICIAL_WEBSITE_URL = "https://www.dmxplay.site"

    private val random = SecureRandom()

    private fun getOrCreateMasterKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    MASTER_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    fun generateThreadKey(): ByteArray {
        val bytes = ByteArray(32) // 256-bit AES key
        random.nextBytes(bytes)
        return bytes
    }

    fun keyToBase64(keyBytes: ByteArray): String =
        Base64.encodeToString(keyBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun keyFromBase64(encoded: String): ByteArray? = try {
        val cleaned = encoded.trim()
        val decoded = Base64.decode(cleaned, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        if (decoded.size == 32) decoded else null
    } catch (_: Exception) {
        null
    }

    fun fingerprint(keyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    fun saveThreadKey(context: Context, threadId: String, keyBytes: ByteArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val master = getOrCreateMasterKey()
        if (master != null) {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, master)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(keyBytes)
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val ctB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            prefs.edit().putString("key_$threadId", "enc:$ivB64:$ctB64").apply()
        } else {
            prefs.edit().putString("key_$threadId", "raw:${keyToBase64(keyBytes)}").apply()
        }
    }

    fun loadThreadKey(context: Context, threadId: String): ByteArray? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString("key_$threadId", null) ?: return null
        return try {
            when {
                stored.startsWith("enc:") -> {
                    val parts = stored.split(":")
                    if (parts.size != 3) return null
                    val master = getOrCreateMasterKey() ?: return null
                    val iv = Base64.decode(parts[1], Base64.NO_WRAP)
                    val ct = Base64.decode(parts[2], Base64.NO_WRAP)
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, master, GCMParameterSpec(GCM_TAG_BITS, iv))
                    cipher.doFinal(ct)
                }
                stored.startsWith("raw:") -> keyFromBase64(stored.removePrefix("raw:"))
                else -> keyFromBase64(stored)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun encrypt(plaintext: String, keyBytes: ByteArray): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES)
        random.nextBytes(iv)
        val secretKey = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ciphertextBase64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            keyFingerprint = fingerprint(keyBytes)
        )
    }

    fun decrypt(ciphertextBase64: String, ivBase64: String, keyBytes: ByteArray): String? {
        return try {
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val ct = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val secretKey = SecretKeySpec(keyBytes, "AES")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun buildEncryptedReplyLink(threadId: String, keyBytes: ByteArray): String {
        val k = keyToBase64(keyBytes)
        return "$OFFICIAL_WEBSITE_URL/inbox#t=$threadId&k=$k"
    }

    fun buildWhatsAppSupportUrl(
        subject: String,
        threadId: String? = null,
        keyBytes: ByteArray? = null,
        messagePreview: String = ""
    ): String {
        val body = buildString {
            append("Hello DMXplay Support,\n")
            append("Topic: $subject\n")
            if (messagePreview.isNotBlank()) {
                append("Message: $messagePreview\n")
            }
            if (!threadId.isNullOrBlank() && keyBytes != null) {
                append("\nPrivate E2EE Reply Link:\n")
                append(buildEncryptedReplyLink(threadId, keyBytes))
                append("\nKey ID: ${fingerprint(keyBytes)}")
            }
        }
        return "https://wa.me/$WHATSAPP_BUSINESS_NUMBER?text=${Uri.encode(body)}"
    }

    fun parseThreadKeyFromLink(linkOrKey: String): Pair<String?, ByteArray>? {
        val trimmed = linkOrKey.trim()
        if (trimmed.contains("#")) {
            val fragment = trimmed.substringAfter("#")
            val params = fragment.split("&").mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx > 0) part.substring(0, idx) to part.substring(idx + 1) else null
            }.toMap()
            val threadId = params["t"]?.takeIf { it.isNotBlank() }
            val key = params["k"]?.let { keyFromBase64(it) } ?: return null
            return threadId to key
        }
        val key = keyFromBase64(trimmed) ?: return null
        return null to key
    }
}
