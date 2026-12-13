# Myoframe release shrinking (R8). Only what reflection, JNI or ServiceLoader needs is kept;
# libraries with their own consumer rules (Room, Hilt, WorkManager, kotlinx-serialization,
# coroutines, Ktor utils, Compose) are not repeated here.

# Readable stack traces in the local crash log (mapping.txt maps them back).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

## MediaPipe Tasks Vision 1.3 ships no consumer rules. The native graph (libmediapipe_tasks_jni.so)
## calls Java classes and methods by name over JNI (packets, callbacks, task runners) and reads
## protobuf-lite options messages by field reflection: keep both packages whole.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
## MediaPipe's Graph logs through Flogger, whose FluentLogger.forEnclosingClass() finds its caller by
## walking the stack for the logger's own class names: obfuscated, it fails with
## "IllegalStateException: no caller found on the stack" in Graph.<clinit>.
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**

## Ktor (used by Koog): the HTTP engine and the JSON extension are discovered with ServiceLoader.
-keep class io.ktor.client.engine.okhttp.OkHttpEngineContainer { *; }
-keep class io.ktor.serialization.kotlinx.json.KotlinxSerializationJsonExtensionProvider { *; }

## Koog ships no rules. Provider wire models are @Serializable (kept by kotlinx-serialization's rules);
## the clients also look up serializers of their DTOs and of the model/provider descriptors through
## reflection-based serializer(KType) inside Ktor content negotiation: keep Koog's model classes.
-keep class ai.koog.prompt.** { *; }
-keep class ai.koog.http.** { *; }
