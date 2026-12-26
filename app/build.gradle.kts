import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

room {
    // Exported schemas are versioned: migrations are tested against them.
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "io.github.iampopovich.myoframe"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.iampopovich.myoframe"
        // 28: MediaPipe Tasks Vision 1.3 requires it (also gives getFramesAtIndex).
        minSdk = 28
        targetSdk = 37
        versionCode = 27
        versionName = "0.21.1"

        // 64-bit only: Xiaomi 14T Pro has no AArch32, MediaPipe ships native libs.
        ndk { abiFilters += setOf("arm64-v8a", "x86_64") }
    }

    buildTypes {
        debug {
            // Own package and data: the debug APK installs side by side with the release app,
            // so test data never touches the user's real records.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Local builds only. CI signs the published APK again with the release key (.github/workflows/release.yml),
            // and a local build does not install over that one.
            signingConfig = signingConfigs.getByName("debug")
            // R8: shrink, optimise and drop unused resources. Keep rules: proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    packaging {
        // Models run on the phone only on arm64: the emulator copies of the engine (~29 MB) are left out.
        jniLibs.excludes += setOf("lib/x86_64/libLiteRt.so", "lib/x86_64/libLiteRtClGlAccelerator.so", "lib/x86_64/liblitertlm_jni.so")
        resources {
            // Desktop-only natives and GraalVM metadata pulled in by Koog's dependencies (jansi via
            // logging, native-image configs): never loaded on Android.
            excludes += setOf(
                "org/fusesource/jansi/internal/native/**",
                "META-INF/native-image/**",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Every string must exist in every shipped language (values/ = en, values-ru/).
        error += "MissingTranslation"
    }
    androidResources {
        generateLocaleConfig = true
        // MediaPipe maps the model straight from the APK: it must be stored uncompressed.
        noCompress += "task"
    }
}

// MediaPipe Pose Landmarker model (Apache-2.0, ~9 MB). Downloaded once into assets, git-ignored.
val poseModelFile = layout.projectDirectory.file("src/main/assets/models/pose_landmarker_full.task")
val downloadPoseModel = tasks.register("downloadPoseModel") {
    val target = poseModelFile.asFile
    outputs.file(target)
    onlyIf { !target.exists() }
    doLast {
        val url = "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/1/pose_landmarker_full.task"
        target.parentFile.mkdirs()
        val tmp = File(target.parentFile, target.name + ".part")
        URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
        check(tmp.renameTo(target)) { "Cannot move $tmp to $target" }
    }
}
tasks.named("preBuild") { dependsOn(downloadPoseModel) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(project(":pose:analysis"))
    // The assistant: cloud providers and models on the phone, chat, experts, memory, settings.
    implementation(libs.aikit)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.video)
    implementation(libs.camera.view)
    implementation(libs.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}
