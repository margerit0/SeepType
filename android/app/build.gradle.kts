plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val unsignedRelease = providers.gradleProperty("studyimeUnsignedRelease").map(String::toBoolean).orElse(false)
val reproducibleApk = providers.gradleProperty("studyimeReproducibleApk").map(String::toBoolean).orElse(false)

android {
    namespace = "org.studyime.android"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    ndkVersion = "27.2.12479018"

    if (reproducibleApk.get()) {
        dependenciesInfo {
            includeInApk = false
        }
    }

    defaultConfig {
        applicationId = "org.studyime.android"
        minSdk = 29
        targetSdk = 35
        versionCode = 13
        versionName = "0.1.0-preview.13"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Developer builds remain installable; public artifacts must be signed outside Gradle.
            signingConfig = if (unsignedRelease.get()) null else signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    signingConfigs.getByName("debug") {
        storeFile = rootProject.file("../.cache/android/keystore/studyime-debug.keystore")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        jniLibs { useLegacyPackaging = false }
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
    lint { abortOnError = true }
    testOptions { animationsDisabled = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.emoji2:emoji2-emojipicker:1.6.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.9.0")
    implementation("androidx.savedstate:savedstate-ktx:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

dependencyLocking { lockAllConfigurations() }

tasks.register("verifyPreparedInputs") {
    doLast {
        listOf("arm64-v8a", "x86_64").forEach { abi ->
            val directory = file("src/main/jniLibs/$abi")
            check(directory.resolve("libstudy_android.so").isFile) {
                "Missing $abi/libstudy_android.so. Run: python tools/android/build.py prepare"
            }
            check(!directory.resolve("libstudy_rime.so").exists() && !directory.resolve("libc++_shared.so").exists()) {
                "Stale native inputs for $abi. Run: python tools/android/build.py prepare"
            }
        }
        check(file("src/main/assets/generated/manifest.json").isFile) {
            "Missing versioned engine assets. Run: python tools/android/prepare_data.py"
        }
    }
}
tasks.matching { it.name == "mergeDebugNativeLibs" || it.name == "mergeReleaseNativeLibs" }
    .configureEach { dependsOn("verifyPreparedInputs") }
