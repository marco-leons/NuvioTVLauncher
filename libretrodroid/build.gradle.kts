// LibretroDroid 0.14.0 (GPLv3): the view that runs a retro game core. Its native library isn't built or bundled here:
// core/gaming/GamingParts.kt downloads it from the same release when retro games are set up, so the code in this
// module must stay on that same version. See libretrodroid/README.md.
plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.swordfish.libretrodroid"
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

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(libs.androidx.lifecycle.runtime.ktx)
}
