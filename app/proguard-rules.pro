# Orvio ProGuard Rules - Production Blindness

# Project Data Models
-keep class com.contextual.navigation.data.** { *; }
-keep class com.contextual.navigation.logic.RouteSegment { *; }
-keep class com.contextual.navigation.logic.LocationSuggestion { *; }

# Supabase & Serialization
-keepattributes *Annotation*, Signature, InnerClasses
-keep class io.github.jan.supabase.** { *; }
-keepnames class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# Ktor & HttpTimeout
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn java.lang.management.**

# Google AI / Generative AI
-keep class com.google.ai.client.generativeai.** { *; }
-dontwarn com.google.ai.client.generativeai.**

# Room
-keep class androidx.room.** { *; }

# OSMDroid
-keep class org.osmdroid.** { *; }

# Proj4J (EPSG:31983 -> WGS84)
-keep class org.locationtech.proj4j.** { *; }
-dontwarn org.locationtech.proj4j.**

# Moto Park & Delivery domain/data models
-keep class com.contextual.navigation.motopark.data.** { *; }
-keep class com.contextual.navigation.motopark.domain.** { *; }
-keep class com.contextual.navigation.delivery.** { *; }

# MediaPipe
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
