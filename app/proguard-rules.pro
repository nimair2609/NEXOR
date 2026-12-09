# NEXOR Production R8 / ProGuard Rules

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# NEXOR Data Models, Entities, Telecom, Services, and Security
-keep class com.example.data.local.entity.** { *; }
-keep class com.example.data.local.NexorDatabase* { *; }
-keep class com.example.data.model.** { *; }
-keep class com.example.engine.search.** { *; }
-keep class com.example.engine.call.** { *; }
-keep class com.example.telecom.** { *; }
-keep class com.example.service.** { *; }
-keep class com.example.receiver.** { *; }
-keep class com.example.ui.call.** { *; }
-keep class com.example.security.** { *; }

# Room Database & KSP generated classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Moshi & Kotlin Metadata
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep class kotlin.Metadata { *; }

# OkHttp & Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-keepattributes Exceptions
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Google AI Edge LiteRT-LM & Native JNI
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**

# Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.flow.**

# Firebase AI Logic, App Check & Kotlinx Serialization
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.** {
    kotlinx.serialization.KSerializer serializer(...);
}

