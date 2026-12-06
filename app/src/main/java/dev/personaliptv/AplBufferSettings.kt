package dev.personaliptv

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import dev.personaliptv.data.PlaylistCatalog

@OptIn(UnstableApi::class)
object AplBufferSettings {
    @JvmStatic
    fun selected(context: Context): BufferPreset =
        BufferPreset.from(PlaylistCatalog.preferences(context).getString("buffer_preset", null))

    @JvmStatic
    fun select(context: Context, name: String) {
        val preset = BufferPreset.entries.firstOrNull { it.name == name } ?: return
        PlaylistCatalog.preferences(context).edit().putString("buffer_preset", preset.name).apply()
    }

    @JvmStatic
    fun isAdaptive(preset: BufferPreset, url: String): Boolean =
        !url.contains("/hls/", ignoreCase = true) && !url.contains("format=m3u8", ignoreCase = true) &&
            !url.substringBefore('?').endsWith(".mpd", ignoreCase = true) && usesAdaptiveLiveBuffer(preset, url)

    @JvmStatic
    fun loadControl(preset: BufferPreset, adaptive: Boolean, initialTarget: Int, bufferBytes: Int): LoadControl =
        streamLoadControl(preset, adaptive, initialTarget, bufferBytes)
}
