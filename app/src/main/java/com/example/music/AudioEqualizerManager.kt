package com.example.music

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class EqPreset(
    val id: String,
    val label: String,
    val bandsDb: List<Int> // 10 bands: 31, 63, 125, 250, 500, 1K, 2K, 4K, 8K, 16K (-12..+12)
)

object AudioEqualizerManager {
    private const val PREFS = "dmxplay_eq_prefs"
    private const val KEY_ENABLED = "eq_enabled"
    private const val KEY_PRESET = "eq_preset"
    private const val KEY_BANDS = "eq_bands_csv"

    val frequencyLabels = listOf("31", "63", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

    val presets = listOf(
        EqPreset("custom", "Custom", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
        EqPreset("bass", "Bass booster", listOf(6, 5, 4, 2, 0, 0, 0, 0, 1, 1)),
        EqPreset("vocal", "Vocal booster", listOf(-2, -1, 0, 2, 4, 5, 4, 2, 0, -1)),
        EqPreset("treble", "Treble booster", listOf(-1, -1, 0, 0, 1, 2, 4, 5, 6, 6)),
        EqPreset("normal", "Normal", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
        EqPreset("pop", "Pop", listOf(-1, 2, 4, 3, 1, 0, 1, 3, 3, 2)),
        EqPreset("hiphop", "HipHop", listOf(5, 4, 2, 0, -1, 1, 2, 2, 3, 4)),
        EqPreset("rock", "Rock", listOf(5, 3, 1, -1, -1, 1, 3, 4, 5, 5))
    )

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _activePresetId = MutableStateFlow("normal")
    val activePresetId: StateFlow<String> = _activePresetId.asStateFlow()

    private val _bandValues = MutableStateFlow(List(10) { 0 })
    val bandValues: StateFlow<List<Int>> = _bandValues.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var attachedSessionId: Int = -1
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _enabled.value = p.getBoolean(KEY_ENABLED, false)
        _activePresetId.value = p.getString(KEY_PRESET, "normal") ?: "normal"
        val csv = p.getString(KEY_BANDS, null)
        if (!csv.isNullOrBlank()) {
            val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull()?.coerceIn(-12, 12) }
            if (parsed.size == 10) _bandValues.value = parsed
        }
    }

    fun attachToSession(context: Context, audioSessionId: Int) {
        init(context)
        if (audioSessionId <= 0 || audioSessionId == attachedSessionId) {
            applyToHardware()
            return
        }
        release()
        attachedSessionId = audioSessionId
        try {
            equalizer = Equalizer(0, audioSessionId).apply { enabled = _enabled.value }
            bassBoost = BassBoost(0, audioSessionId).apply { enabled = _enabled.value }
            applyToHardware()
        } catch (_: Exception) {
            // Some virtualized devices may reject audio effects
        }
    }

    fun setEnabled(context: Context, isEnabled: Boolean) {
        init(context)
        _enabled.value = isEnabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, isEnabled).apply()
        applyToHardware()
    }

    fun selectPreset(context: Context, preset: EqPreset) {
        init(context)
        _activePresetId.value = preset.id
        _bandValues.value = preset.bandsDb
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRESET, preset.id)
            .putString(KEY_BANDS, preset.bandsDb.joinToString(","))
            .apply()
        applyToHardware()
    }

    fun setBand(context: Context, index: Int, valueDb: Int) {
        init(context)
        if (index !in 0..9) return
        val updated = _bandValues.value.toMutableList()
        updated[index] = valueDb.coerceIn(-12, 12)
        _bandValues.value = updated
        _activePresetId.value = "custom"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRESET, "custom")
            .putString(KEY_BANDS, updated.joinToString(","))
            .apply()
        applyToHardware()
    }

    private fun applyToHardware() {
        val eq = equalizer
        val bands = _bandValues.value
        try {
            eq?.enabled = _enabled.value
            if (eq != null) {
                val hwBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange // [minMb, maxMb]
                val minMb = range[0].toFloat()
                val maxMb = range[1].toFloat()
                for (b in 0 until hwBands) {
                    // Map hardware band index smoothly onto our 10 UI bands
                    val uiIdx = ((b.toFloat() / (hwBands - 1).coerceAtLeast(1)) * 9f).roundToInt().coerceIn(0, 9)
                    val norm = (bands[uiIdx] + 12f) / 24f // 0..1
                    val levelMb = (minMb + norm * (maxMb - minMb)).roundToInt().toShort()
                    eq.setBandLevel(b.toShort(), levelMb)
                }
            }
            bassBoost?.enabled = _enabled.value
            bassBoost?.setStrength(((bands.firstOrNull() ?: 0).coerceAtLeast(0) * 75).coerceIn(0, 1000).toShort())
        } catch (_: Exception) {}
    }

    fun release() {
        try { equalizer?.release() } catch (_: Exception) {}
        try { bassBoost?.release() } catch (_: Exception) {}
        equalizer = null
        bassBoost = null
        attachedSessionId = -1
    }
}
