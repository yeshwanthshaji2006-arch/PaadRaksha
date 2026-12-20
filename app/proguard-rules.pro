# LiteRT (TensorFlow Lite successor) and LiteRT-LM use JNI; keep the Java/Kotlin classes that native code calls.
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn org.tensorflow.lite.**
-dontwarn com.google.ai.edge.litertlm.**
