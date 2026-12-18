plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.dagger.hilt.android)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.homeflix.tv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.homeflix.tv"
        minSdk = 23
        targetSdk = 36
        versionCode = 42
        versionName = "5.21.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Stable sideload key so every APK has the same signature and installs as
    // an update over the previous one. The keystore is never committed: CI
    // (.github/workflows/tv-apk.yml) writes it from repository secrets. The
    // passwords and alias come from -P properties or environment variables
    // (HOMEFLIX_KEYSTORE_FILE, HOMEFLIX_KEYSTORE_PASSWORD, HOMEFLIX_KEY_ALIAS,
    // HOMEFLIX_KEY_PASSWORD); local builds without them keep the old defaults.
    fun signingValue(name: String, fallback: String): String =
        (project.findProperty(name) as String?)?.takeIf { it.isNotBlank() }
            ?: System.getenv(name.uppercase().replace('.', '_'))?.takeIf { it.isNotBlank() }
            ?: fallback
    signingConfigs {
        create("sideload") {
            storeFile = file(signingValue("homeflix.keystore.file", "keystore/homeflix-sideload.jks"))
            storePassword = signingValue("homeflix.keystore.password", "homeflix")
            keyAlias = signingValue("homeflix.key.alias", "homeflix")
            keyPassword = signingValue("homeflix.key.password", "homeflix")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("sideload")
            buildConfigField("String", "BASE_URL", "\"http://192.168.0.109:8252/api/\"")
            buildConfigField("String", "FALLBACK_BASE_URL", "\"https://homeflix.domain.com/api/\"")
        }
        release {
            signingConfig = signingConfigs.getByName("sideload")
            // Default: R8 in "safe shrink" mode (proguard-safe.pro) — only unused
            // Material icons are removed, nothing else is touched (no optimise,
            // no rename). Full R8 stays opt-in (-PwithR8) until a minified build
            // is verified on a TV: crashes were reported after 5.6 enabled it.
            val fullR8 = project.hasProperty("withR8")
            isMinifyEnabled = true
            isShrinkResources = fullR8
            if (fullR8) {
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            } else {
                proguardFiles("proguard-safe.pro")
            }
            buildConfigField("String", "BASE_URL", "\"http://192.168.0.109:8252/api/\"")
            buildConfigField("String", "FALLBACK_BASE_URL", "\"https://homeflix.domain.com/api/\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            // End-to-end smoke test against a real backend: -Phomeflix.e2e.server=host:port
            project.findProperty("homeflix.e2e.server")?.let { v -> it.systemProperty("homeflix.e2e.server", v) }
            // README screenshots: -Phomeflix.screenshots=/path/to/dir (tests in com.homeflix.tv.screenshots)
            project.findProperty("homeflix.screenshots")?.let { v -> it.systemProperty("homeflix.screenshots", v) }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// `./gradlew assembleRelease -PcomposeReports` writes Compose stability reports.
composeCompiler {
    // Immutable models and read-only lists count as stable: rows skip redraws when nothing changed.
    stabilityConfigurationFile = rootProject.layout.projectDirectory.file("compose_stability.conf")
    if (project.hasProperty("composeReports")) {
        reportsDestination = layout.buildDirectory.dir("compose_reports")
        metricsDestination = layout.buildDirectory.dir("compose_reports")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.kotlinx.serialization.json)

    // All dependencies from your old project:
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.retrofit)
    implementation(libs.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.loggingInterceptor)
    implementation(libs.gson)
    implementation(libs.coil.compose)
    // TV home screen row (channels + Watch Next) and its background refresh.
    implementation("androidx.tvprovider:tvprovider:1.0.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // Live TV favorites / last channel.
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.gif)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    // Debug builds only: reports any leaked Activity/ViewModel/View on the TV itself.
    debugImplementation(libs.leakcanary)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}