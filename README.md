# أكلتي (Aklaty)

تطبيق أندرويد مجاني يعمل بالكامل بدون إنترنت لتتبع السعرات والوجبات اليومية بالعامية المصرية، مبني بـ Kotlin وJetpack Compose وMaterial 3 وRoom.

## المميزات

- **واجهة عربية كاملة (`RTL`):** مصممة لسهولة الاستخدام مع وضع الأيقونات الكبيرة والقراءة الصوتية (`TTS`) للسعرات والوجبات المقترحة.
- **قاعدة بيانات مصرية محلية:** أكثر من 280 أكلة ومشروب مصري، مع حساب السكر المضاف للمشروبات بالملعقة الصغيرة أو الكبيرة.
- **الوجبات الجاهزة والمتابعة اليومية:** حفظ وجباتك المتكررة وتسجيلها بضغطة واحدة، مع تتبع البروتين اليومي وشرب المياه (8 أكواب).
- **اقتراحات ذكية بدون إنترنت:** اقتراح وجبات تناسب السعرات المتبقية، وحاسبة سعرات يومية بمعادلة `Mifflin-St Jeor`.
- **ذكاء اصطناعي اختياري (بمفتاحك الخاص):** دعم `Gemini` أو أي مزود متوافق مع `OpenAI` للتسجيل بالصوت أو صورة الطبق والملء التلقائي واقتراح الوجبات. المفتاح يُحفظ مشفّراً على جهازك عبر `Android Keystore` ولا يُضمَّن في النسخة الاحتياطية.
- **نسخ احتياطي محلي:** تصدير واستعادة جميع البيانات محلياً بصيغة `JSON`.

## التشغيل والاختبار

**المتطلبات:** [Android Studio](https://developer.android.com/studio) (أو JDK 17+ مع Android SDK 36).

```bash
# بناء نسخة Debug
./gradlew assembleDebug

# تشغيل اختبارات الوحدة
./gradlew testDebugUnitTest
```

> على Windows، إذا سبّب مسار المجلد الذي يحتوي على أحرف عربية مشكلة مع Gradle أو SDK، اربط المجلد بحرف قرص مؤقت عبر `subst` أو افتح المشروع من مسار بحروف إنجليزية.

## توقيع نسخة الإصدار (Release)

لبناء نسخة إصدار مصغّرة:

```bash
./gradlew assembleRelease
```

بدون إعداد مفتاح توقيع، تُوقَّع نسخة الإصدار تلقائياً بمفتاح التطوير المحلي (مناسبة للتثبيت المباشر على الجهاز). وعند النشر على متجر Google Play، اضبط `KEYSTORE_PATH` (الافتراضي `my-upload-key.jks`) و`STORE_PASSWORD` و`KEY_ALIAS` و`KEY_PASSWORD`.

---

## English Overview

**Aklaty** (`com.ahmedabdelrahman.aklaty`) is an offline-first Arabic-RTL Android app for tracking daily calories and meals in Egyptian Arabic, built with Kotlin, Jetpack Compose, Material 3, Room, and DataStore.

### Key Features

- **Full Arabic-RTL UI** with large-icon accessibility mode and device Text-to-Speech (`TTS`) readouts.
- **280+ Egyptian Foods & Drinks** stored locally, including adjustable added-sugar spoon tracking for drinks.
- **Saved Ready-Made Meals & Daily Tracking** for one-tap logging of recurring meals, daily protein progress, and water intake (8 cups).
- **Offline Smart Suggestions & Calorie Calculator** (`Mifflin-St Jeor`) based on remaining daily calories.
- **Optional BYOK AI** supporting `Gemini` or any `OpenAI`-compatible provider for voice-to-log, snap-to-log (plate photo), auto-fill, and meal coaching. API keys are encrypted on-device via `Android Keystore` and excluded from backups.
- **Local JSON Backup & Restore** with no account or backend required.

### Tech Stack

- Kotlin, Jetpack Compose, Material 3
- Room, DataStore Preferences, OkHttp, Android Keystore
- JUnit, Robolectric, Coroutines Test, Compose UI Test

### Build & Test

```bash
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew testDebugUnitTest
```

Without a release keystore configured, `assembleRelease` falls back to the local debug keystore (suitable for direct personal installation). For Google Play publishing, set `KEYSTORE_PATH` (default `./my-upload-key.jks`), `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. Keystores and APKs are excluded from version control.

---

**تطوير:** أحمد عبد الرحمن — **Developed by:** Ahmed Abdelrahman ([GitHub](https://github.com/drahmedabdulrahman10-alt))

© أحمد عبد الرحمن — جميع الحقوق محفوظة.
