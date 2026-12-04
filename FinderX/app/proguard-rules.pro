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

# Shizuku API & Privileged UserService
-keep class rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-keep class com.finderx.app.data.local.IShizukuFileService { *; }
-keep class com.finderx.app.data.local.IShizukuFileService$** { *; }
-keep class com.finderx.app.data.local.ShizukuFileUserService { *; }

# Built-in FinderX FTP & WebFS Servers
-keep class com.finderx.app.data.network.FtpServerEngine { *; }
-keep class com.finderx.app.data.network.FtpServerEngine$** { *; }
-keep class com.finderx.app.data.network.FtpProtocol { *; }
-keep class com.finderx.app.data.network.FtpProtocol$** { *; }
-keep class com.finderx.app.data.network.FtpTlsCertificateManager { *; }
-keep class com.finderx.app.data.network.FtpTlsCertificateManager$** { *; }
-keep class com.finderx.app.data.network.WebFsServerEngine { *; }
-keep class com.finderx.app.data.network.WebFsServerEngine$** { *; }
-keep class com.finderx.app.data.network.WifiShareEngine { *; }
-keep class com.finderx.app.data.network.WifiShareEngine$** { *; }
-keep class com.finderx.app.data.network.WifiShareState { *; }
-keep class com.finderx.app.data.network.WifiShareState$** { *; }
-keep class com.finderx.app.data.network.WifiShareMode { *; }
-keep class com.finderx.app.data.network.ShareQueueItem { *; }
-keep class com.finderx.app.data.network.ShareQueueItemProgress { *; }
-keep class com.finderx.app.data.network.NearbyShareDevice { *; }
-keep class com.finderx.app.data.network.PairedDevice { *; }
-keep class com.finderx.app.data.network.PairingAuthCrypto { *; }
-keep class com.finderx.app.data.network.PairingAuthCrypto$** { *; }
-keep class com.finderx.app.data.cloud.** { *; }
-keep class com.finderx.app.data.model.** { *; }
-keep class androidx.browser.** { *; }
-dontwarn androidx.browser.**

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
-keep class com.journeyapps.barcodescanner.** { *; }
-dontwarn com.journeyapps.barcodescanner.**

# Optional desktop/JVM-only classes referenced by jsch, jcifs-ng, commons-compress, okhttp, junrar, tink
-dontwarn javax.security.**
-dontwarn javax.xml.**
-dontwarn org.w3c.**
-dontwarn org.xml.**
-dontwarn java.lang.management.**
-dontwarn java.lang.invoke.**
-dontwarn java.net.http.**
-dontwarn com.sun.**
-dontwarn sun.**
-dontwarn jdk.**
-dontwarn org.newsclub.**
-dontwarn com.jcraft.jzlib.**
-dontwarn java.beans.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn java.rmi.**
-dontwarn org.apache.commons.**
-dontwarn org.apache.log4j.**
-dontwarn org.apache.harmony.**
-dontwarn ch.qos.logback.**
-dontwarn com.google.errorprone.**
-dontwarn org.checkerframework.**
-dontwarn org.jetbrains.annotations.**
-dontwarn org.osgi.**
-dontwarn org.codehaus.**
-dontwarn javax.annotation.**
-dontwarn javax.crypto.**
-dontwarn java.nio.file.**
-dontwarn kotlin.jvm.**
-dontwarn module-info
