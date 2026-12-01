package dev.personaliptv.dvr

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object RecordingRuntime {
    var channelId by mutableStateOf<String?>(null)
        internal set
    var relayUrl by mutableStateOf<String?>(null)
        internal set
    var status by mutableStateOf("Idle")
        internal set
}
