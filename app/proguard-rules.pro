# Default AGP/R8 behaviour plus keeps needed by the persisted session archive.
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep,allowobfuscation class dev.leakcode.core.session.** { *; }
