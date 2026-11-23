# Keep Kotlin metadata and coroutines
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Zip4j
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**

# Junrar
-keep class com.github.junrar.** { *; }
-dontwarn com.github.junrar.**
-dontwarn org.slf4j.**

# Apache Commons Compress & XZ
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.**
-dontwarn com.github.luben.zstd.**

# NanoHTTPD
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**

# Built-in FinderX FTP & WebFS Servers
-keep class com.finderx.app.data.network.FtpServerEngine { *; }
-keep class com.finderx.app.data.network.FtpServerEngine$** { *; }
-keep class com.finderx.app.data.network.WebFsServerEngine { *; }
-keep class com.finderx.app.data.network.WebFsServerEngine$** { *; }
-keep class com.finderx.app.data.model.** { *; }

# Remote Network Clients
-keep class org.apache.commons.net.** { *; }
-dontwarn org.apache.commons.net.**
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn org.ietf.jgss.**
-keep class jcifs.** { *; }
-dontwarn jcifs.**
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn javax.servlet.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Security Crypto / Tink
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# Media3 & ZXing
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class com.google.zxing.** { *; }

# Optional desktop/JVM-only classes referenced by jsch, jcifs-ng, commons-compress, okhttp, junrar
-dontwarn javax.security.auth.**
-dontwarn java.lang.management.**
-dontwarn com.sun.jna.**
-dontwarn org.newsclub.**
-dontwarn com.jcraft.jzlib.**
-dontwarn java.beans.**
-dontwarn javax.xml.bind.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn sun.misc.**
-dontwarn java.rmi.**
-dontwarn org.apache.commons.codec.**
-dontwarn org.apache.commons.io.**
-dontwarn org.osgi.**
-dontwarn org.codehaus.**
-dontwarn javax.annotation.**
-dontwarn javax.crypto.**
-dontwarn java.nio.file.**
