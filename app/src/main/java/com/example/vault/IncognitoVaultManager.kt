package com.example.vault

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class VaultVideoItem(
    val id: String,
    val title: String,
    val fileName: String,
    val sizeBytes: Long,
    val addedAtMs: Long
)

/**
 * Manages the isolated app-private Incognito Vault.
 * Files use the proprietary `.dmxv` AES-256-GCM encrypted container format
 * ("DMXV" + version byte + 12-byte IV + ciphertext), keyed strictly inside AndroidKeyStore.
 * They cannot be browsed or played outside DMXplay or while Incognito Mode is locked.
 */
object IncognitoVaultManager {
    private const val KEY_ALIAS = "dmxplay_incognito_vault_aes_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val VAULT_DIR_NAME = "incognito_vault"
    private const val INDEX_FILE_NAME = "vault_index.dmxv"
    private val MAGIC = byteArrayOf('D'.code.toByte(), 'M'.code.toByte(), 'X'.code.toByte(), 'V'.code.toByte())
    private const val FORMAT_VERSION: Byte = 1
    private const val IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _items = MutableStateFlow<List<VaultVideoItem>>(emptyList())
    val items: StateFlow<List<VaultVideoItem>> = _items.asStateFlow()

    fun unlock(context: Context) {
        _isUnlocked.value = true
        refreshItems(context)
    }

    fun lock() {
        _isUnlocked.value = false
        _items.value = emptyList()
    }

    private fun vaultDir(context: Context): File {
        val dir = File(context.filesDir, VAULT_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun vaultFileFor(context: Context, item: VaultVideoItem): File = File(vaultDir(context), item.fileName)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val enc = cipher.doFinal(plain)
        val out = ByteArrayOutputStream(MAGIC.size + 1 + iv.size + enc.size)
        out.write(MAGIC)
        out.write(FORMAT_VERSION.toInt())
        out.write(iv)
        out.write(enc)
        return out.toByteArray()
    }

    private fun decryptBytes(raw: ByteArray): ByteArray {
        if (raw.size <= MAGIC.size + 1 + IV_LENGTH) throw IOException("Corrupt DMXV container")
        for (i in MAGIC.indices) {
            if (raw[i] != MAGIC[i]) throw IOException("Invalid DMXV header")
        }
        val ivStart = MAGIC.size + 1
        val iv = raw.copyOfRange(ivStart, ivStart + IV_LENGTH)
        val ct = raw.copyOfRange(ivStart + IV_LENGTH, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }

    fun refreshItems(context: Context) {
        if (!_isUnlocked.value) {
            _items.value = emptyList()
            return
        }
        val indexFile = File(vaultDir(context), INDEX_FILE_NAME)
        if (!indexFile.exists()) {
            _items.value = emptyList()
            return
        }
        _items.value = try {
            val json = String(decryptBytes(indexFile.readBytes()), Charsets.UTF_8)
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val fn = o.optString("fileName")
                    if (fn.isBlank() || !File(vaultDir(context), fn).exists()) continue
                    add(
                        VaultVideoItem(
                            id = o.optString("id"),
                            title = o.optString("title", "Private Video"),
                            fileName = fn,
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            addedAtMs = o.optLong("addedAtMs", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.addedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveIndex(context: Context, list: List<VaultVideoItem>) {
        val arr = JSONArray()
        list.forEach { it ->
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("fileName", it.fileName)
                    .put("sizeBytes", it.sizeBytes)
                    .put("addedAtMs", it.addedAtMs)
            )
        }
        val enc = encryptBytes(arr.toString().toByteArray(Charsets.UTF_8))
        File(vaultDir(context), INDEX_FILE_NAME).writeBytes(enc)
    }

    suspend fun importVideoUri(
        context: Context,
        uri: Uri,
        title: String
    ): Result<VaultVideoItem> = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri)
            ?: return@withContext Result.failure(IOException("Could not open selected video."))
        importVideoStream(context, input, title)
    }

    suspend fun importVideoStream(
        context: Context,
        inputStream: java.io.InputStream,
        title: String
    ): Result<VaultVideoItem> = withContext(Dispatchers.IO) {
        var outFile: File? = null
        try {
            inputStream.use { input ->
                check(_isUnlocked.value) { "Unlock Incognito Mode first." }
                val id = UUID.randomUUID().toString()
                val fileName = "v_${id.take(12)}.dmxv"
                val targetFile = File(vaultDir(context), fileName)
                outFile = targetFile

                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
                val iv = cipher.iv

                var bytesWritten = 0L
                FileOutputStream(targetFile).use { fos ->
                    fos.write(MAGIC)
                    fos.write(FORMAT_VERSION.toInt())
                    fos.write(iv)
                    CipherOutputStream(fos, cipher).use { cos ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buf)
                            if (count < 0) break
                            cos.write(buf, 0, count)
                            bytesWritten += count
                        }
                    }
                }
            }

            val item = VaultVideoItem(
                id = id,
                title = title.ifBlank { "Private Video" },
                fileName = fileName,
                sizeBytes = bytesWritten,
                addedAtMs = System.currentTimeMillis()
            )
            val updated = listOf(item) + _items.value
            saveIndex(context, updated)
            _items.value = updated
            Result.success(item)
            }
        } catch (e: Exception) {
            outFile?.delete()
            Result.failure(e)
        }
    }

    suspend fun moveFileIntoVault(
        context: Context,
        sourceFile: File,
        title: String
    ): Result<VaultVideoItem> = withContext(Dispatchers.IO) {
        runCatching {
            check(_isUnlocked.value) { "Unlock Incognito Mode first." }
            val res = importVideoUri(context, Uri.fromFile(sourceFile), title).getOrThrow()
            // Remove plaintext copy so vault and standard downloads never mix
            try { sourceFile.delete() } catch (_: Exception) {}
            res
        }
    }

    suspend fun deleteVaultItem(context: Context, item: VaultVideoItem) = withContext(Dispatchers.IO) {
        if (!_isUnlocked.value) return@withContext
        try { vaultFileFor(context, item).delete() } catch (_: Exception) {}
        val updated = _items.value.filterNot { it.id == item.id }
        saveIndex(context, updated)
        _items.value = updated
    }

    /**
     * Decrypts a `.dmxv` video strictly into an unshared app-cache playback file
     * only while Incognito Mode is unlocked; caller must delete on player release or lock.
     */
    suspend fun decryptToTempPlaybackFile(context: Context, item: VaultVideoItem): File = withContext(Dispatchers.IO) {
        check(_isUnlocked.value) { "Incognito Mode is locked." }
        val encFile = vaultFileFor(context, item)
        if (!encFile.exists()) throw IOException("Vault file missing.")
        val tempDir = File(context.cacheDir, "vault_play").apply { mkdirs() }
        val tempFile = File(tempDir, "play_${item.id.take(10)}.tmp")

        FileInputStream(encFile).use { fis ->
            val header = ByteArray(MAGIC.size + 1 + IV_LENGTH)
            if (fis.read(header) != header.size) throw IOException("Invalid DMXV file header.")
            for (i in MAGIC.indices) {
                if (header[i] != MAGIC[i]) throw IOException("Unsupported file format.")
            }
            val iv = header.copyOfRange(MAGIC.size + 1, header.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            CipherInputStream(fis, cipher).use { cis ->
                FileOutputStream(tempFile).use { fos ->
                    cis.copyTo(fos, 64 * 1024)
                }
            }
        }
        tempFile
    }

    fun wipeTempPlaybackCache(context: Context) {
        try {
            File(context.cacheDir, "vault_play").deleteRecursively()
        } catch (_: Exception) {}
    }
}

@OptIn(UnstableApi::class)
class VaultGuardDataSource(private val inner: androidx.media3.datasource.FileDataSource) : BaseDataSource(false) {
    override fun open(dataSpec: DataSpec): Long {
        if (!IncognitoVaultManager.isUnlocked.value) {
            throw IOException("Incognito Mode is locked.")
        }
        return inner.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!IncognitoVaultManager.isUnlocked.value) return C.RESULT_END_OF_INPUT
        return inner.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = inner.uri
    override fun close() = inner.close()
}
