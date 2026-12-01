import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val releaseKeystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}
val hasCustomReleaseKeystore = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !releaseKeystoreProps.getProperty(it).isNullOrBlank() }

// Honor-system DIY flag for open-source builds:
// Run `./gradlew assembleOssRelease -PunlockThemes=true` to compile Custom Themes from source.
val diyUnlockThemes = project.findProperty("unlockThemes")
    ?.toString()
    ?.equals("true", ignoreCase = true) == true

android {
    namespace = "com.lanline.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lanline.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("oss") {
            dimension = "distribution"
            buildConfigField("boolean", "IS_PLAY_STORE_BUILD", "false")
            buildConfigField("boolean", "DIY_THEMES_UNLOCKED", "$diyUnlockThemes")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "IS_PLAY_STORE_BUILD", "true")
            buildConfigField("boolean", "DIY_THEMES_UNLOCKED", "false")
        }
    }

    signingConfigs {
        if (hasCustomReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(releaseKeystoreProps.getProperty("storeFile"))
                storePassword = releaseKeystoreProps.getProperty("storePassword")
                keyAlias = releaseKeystoreProps.getProperty("keyAlias")
                keyPassword = releaseKeystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "org/bouncycastle/pqc/**"
        }
    }
}

androidComponents {
    // Strip 32-bit ABIs everywhere (tsnet-bridge.aar ships 64-bit arm64-v8a & x86_64 only),
    // preventing Google Play or Android from installing onto unsupported 32-bit devices.
    onVariants { variant ->
        variant.packaging.jniLibs.excludes.addAll(listOf("**/armeabi-v7a/**", "**/x86/**"))
    }
    // Keep the direct-download GitHub release APK slim (~24 MB arm64-v8a).
    // Google Play `.aab` bundles keep both arm64-v8a and x86_64 and split per device automatically.
    onVariants(
        selector()
            .withFlavor("distribution" to "oss")
            .withBuildType("release"),
    ) { variant ->
        variant.packaging.jniLibs.excludes.add("**/x86_64/**")
    }
}

dependencies {
    implementation(files("libs/tsnet-bridge.aar"))

    "playImplementation"(libs.play.billing)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.exifinterface)
    implementation(libs.pdfbox.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
