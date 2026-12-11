plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}
// Local builds: derive the version from git (e.g. "0.2.1" on a tag, "0.2.1-3-gabc1234-dirty" otherwise)
// so the About page never shows a stale hard-coded value. CI still passes -PappVersionName/-PappVersionCode.
fun git(vararg args: String): String? = runCatching {
    providers.exec { commandLine("git", *args); isIgnoreExitValue = true }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() }
android {
    namespace = "com.mmplayer.android"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    ndkVersion = "28.0.13004108"
    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    defaultConfig {
        applicationId = "com.mmplayer.android"
        minSdk = 24
        targetSdk = 35
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: git("rev-list", "--count", "HEAD")?.toIntOrNull() ?: 1
        versionName = (findProperty("appVersionName") as String?) ?: git("describe", "--tags", "--dirty")?.removePrefix("v") ?: "0.0.0-dev"
    }
    val ksFile = System.getenv("ANDROID_KEYSTORE_FILE")
    signingConfigs {
        create("release") {
            if (ksFile != null && file(ksFile).exists()) {
                storeFile = file(ksFile)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            } else {
                // No release keystore configured: fall back to the debug key so the APK is installable.
                initWith(getByName("debug"))
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }
    // One APK per ABI instead of a single universal APK: each device only downloads its
    // own libmpv / libmmplayer_mpv / QuickJS copies (~4x smaller per APK). AGP 8.7 takes
    // the ABI set from the splits DSL when splits.abi is enabled without a universal APK
    // (ndk.abiFilters + splits abi filters = configuration error), so the 4 ABIs that used
    // to live in defaultConfig.ndk.abiFilters are declared here instead.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        }
    }
    buildFeatures { compose = true }
    sourceSets.getByName("test").resources.srcDir("src/main/assets")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    applicationVariants.all {
        val variant = this
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            // ABI splits produce one output per ABI; getFilter("ABI") is the ABI name
            // (null when the variant isn't split), so the suffix keeps universal-style
            // names unique: mmplayer-android-<ver>-<type>[-<abi>].apk
            val abi = output.getFilter("ABI")
            val abiSuffix = if (abi != null) "-$abi" else ""
            output.outputFileName =
                "mmplayer-android-${variant.versionName}-${variant.buildType.name}$abiSuffix.apk"
        }
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.media)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.core)
    debugImplementation(libs.compose.tooling)
    implementation(libs.navigation)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.coroutines)
    implementation(libs.quickjs)
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.coil)
    implementation(libs.work)
    testImplementation(libs.junit)
    testImplementation(libs.rhino)
}
