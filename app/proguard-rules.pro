# VoxLine R8 / ProGuard keep rules (M16).
# isMinifyEnabled + isShrinkResources are on for release; keep what reflection touches.

# --- Firestore data models (deserialized reflectively via toObject) ---
# They are @Keep-annotated, but keep the package explicitly as a safety net and keep
# their no-arg constructors + property methods.
-keep class com.voxline.app.data.model.** { *; }
-keepclassmembers class com.voxline.app.data.model.** {
  <init>();
  <fields>;
  public *** get*();
  public void set*(***);
}

# --- Firebase / Firestore / Auth / Messaging ---
# The Firebase SDKs ship their own consumer rules; these cover reflection on model
# annotations and keep annotation attributes R8 needs to map Firestore documents.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepnames class com.google.firebase.** { *; }
-keep class com.google.firebase.firestore.** { *; }
-dontwarn com.google.firebase.**

# Google Identity (credential manager / Google ID token)
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.android.libraries.identity.googleid.**

# --- Kotlin coroutines / metadata ---
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# --- Keep @Keep-annotated members everywhere (belt and suspenders) ---
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
  @androidx.annotation.Keep *;
}
