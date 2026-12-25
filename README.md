# NetPulse Router — WE Huawei HG531 V1 Control Suite

تطبيق أندرويد أصلي (Native Kotlin + Jetpack Compose + Material 3) للتحكم الكامل في راوتر **WE Huawei HG531 V1** والراوترات القديمة والجديدة **بدون صفحات ويب** و**بدون الحاجة لمتصفح UC Browser 2012/2013**.

## المميزات الأساسية
1. **محرك TLS قديم مدمج (BouncyCastle JSSE)**: يتصل مباشرة براوترات TLS 1.0 / 1.1 / RSA-CBC / Self-signed certs / Legacy Renegotiation على `https://192.168.1.1` (مع Fallback تلقائي لـ HTTP).
2. **تحكم كامل في الواي فاي وتظبيط السرعة**: اسم الشبكة، الباسورد، رمز QR للمشاركة، إخفاء الشبكة، القناة (1–13)، عرض القناة (`20/40MHz`)، وضع البث (`g/n`)، قوة الإشارة TX Power، أقصى عدد أجهزة، `WMM`، `Short GI` (+11% سرعة)، تشفير `WPA2-AES` النقي (لفتح سرعة 300Mbps بدل قيد 54Mbps)، قفل `WPS`.
3. **إدارة الأجهزة والشبكة**: عرض الأجهزة المتصلة، حظر/سماح بالـ MAC، مسرّع DNS (Cloudflare `1.1.1.1` / Google `8.8.8.8` / Quad9 / AdGuard / WE)، أولوية QoS (متوازن / ألعاب / فيديو / تحميل).
4. **تشخيص خط DSL والنظام**: قراءة SNR / Attenuation / CRC / Max Sync Rate، تقييم حالة الخط بالعربي، تغيير يوزر وباسورد صفحة الأدمن، إعادة تشغيل وتنشيط DSL، كشف تلقائي لنوع الراوتر (HG531 V1 / HG630-DG8045 / ZTE / TP-Link / وضع التجربة).
5. **ربط ذكي مع Antigravity و Gemini عبر MCP + REST API**:
   - خادم MCP مدمج داخل التطبيق يعمل كـ Foreground Service على `http://<IP>:8765/mcp` بحماية Bearer Token.
   - مساعد Gemini AI مدمج داخل التطبيق بـ Function Calling حقيقي لتشخيص البطء وتعديل الراوتر باللهجة المصرية.
   - خادم Python MCP مرفق في `mcp-server/netpulse_mcp.py` للربط من الكمبيوتر مباشرة (Bridge Mode أو Direct HG531 V1 Mode).

## تشغيل الربط مع Antigravity / Gemini CLI
1. افتح التطبيق → تبويب **الذكاء (AI/MCP)** → اضغط **تشغيل خادم MCP**.
2. اضغط **نسخ إعداد MCP** والصقه في إعدادات MCP الخاصة بـ Antigravity أو Gemini CLI.
3. الآن يمكنك قول: *"النت بطيء شيك على الراوتر وسرّعه"*!

## بناء الـ APK يدوياً
```bash
cd android
gradle assembleDebug
```
الناتج: `android/app/build/outputs/apk/debug/app-debug.apk`
