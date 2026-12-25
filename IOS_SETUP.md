# تثبيت NetPulse راوتر على الآيفون (iPhone) بدون Mac

المشروع الموحد **Flutter (Android + iOS)** موجود داخل مجلد [`flutter_app/`](flutter_app/) ويحتوي على:
- **Android:** جسر **BouncyCastle JSSE** (`LegacyHttpBridge.kt`) لتشغيل `TLS 1.0/1.1` والتشفير القديم على `192.168.1.1`.
- **iPhone (iOS):** جسر **OpenSSL C** (`OpenSSLBridge.m` + `pod 'OpenSSL-Universal'`) لتجاوز حظر آبل في `URLSession` وتشغيل `TLS 1.0/1.1` والتشفير القديم لراوتر **WE Huawei HG531 V1** مباشرةً!

## خطوات استخراج ملف `NetPulseRouter-iOS.ipa` مجاناً (بدون Mac)
1. ارفع مجلد `NetPulseRouter` على مستودع **GitHub** (عام أو خاص).
2. افتح تبويب **Actions** في GitHub — هيشتغل ملف [`.github/workflows/build-ios-and-android.yml`](.github/workflows/build-ios-and-android.yml) تلقائياً على جهاز **macOS**.
3. بعد انتهاء البناء (حوالي 5–7 دقائق)، حمّل الملف الجاهز **`NetPulseRouter-iOS-IPA`** من **Artifacts** (وكذلك `NetPulseRouter-Android-APK` للأندرويد!).

## خطوات التثبيت على الآيفون (مجاناً بدون حساب \$99)
اختر واحدة من الطرق دي:
- **SideStore** أو **AltStore** (الأسهل — يجدد التوقيع تلقائياً كل 7 أيام بدون كمبيوتر بعد أول مرة).
- **Sideloadly** (على Windows أو Mac): اسحب ملف `NetPulseRouter-iOS.ipa` داخل البرنامج، وصل الآيفون بالكابل، واضغط **Start**.
- **Xcode (لو عندك Mac):** افتح `flutter_app/ios/Runner.xcworkspace` بعد `cd flutter_app/ios && pod install` واضغط **Run**.

> عند أول فتح على الآيفون: اسمح بصلاحية **Local Network (الشبكة المحلية)** حتى يتصل التطبيق بـ `192.168.1.1` وبخادم MCP.
