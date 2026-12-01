-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# kotlinx.serialization
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.snapmacro.data.remote.**$$serializer { *; }
-keepclassmembers class com.snapmacro.data.remote.** { *** Companion; }
-keepclasseswithmembers class com.snapmacro.data.remote.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.snapmacro.domain.model.**$$serializer { *; }
-keepclassmembers class com.snapmacro.domain.model.** { *** Companion; }
-keepclasseswithmembers class com.snapmacro.domain.model.** { kotlinx.serialization.KSerializer serializer(...); }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Google Tink / ErrorProne compile-only annotations (via androidx.security:security-crypto)
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
