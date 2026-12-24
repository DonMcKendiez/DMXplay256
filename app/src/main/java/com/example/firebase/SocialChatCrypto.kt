package com.example.firebase

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cross-platform AES-256-GCM + optional PBKDF2-HMAC-SHA256 crypto engine shared identically
 * between the DMXplay Android app and the DMXplay web app (`crypto.subtle`).
 */
object SocialChatCrypto {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PBKDF2_ITERATIONS = 100_000
    private const val MAX_PHOTO_RAW_BYTES = 155_000
    private const val MAX_PHOTO_DIM = 640

    private val random = SecureRandom()

    fun generateKey(): ByteArray {
        val key = ByteArray(32)
        random.nextBytes(key)
        return key
    }

    fun derivePassphraseKey(passphrase: String, roomId: String): ByteArray {
        val salt = "dmxplay-chat-v1:$roomId".toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(passphrase.trim().toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun keyToBase64(keyBytes: ByteArray): String =
        Base64.encodeToString(keyBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    fun keyFromBase64(encoded: String): ByteArray? = try {
        val clean = encoded.trim()
        // Support both URL-safe unpadded and standard Base64 for cross-platform compatibility
        val decoded = try {
            Base64.decode(clean, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        } catch (_: Exception) {
            Base64.decode(clean, Base64.DEFAULT)
        }
        if (decoded.size == 32) decoded else null
    } catch (_: Exception) {
        null
    }

    fun fingerprint(keyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    fun saveRoomKey(context: Context, roomId: String, keyBytes: ByteArray) {
        E2eeCrypto.saveThreadKey(context, "chat_$roomId", keyBytes)
    }

    fun loadRoomKey(context: Context, roomId: String): ByteArray? =
        E2eeCrypto.loadThreadKey(context, "chat_$roomId")

    fun resolveRoomKey(context: Context, room: ChatRoomDoc): ByteArray? {
        loadRoomKey(context, room.id)?.let { cached ->
            if (room.keyFingerprint.isBlank() || fingerprint(cached) == room.keyFingerprint) {
                return cached
            }
        }
        if (!room.passphraseLocked && !room.autoKeyB64.isNullOrBlank()) {
            val fromDoc = keyFromBase64(room.autoKeyB64)
            if (fromDoc != null) {
                saveRoomKey(context, room.id, fromDoc)
                return fromDoc
            }
        }
        return null
    }

    fun encryptEnvelope(
        text: String,
        keyBytes: ByteArray,
        photoDataB64: String? = null,
        linkUrl: String? = null,
        linkLabel: String? = null
    ): EncryptedPayload {
        val json = JSONObject().apply {
            put("t", text)
            if (!photoDataB64.isNullOrBlank()) put("p", photoDataB64)
            if (!linkUrl.isNullOrBlank()) put("u", linkUrl)
            if (!linkLabel.isNullOrBlank()) put("l", linkLabel)
        }.toString()
        return encryptString(json, keyBytes)
    }

    fun encryptString(plaintext: String, keyBytes: ByteArray): EncryptedPayload {
        val iv = ByteArray(GCM_IV_BYTES)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ciphertextBase64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            keyFingerprint = fingerprint(keyBytes)
        )
    }

    fun decryptToMessage(doc: ChatMessageDoc, keyBytes: ByteArray?): DecryptedChatMessage {
        if (keyBytes == null) {
            return DecryptedChatMessage(
                doc = doc,
                text = "Locked message — enter room passphrase to decrypt.",
                decryptedOk = false
            )
        }
        val plain = try {
            val iv = Base64.decode(doc.iv, Base64.NO_WRAP)
            val ct = Base64.decode(doc.ciphertext, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            return DecryptedChatMessage(
                doc = doc,
                text = "Encrypted with a different key.",
                decryptedOk = false
            )
        }
        return try {
            if (plain.startsWith("{")) {
                val obj = JSONObject(plain)
                DecryptedChatMessage(
                    doc = doc,
                    text = obj.optString("t", ""),
                    photoDataB64 = obj.optString("p").takeIf { it.isNotBlank() },
                    linkUrl = sanitizeSafeUrl(obj.optString("u")),
                    linkLabel = obj.optString("l").takeIf { it.isNotBlank() },
                    decryptedOk = true
                )
            } else {
                DecryptedChatMessage(doc = doc, text = plain, decryptedOk = true)
            }
        } catch (_: Exception) {
            DecryptedChatMessage(doc = doc, text = plain, decryptedOk = true)
        }
    }

    fun sanitizeSafeUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        return if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            trimmed.take(500)
        } else null
    }

    /**
     * Compresses a user-selected Photo Picker URI into a crisp JPEG thumbnail strictly bounded
     * to fit safely inside an encrypted Firestore message document.
     */
    fun compressPhotoToBase64(context: Context, uri: Uri): String? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sample = 1
            while ((srcW / sample) > MAX_PHOTO_DIM * 2 || (srcH / sample) > MAX_PHOTO_DIM * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val scale = minOf(1f, MAX_PHOTO_DIM.toFloat() / maxOf(rawBitmap.width, rawBitmap.height))
            val targetW = (rawBitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (rawBitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else rawBitmap

            var quality = 74
            var bytes = ByteArray(0)
            while (quality >= 28) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                if (bytes.size <= MAX_PHOTO_RAW_BYTES) break
                quality -= 10
            }
            scaled.recycle()
            if (bytes.isEmpty() || bytes.size > MAX_PHOTO_RAW_BYTES) null
            else Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64Bitmap(b64: String): Bitmap? = try {
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }
}
