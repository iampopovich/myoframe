// Cloud LLM library (providers, key storage, connection check, streaming gateway, chat history,
// settings wizard and chat UI). Adapted from ECULense core/ai + feature/aisettings + feature/aichat;
// API shaped after the planned android-ai-kit (ai-core + ai-ui) so the move to its own repo is
// mechanical. No DI framework inside, no INTERNET permission (the host app declares it), no on-device
// runtime (LiteRT comes with a separate module later).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    lint {
        error += "MissingTranslation"
    }
    namespace = "io.github.iampopovich.aikit"
    compileSdk {
        version = release(37)
    }
    defaultConfig {
        minSdk = 28
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.koog.agents)
    // Provider clients of the koog-spring-boot-starter presets (OpenAI and Anthropic come with koog-agents).
    implementation(libs.koog.openrouter)
    implementation(libs.koog.google)
    implementation(libs.koog.deepseek)
    implementation(libs.koog.mistral)
    implementation(libs.koog.ollama)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.markdown.renderer.m3)

    testImplementation(libs.junit)
}
