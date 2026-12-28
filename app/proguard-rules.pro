# Libraries ship their own consumer rules; add app rules here only when a release build needs them.

# Bundled ML Kit creates components by reflection and is called back from native code. Without these rules
# recognition fails in the minified build only.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.libraries.vision.** { *; }
-keep class com.google.android.gms.vision.** { *; }
-keepclassmembers class * extends com.google.android.gms.internal.mlkit_vision_text_common.** { <fields>; }

# Credential Manager loads its Play services provider by name.
-keep class androidx.credentials.playservices.** { *; }
