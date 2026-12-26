# Myoframe

Workout tracker that shows what the body does during an exercise: exercise library with a
muscle map (working and stretched muscles), in-app video recording, and on-device pose
analysis of technique.

Status: early development. Native Android, Kotlin + Jetpack Compose, MediaPipe Pose
Landmarker on device. No account, no telemetry; video never leaves the phone.

The assistant is optional. It answers through a cloud provider with the user's own key, or
with a model downloaded to the phone, without internet; the user chooses in the settings.

## Install

Download the APK from [Releases](https://github.com/iampopovich/myoframe/releases) (Android 9+). A new version installs
over the old one and keeps the data.

## Build

Requirements: JDK 17+ (Gradle downloads Java 25 for the build itself), Android SDK with platform 37.

The assistant is the [android-ai-kit](https://github.com/iampopovich/android-ai-kit) library, its version is in
`gradle/libs.versions.toml`. To change it together with the app, set `aikit.dir` in `local.properties` to a clone.

    ./gradlew :app:assembleDebug

Release: raise `versionName` and `versionCode`, push an annotated tag `vX.Y.Z` whose message is the release notes. CI runs
the tests, signs the APK and publishes the release.

## License

GPL-3.0-or-later, see [LICENSE](LICENSE) and [NOTICE](NOTICE) (includes an app-store
exception under GPL section 7 and third-party attributions).
