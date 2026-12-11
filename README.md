# Rust Game Booster

تطبيق Android (armeabi-v7a، Android 14، بدون Root): واجهة Kotlin + محرك مراقبة بلغة Rust (`librgb_engine.so`).

## الحصول على APK (الطريقة الموصى بها)
1. أنشئ مستودعاً على GitHub وارفع محتويات هذا المجلد كما هي.
2. افتح تبويب **Actions** ← **Build APK** ← **Run workflow** (يعمل تلقائياً عند كل push).
3. بعد النجاح نزّل الـ artifact باسم `RustGameBooster-apk` وفيه `app-release.apk` و`app-debug.apk`.
4. ثبّت الـ APK (اسمح بالتثبيت من مصدر غير معروف).

الـ workflow يشغّل اختبارات Rust ثم يبني `.so` لـ armeabi-v7a بـ NDK r26 ثم يبني التطبيق، ويتحقق أن الـ APK لا يحوي معماريات أخرى.

## البناء المحلي
`./build.sh` (يحتاج JDK 17 وAndroid SDK 34 وNDK r26 وrustup وGradle 8.7).

## الاستخدام
1. افتح التطبيق وامنح **Draw over other apps** (والإشعارات).
2. اضغط **START OVERLAY**، افتح اللعبة، اضغط الزر العائم (اسحبه لتغيير مكانه؛ يلتصق بالحافة).
3. القائمة الجانبية **Gaming Dashboard**: RAM، الحرارة، CPU، FPS، تحرير الذاكرة، تشغيل الألعاب.

## ما هو حقيقي وما هي حدوده (بدون Root)
| الميزة | المصدر | الحد |
|---|---|---|
| RAM لحظياً | `/proc/meminfo` عبر Rust | متاح دائماً |
| حرارة البطارية | `BatteryManager` | متاحة دائماً |
| حرارة CPU/GPU | `/sys/class/thermal` عبر Rust | كثير من الأجهزة تمنعها عن التطبيقات → تظهر `n/a` |
| خطر الاختناق الحراري | `PowerManager` (status + headroom) | Android 10/11+ حسب الجهاز |
| تردد/حمل CPU | sysfs / `/proc/stat` | غالباً محجوبة في Android 8+ → `n/a` |
| FPS | Choreographer (إيقاع الشاشة) | **ليس FPS اللعبة**؛ FPS لتطبيق آخر يحتاج Root أو ADB |
| تحرير الرام | `killBackgroundProcesses` | يوقف عمليات الخلفية لتطبيقات المستخدم فقط، وقد يعيد النظام تشغيلها |

الواجهة تعرض `n/a` بدل أي رقم وهمي عندما لا يوفّر الجهاز الحساس.
