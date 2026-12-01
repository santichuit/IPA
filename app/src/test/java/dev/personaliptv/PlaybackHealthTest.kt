package dev.personaliptv

import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackHealthTest {
    @Test fun classifiesLoadFailuresWithoutExposingErrorMessages() {
        assertEquals(PlaybackLoadFailure.TIMEOUT,
            PlaybackHealthTracker.classifyLoadFailure(SocketTimeoutException("https://private.example/token")))
        assertEquals(PlaybackLoadFailure.DNS,
            PlaybackHealthTracker.classifyLoadFailure(IOException("outer", UnknownHostException("secret"))))
        assertEquals(PlaybackLoadFailure.EOF, PlaybackHealthTracker.classifyLoadFailure(EOFException("secret")))
    }
}
