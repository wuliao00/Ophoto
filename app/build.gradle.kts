import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

val sharedDebugKeystoreFile: File? = System.getenv("OPHOTO_DEBUG_KEYSTORE")
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }
    ?.takeIf { it.isFile }

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.isFile) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

val releaseStoreFile: File? = (
    System.getenv("OPHOTO_RELEASE_STORE_FILE")
        ?: keystoreProps.getProperty("storeFile")
    )?.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it) }
    ?.takeIf { it.isFile }

val releaseStorePassword: String? = System.getenv("OPHOTO_RELEASE_STORE_PASSWORD")
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }

val releaseKeyAlias: String? = System.getenv("OPHOTO_RELEASE_KEY_ALIAS")
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }

val releaseKeyPassword: String? = System.getenv("OPHOTO_RELEASE_KEY_PASSWORD")
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }

// 参考图库构建期生成：母版照片 -> 多画幅高清参考图（见 tools/AssetGenerator.java）。
// 生成产物约 165MB，只进 APK 不进仓库；merge*Assets 与 preBuild 都依赖本任务，
// 保证任何入口（assemble / unit test / lint）构建前图库已就位。
val generatedReferenceAssetsDir = layout.buildDirectory.dir("generated/ophotoReferenceAssets").get().asFile
val generateReferenceLibrary = tasks.register<Exec>("generateReferenceLibrary") {
    outputs.dir(generatedReferenceAssetsDir)
    inputs.dir(file("src/main/assets/demo"))
    inputs.dir(file("src/main/assets/reference_masters"))
    inputs.file(rootProject.file("tools/AssetGenerator.java"))
    commandLine(
        "java",
        rootProject.file("tools/AssetGenerator.java").absolutePath,
        generatedReferenceAssetsDir.absolutePath,
        file("src/main/assets").absolutePath,
    )
}
tasks.whenTaskAdded {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(generateReferenceLibrary)
}
tasks.named("preBuild") { dependsOn(generateReferenceLibrary) }

val hasReleaseSigning = releaseStoreFile != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

android {
    namespace = "com.ophoto"
    compileSdk = 35
    ndkVersion = "30.0.16248370"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(generatedReferenceAssetsDir)
        }
    }

    signingConfigs {
        if (sharedDebugKeystoreFile != null) {
            create("sharedDebug") {
                storeFile = sharedDebugKeystoreFile
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    defaultConfig {
        applicationId = "com.ophoto"
        minSdk = 26
        targetSdk = 35
        versionCode = 26
        versionName = "2.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
                cppFlags += listOf("-std=c++17")
            }
        }
    }

    buildTypes {
        debug {
            if (sharedDebugKeystoreFile != null) {
                signingConfig = signingConfigs.getByName("sharedDebug")
            }
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            // v1.5.0 Luminous Finder：保留全量资源与 dex 以满足 >20MB 高保真发布要求
            isMinifyEnabled = false
            isShrinkResources = false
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

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // CameraX + Camera2 Interop
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.video)
    implementation(libs.androidx.camera.view)

    // Room + DataStore + Exif + Window (Foldable dual-pane)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.window)
    implementation(libs.androidx.concurrent.futures.ktx)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation(libs.play.services.location)
    implementation(libs.zxing.core)
    // 端侧姿态模型运行时（模型文件 assets/ai/pose_landmarker_heavy.task，Apache-2.0）
    implementation(libs.androidx.mediapipe.tasks.vision)
    implementation("androidx.lifecycle:lifecycle-viewmodel-savedstate:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")

    // Unit & Instrumented Testing
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
