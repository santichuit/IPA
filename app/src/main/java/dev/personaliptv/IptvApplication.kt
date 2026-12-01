package dev.personaliptv

import android.app.Application
import io.sentry.android.core.SentryAndroid

class IptvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.SENTRY_DSN.isBlank()) return

        SentryAndroid.init(this) { options ->
            options.dsn = BuildConfig.SENTRY_DSN
            options.environment = if (BuildConfig.DEBUG) "test" else "production"
            options.release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
            options.isSendDefaultPii = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.tracesSampleRate = 0.0
            // Provider URLs can contain credentials. Only our allowlisted playback logs leave the device.
            options.setBeforeSend { _, _ -> null }
        }
        PlaybackTelemetry.initialize(this)
    }
}
