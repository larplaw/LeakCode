# Default AGP/R8 behaviour plus keeps needed by the persisted session archive.
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep,allowobfuscation class dev.leakcode.core.session.** { *; }

# Tink (pulled in by security-crypto) references compile-only errorprone annotations.
-dontwarn com.google.errorprone.annotations.**


# Shizuku loads UserServiceHost reflectively in its privileged process.
-keep class dev.leakcode.core.shizuku.UserServiceHost { *; }
-keep class dev.leakcode.core.shizuku.IUserService { *; }
-keep class dev.leakcode.core.shizuku.IUserService$Stub { *; }
-keep class dev.leakcode.core.shizuku.IUserService$Stub$Proxy { *; }
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# WireGuard backend is referenced from the merged manifest and via JNI.
-keep class com.wireguard.** { *; }
-dontwarn com.wireguard.**
