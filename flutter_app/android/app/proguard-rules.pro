# Keep BouncyCastle crypto & TLS 1.0/1.1/SSLv3 providers completely intact
-keep class org.bouncycastle.** { *; }
-keepinterface org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-keep class com.netpulse.netpulse_router.** { *; }
