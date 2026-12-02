package dev.personaliptv

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi

internal data class LiveReplayWindow(val startTimeMs: Long?, val durationMs: Long?) {
    fun positionFor(timeMs: Long): Long? {
        val start = startTimeMs ?: return null
        val end = durationMs ?: return null
        return (timeMs - start).takeIf { it in 0 until end }
    }

    @OptIn(UnstableApi::class)
    companion object {
        fun current(player: Player): LiveReplayWindow? {
            if (!player.isCurrentMediaItemLive || !player.isCurrentMediaItemSeekable ||
                !player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) return null
            val timeline = player.currentTimeline
            val index = player.currentMediaItemIndex
            if (index !in 0 until timeline.windowCount) return null
            val window = timeline.getWindow(index, Timeline.Window())
            return LiveReplayWindow(window.windowStartTimeMs.takeUnless { it == C.TIME_UNSET },
                window.durationMs.takeUnless { it == C.TIME_UNSET })
        }
    }
}
