# kotlinx.serialization: keep generated serializers for the engine's models.
-keepclassmembers class app.kasrazen.** { *** Companion; }
-keepclasseswithmembers class app.kasrazen.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class app.kasrazen.**$$serializer { *; }

# LiteRT: the native layer calls back into these classes by name.
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn com.google.ai.edge.**
# LiteRT's classic Interpreter (the photo router and the dish recognizer) lives in org.tensorflow.lite; its JNI looks classes up by name.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# WorkManager's Room database (pulled in transitively): Room finds *_Impl by name.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# ML Kit: bundled barcode/text and Play-services labeling each ship shaded "zz" internals; R8 class merging across
# them crashed the scanner. Keep them as shipped.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_** { *; }
