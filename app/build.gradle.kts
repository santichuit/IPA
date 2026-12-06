import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val sentryProperties = Properties().apply {
    val file = rootProject.file("sentry.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val sentryDsn = (System.getenv("SENTRY_DSN") ?: sentryProperties.getProperty("dsn", "")).trim()
require(sentryDsn.isEmpty() || sentryDsn.matches(Regex("https://[A-Za-z0-9]+@[^/]+/\\d+"))) {
    "SENTRY_DSN must be a Sentry HTTPS DSN"
}

android {
    namespace = "dev.personaliptv"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "dev.personaliptv"
        minSdk = 28
        targetSdk = 36
        versionCode = 34
        versionName = "0.13.17-nightly.20261206"
        buildConfigField("String", "UPDATE_MANIFEST_URL",
            "\"https://github.com/santichuit/IPA/releases/latest/download/latest.json\"")
        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.13.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.tv:tv-material:1.1.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.sentry:sentry-android:8.66.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("net.sf.kxml:kxml2:2.3.0")
}
