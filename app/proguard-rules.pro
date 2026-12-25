# A natív kód név szerint éri el ezeket.
-keep class com.freerdp.freerdpcore.** { *; }
-keep class hu.tavasztal.rdp.RdpExt { *; }
-keep class hu.tavasztal.vnc.VncNative { *; }
-keep interface hu.tavasztal.vnc.VncCallbacks { *; }
-keepclassmembers class * implements hu.tavasztal.vnc.VncCallbacks { public *; }

# A JSch az eljárásokat osztálynév szerint tölti be.
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn org.slf4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.newsclub.net.unix.**
-dontwarn com.sun.jna.**
-dontwarn org.ietf.jgss.**
-dontwarn org.bouncycastle.**
