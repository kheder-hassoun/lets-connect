# Concentus (pure-Java Opus) and BouncyCastle Ed25519 are used reflection-free,
# but keep BouncyCastle's provider-less crypto classes intact under R8.
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.math.ec.rfc8032.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn io.github.jaredmdobson.concentus.**
