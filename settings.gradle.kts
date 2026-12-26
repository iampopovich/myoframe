pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content { includeGroup("com.github.iampopovich") }
        }
    }
}

rootProject.name = "Myoframe"
include(":app")
include(":pose:analysis")
// Optional, for working on the assistant library together with the app: aikit.dir in local.properties points to a clone
// of android-ai-kit, which then replaces the released version from gradle/libs.versions.toml.
java.util.Properties().apply { file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load) }
    .getProperty("aikit.dir")?.let { dir ->
        includeBuild(dir) {
            dependencySubstitution { substitute(module("com.github.iampopovich:android-ai-kit")).using(project(":aikit")) }
        }
    }
