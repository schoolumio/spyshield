# SQLCipher JNI
-keep class net.zetetic.database.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.spyshield.app.**$$serializer { *; }
-keepclasseswithmembers class io.spyshield.app.** { kotlinx.serialization.KSerializer serializer(...); }
