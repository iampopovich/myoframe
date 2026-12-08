import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin/JVM: no android.* here (spec 7.2). Tested with plain JUnit on recorded PoseTrack fixtures.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

tasks.test {
    // Private fixtures (real videos of people) live in .local/ and are never committed.
    // The fixture test is skipped when the directory is absent (CI, fresh clones).
    systemProperty("myoframe.fixtures", rootProject.file(".local/datasets/fixtures/private").absolutePath)
    testLogging { events("failed", "skipped"); showStandardStreams = true }
}
