// Moonlight's streaming code (moonlight-android v12.2, GPLv3), without its own pages and settings. Its native library
// isn't built or bundled here: core/gaming/GamingParts.kt downloads it from Moonlight's v12.2 release when Moonlight is set
// up, so the Java in this module must stay on that same version. See moonlight/README.md.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.limelight"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        buildConfig = false
    }
}

dependencies {
    implementation(libs.okhttp)
    // Repairs the H.264 stream header for decoders that need it. R8 keeps only that part.
    implementation("org.jcodec:jcodec:0.2.5")
}
