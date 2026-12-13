package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.AacSampleRate
import com.example.engine.AspectRatio
import com.example.engine.AudioChannels
import com.example.engine.CustomPreset
import com.example.engine.DeinterlaceFilter
import com.example.engine.DeinterlaceParity
import com.example.engine.DeinterlaceResolution
import com.example.engine.EncoderConfig
import com.example.engine.EncoderMode
import com.example.engine.FieldOrder
import com.example.engine.FilmCadenceOption
import com.example.engine.FlickerFilter
import com.example.engine.H264Encoder
import com.example.engine.H264RateControl
import com.example.engine.InterlacePreset
import com.example.engine.Mpeg2AudioCodec
import com.example.engine.Mpeg2Container
import com.example.engine.ScalingMode
import com.example.engine.TvStandard
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.encoderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ffmpeg_interlace_encoder_prefs"
)

class PresetRepository(private val context: Context) {

    private val customPresetsKey = stringPreferencesKey("custom_presets_json")
    private val themePrefKey = stringPreferencesKey("theme_preference")

    val customPresetsFlow: Flow<List<CustomPreset>> = context.encoderDataStore.data.map { prefs ->
        val raw = prefs[customPresetsKey].orEmpty()
        if (raw.isBlank()) emptyList() else decodePresets(raw)
    }

    val themePreferenceFlow: Flow<ThemePreference> = context.encoderDataStore.data.map { prefs ->
        val name = prefs[themePrefKey] ?: ThemePreference.SYSTEM.name
        runCatching { ThemePreference.valueOf(name) }.getOrDefault(ThemePreference.SYSTEM)
    }

    suspend fun saveThemePreference(theme: ThemePreference) {
        context.encoderDataStore.edit { prefs ->
            prefs[themePrefKey] = theme.name
        }
    }

    suspend fun saveCustomPreset(preset: CustomPreset) {
        context.encoderDataStore.edit { prefs ->
            val current = decodePresets(prefs[customPresetsKey].orEmpty()).toMutableList()
            current.removeAll { it.id == preset.id }
            current.add(0, preset)
            prefs[customPresetsKey] = encodePresets(current)
        }
    }

    suspend fun deleteCustomPreset(id: String) {
        context.encoderDataStore.edit { prefs ->
            val current = decodePresets(prefs[customPresetsKey].orEmpty()).filterNot { it.id == id }
            prefs[customPresetsKey] = encodePresets(current)
        }
    }

    private fun encodePresets(presets: List<CustomPreset>): String {
        val arr = JSONArray()
        for (p in presets) {
            val c = p.config
            val cfgObj = JSONObject().apply {
                put("mode", c.mode.name)
                put("tvStandard", c.tvStandard.name)
                put("interlacePreset", c.interlacePreset.name)
                put("fieldOrder", c.fieldOrder.name)
                put("aspectRatio", c.aspectRatio.name)
                put("scalingMode", c.scalingMode.name)
                put("flickerFilter", c.flickerFilter.name)
                put("filmCadenceOption", c.filmCadenceOption.name)
                put("mpeg2VideoBitrateKbps", c.mpeg2VideoBitrateKbps)
                put("mpeg2MaxrateKbps", c.mpeg2MaxrateKbps)
                put("mpeg2Container", c.mpeg2Container.name)
                put("mpeg2AudioCodec", c.mpeg2AudioCodec.name)
                put("mpeg2AudioChannels", c.mpeg2AudioChannels.name)
                put("mpeg2Ac3BitrateKbps", c.mpeg2Ac3BitrateKbps)
                put("mpeg2DtsBitrateKbps", c.mpeg2DtsBitrateKbps)
                put("deinterlaceFilter", c.deinterlaceFilter.name)
                put("deinterlaceParity", c.deinterlaceParity.name)
                put("deinterlaceResolution", c.deinterlaceResolution.name)
                put("h264Encoder", c.h264Encoder.name)
                put("h264RateControl", c.h264RateControl.name)
                put("h264Crf", c.h264Crf)
                put("h264BitrateKbps", c.h264BitrateKbps)
                put("h264Preset", c.h264Preset)
                put("aacChannels", c.aacChannels.name)
                put("aacSampleRate", c.aacSampleRate.name)
                put("aacBitrateKbps", c.aacBitrateKbps)
                put("enableDenoise", c.enableDenoise)
                put("enableSharpen", c.enableSharpen)
                put("enableLoudnorm", c.enableLoudnorm)
            }
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("createdAtMs", p.createdAtMs)
                    put("config", cfgObj)
                }
            )
        }
        return arr.toString()
    }

    private fun decodePresets(raw: String): List<CustomPreset> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val c = obj.getJSONObject("config")
                    val config = EncoderConfig(
                        mode = enumOrDefault(c.optString("mode"), EncoderMode.INTERLACE_MPEG2),
                        tvStandard = enumOrDefault(c.optString("tvStandard"), TvStandard.PAL),
                        interlacePreset = enumOrDefault(c.optString("interlacePreset"), InterlacePreset.DVD_VIDEO),
                        fieldOrder = enumOrDefault(c.optString("fieldOrder"), FieldOrder.TFF),
                        aspectRatio = enumOrDefault(c.optString("aspectRatio"), AspectRatio.RATIO_16_9),
                        scalingMode = enumOrDefault(c.optString("scalingMode"), ScalingMode.LETTERBOX),
                        flickerFilter = enumOrDefault(c.optString("flickerFilter"), FlickerFilter.OFF),
                        filmCadenceOption = enumOrDefault(c.optString("filmCadenceOption"), FilmCadenceOption.AUTO_INTERLACEX2),
                        mpeg2VideoBitrateKbps = c.optInt("mpeg2VideoBitrateKbps", 6000),
                        mpeg2MaxrateKbps = c.optInt("mpeg2MaxrateKbps", 9800),
                        mpeg2Container = enumOrDefault(c.optString("mpeg2Container"), Mpeg2Container.VOB),
                        mpeg2AudioCodec = enumOrDefault(c.optString("mpeg2AudioCodec"), Mpeg2AudioCodec.AC3),
                        mpeg2AudioChannels = enumOrDefault(c.optString("mpeg2AudioChannels"), AudioChannels.STEREO_2_0),
                        mpeg2Ac3BitrateKbps = c.optInt("mpeg2Ac3BitrateKbps", 384),
                        mpeg2DtsBitrateKbps = c.optInt("mpeg2DtsBitrateKbps", 768),
                        deinterlaceFilter = enumOrDefault(c.optString("deinterlaceFilter"), DeinterlaceFilter.YADIF_SEND_FIELD),
                        deinterlaceParity = enumOrDefault(c.optString("deinterlaceParity"), DeinterlaceParity.AUTO),
                        deinterlaceResolution = enumOrDefault(c.optString("deinterlaceResolution"), DeinterlaceResolution.FHD_1080P),
                        h264Encoder = enumOrDefault(c.optString("h264Encoder"), H264Encoder.LIBX264),
                        h264RateControl = enumOrDefault(c.optString("h264RateControl"), H264RateControl.CRF),
                        h264Crf = c.optInt("h264Crf", 18),
                        h264BitrateKbps = c.optInt("h264BitrateKbps", 12000),
                        h264Preset = c.optString("h264Preset", "medium"),
                        aacChannels = enumOrDefault(c.optString("aacChannels"), AudioChannels.STEREO_2_0),
                        aacSampleRate = enumOrDefault(c.optString("aacSampleRate"), AacSampleRate.HZ_48000),
                        aacBitrateKbps = c.optInt("aacBitrateKbps", 640),
                        enableDenoise = c.optBoolean("enableDenoise", false),
                        enableSharpen = c.optBoolean("enableSharpen", false),
                        enableLoudnorm = c.optBoolean("enableLoudnorm", false)
                    )
                    add(
                        CustomPreset(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            createdAtMs = obj.optLong("createdAtMs", 0L),
                            config = config
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T {
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }
}
