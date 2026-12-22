# Default AGP/R8 behaviour plus keeps needed by the persisted session archive.
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep,allowobfuscation class dev.leakcode.core.session.** { *; }

# Tink (pulled in by security-crypto) references compile-only errorprone annotations.
-dontwarn com.google.errorprone.annotations.**
