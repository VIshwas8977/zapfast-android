# Keep UniFFI / JNA classes intact for release shrinking
-keep class com.sun.jna.** { *; }
-keep class uniffi.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { *; }
