# Myoframe

Workout tracker that shows what the body does during an exercise: exercise library with a
muscle map (working and stretched muscles), in-app video recording, and on-device pose
analysis of technique.

Status: early development. Native Android, Kotlin + Jetpack Compose, MediaPipe Pose
Landmarker on device. No account, no telemetry; video never leaves the phone.

The assistant is optional. It answers through a cloud provider with the user's own key, or
with a model downloaded to the phone, without internet; the user chooses in the settings.

## Build

Requirements: JDK 17+ (Gradle downloads Java 25 for the build itself), Android SDK with platform 37.

The assistant library is a separate repository, expected next to this one (`../android-ai-kit`).

    ./gradlew :app:assembleDebug

## License

GPL-3.0-or-later, see [LICENSE](LICENSE) and [NOTICE](NOTICE) (includes an app-store
exception under GPL section 7 and third-party attributions).
