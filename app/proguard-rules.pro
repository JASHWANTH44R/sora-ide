# sora.ide R8 / ProGuard keep rules

# Preserve JNI bridge class and every native method bound from libsora_core.so
-keep class com.sora.ide.NativeCore {
    native <methods>;
    *;
}

# Preserve Android components and Parcel/Bundle/Keep-annotated types
-keep public class com.sora.ide.SoraApplication
-keep public class com.sora.ide.MainActivity
-keep public class com.sora.ide.BuildService
-keep public class com.sora.ide.TerminalService
-keep public class com.sora.ide.AgentService
-keep public class com.sora.ide.AppLogReceiver
-keep @androidx.annotation.Keep class * { *; }

# Keep Termux JNI callbacks used by libtermux.so
-keep class com.termux.terminal.** { *; }
-keep class com.termux.view.** { *; }

# Keep sora-editor & TextMate reflection/serialization classes
-keep class io.github.rosemoe.sora.** { *; }
-keep class org.eclipse.tm4e.** { *; }
-dontwarn org.eclipse.tm4e.**
-dontwarn io.github.rosemoe.sora.**
-dontwarn com.termux.**
-dontwarn org.joni.**
-dontwarn org.jcodings.**

# Preserve org.json compatibility and stack trace line numbers for Diagnostics
-keep class org.json.** { *; }
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
