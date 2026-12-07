<div dir="rtl">

# shin

**شبكة «Free Public Wi-Fi» وهمية من جوالك.**
تشغّل نقطة الاتصال، وأي واحد يتصل يطلع له في جواله «تسجيل الدخول إلى الشبكة» ويفتح صفحتك.
يكتب كلمة السر، والنتيجة على حسب اللي كتبه:

| يكتب الضيف | النتيجة |
|---|---|
| كلمة سر غلط | «كلمة السر غير صحيحة. حاول مرة ثانية.» |
| كلمة سر **النكتة** | صفحة نكتة فيها فيديو، وبطاقة «نعرف من أنت» فيها اسم جهازه وموديله ونظامه ومتصفحه وعنوان IP حقه |
| كلمة سر **الإنترنت** | ينفتح النت لكل المتصلين |

ويجيك **إشعار في جوالك كل ما يتصل جهاز**. بدون روت: يكفي تطبيق Shizuku.

> ⚠️ **نسخة تجريبية.** مجرّبة على جوال واحد بس: Galaxy S21 Ultra بأندرويد 15.

## التحميل

**[⬇️ حمّل آخر نسخة من هنا](https://github.com/6ESI/shin/releases/latest)**، وانزل لتحت لقسم Assets وحمّل الملف اللي اسمه يبدأ بـ `shin-` وينتهي بـ `.apk` (حوالي 10 ميغا).

## اللي تحتاجه

- جوال أندرويد **64 بت**، بأندرويد 13 أو أحدث (أندرويد 11 و12 ممكن يشتغل وممكن لا).
- تطبيق [Shizuku](https://shizuku.rikka.app/) نسخة 13.6.0 أو أحدث.
- الجوال متصل بشبكة Wi-Fi (التصحيح اللاسلكي يحتاجها، والنت اللي تشاركه يجي منها).

## التثبيت خطوة بخطوة

1. **فعّل خيارات المطوّر:** الإعدادات ← حول الهاتف ← اضغط «رقم الإصدار» 7 مرات (في سامسونج تلقاه تحت «معلومات البرنامج»).
2. **ثبّت Shizuku** من Google Play وافتحه.
3. **شغّل Shizuku بالتصحيح اللاسلكي:** داخل Shizuku اختار «Start via Wireless debugging» واتبع خطوات الاقتران اللي يشرحها. لما يكتب «Shizuku is running» يعني تمام.
4. **حمّل shin** من [صفحة الإصدارات](https://github.com/6ESI/shin/releases/latest) وافتح الملف. إذا سألك الجوال، اسمح بتثبيت التطبيقات من هذا المصدر.
5. **افتح shin** واسمح له يستخدم Shizuku لما يسألك.
6. **حط كلمات السر:** من إعدادات shin غيّر كلمة سر النكتة (الأصلية `1234`) وحط كلمة سر للإنترنت (إذا تركتها فاضية يبقى النت مقفول).
7. **اضغط «تشغيل»** في shin. يشغّل نقطة الاتصال بنفسه، وصفحتك جاهزة.

**التحديث:** حمّل النسخة الجديدة وثبّتها فوق القديمة، وإعداداتك تبقى.

## كيف يستخدمها الضيف

1. يتصل بنقطة الاتصال حقك.
2. يطلع له في جواله «تسجيل الدخول إلى الشبكة» لحاله. إذا ما طلع، يفتح أي موقع يبدأ بـ `http://`.
3. يكتب كلمة السر ويضغط اتصال.

## وش يسوي، وإيش اللي تجرّب منه

**✅ تجرّب وشغّال:**
- صفحة الدخول تطلع لحالها في جوال أندرويد.
- كلمات السر الثلاث، وفتح النت لكل المتصلين.
- إشعار في جوالك لكل جهاز يتصل.
- الصفحة فاتحة أو داكنة، وعربي أو إنجليزي، على حسب جوال الضيف (وفيها زرين يغيّرها).
- محرر الصفحات: تضيف نص وصور وفيديو بصوت، وترتّب الأجزاء.

**🧪 موجود بس ما تجرّب كفاية:**
- زر «قفل الإنترنت» بعد ما ينفتح.
- قطع جهاز معيّن، ورسالة تطلع لضيف معيّن.
- تغيير اسم الشبكة من التطبيق (في سامسونج).
- ضيوف بالآيفون.

**❌ مستحيل بدون روت:** تحديد سرعة لكل ضيف.

## تنبيه أمني

Shizuku هنا يشتغل عن طريق «التصحيح اللاسلكي». في أندرويد 14 إلى 16، إذا جوالك ما وصله التحديث الأمني اللي يصلح الثغرة CVE-2026-0073، أي واحد متصل بنفس الشبكة (يعني ضيوفك) ممكن يتحكم بجوالك عن طريق التصحيح اللاسلكي.
**لا تخلي ناس ما تعرفهم يتصلون وهو شغّال.**

## الخصوصية

بطاقة «نعرف من أنت» تعرض معلومات يرسلها جوال الضيف بنفسه لأي موقع يفتحه (المتصفح، النظام، عنوان IP، اسم الجهاز). shin ما يرسلها لأي مكان، تبقى في جوالك.
استخدمه للمزح مع أهلك وأصحابك.

## مبني على Shizzi

shin مأخوذ من [Shizzi](https://github.com/carlelieser/shizzi) حق Carlos Santos، تحت رخصة [MIT](LICENSE).
Shizzi هو اللي يخلي نقطة الاتصال تشتغل عن طريق Shizuku بدون روت، وshin زاد عليه صفحة الدخول وكل اللي فوق.

</div>

---

## English

**A fake "Free Public Wi-Fi" from your own phone.** Turn on the hotspot, and
anyone who joins gets their phone's own "Sign in to network" prompt, which
opens your page. What happens next depends on the password they type:

| Guest types | Result |
|---|---|
| a wrong password | "Wrong password. Please try again." |
| the **joke** password | a joke page with a video, and a "We know who you are" card showing their device name, model, system, browser and IP address |
| the **internet** password | the internet opens for everyone connected |

You also get a **notification every time a device joins**. No root: Shizuku is
all it needs.

> ⚠️ **Experimental.** Tested on one phone only: a Galaxy S21 Ultra running Android 15.

### Download

**[Latest release](https://github.com/6ESI/shin/releases/latest)**: under
Assets, download the file named `shin-<version>.apk` (about 10 MB).

### Requirements

- A **64-bit** Android phone on Android 13 or later (11 and 12 may or may not work).
- [Shizuku](https://shizuku.rikka.app/) 13.6.0 or later.
- The phone connected to Wi-Fi (Wireless debugging needs it, and it is the
  internet you share).

### Install

1. **Turn on Developer options:** Settings → About phone → tap "Build number"
   7 times (on Samsung it is under "Software information").
2. **Install Shizuku** from Google Play and open it.
3. **Start Shizuku with Wireless debugging:** in Shizuku, choose "Start via
   Wireless debugging" and follow its pairing steps until it says "Shizuku is
   running".
4. **Install shin** from the [latest release](https://github.com/6ESI/shin/releases/latest).
   Allow installing apps from that source if your phone asks.
5. **Open shin** and let it use Shizuku when asked.
6. **Set the passwords** in shin's settings: change the joke password (default
   `1234`) and set an internet password (left empty, the internet stays closed).
7. **Tap Start.** shin turns the hotspot on itself, and your page is ready.

**Updating:** install the new APK over the old one; your settings stay.

### What works, and how sure we are

- **Tested and working:** the sign-in prompt opening by itself on Android
  guests; the three passwords; opening the internet for everyone; the join
  notification; light/dark and Arabic/English following the guest's phone
  (with buttons to switch); the page editor (text, photos, video with sound).
- **Built, not tested enough:** closing the internet again; cutting one device
  off; a message shown to one guest; renaming the hotspot from the app (on
  Samsung); iPhone guests.
- **Not possible without root:** a speed limit per guest.

### Security

shin runs Shizuku through Wireless debugging. On Android 14 to 16 without the
security update that fixes CVE-2026-0073, anyone on the same network (your
guests) can take over Wireless debugging. **Do not let strangers join while it
is on.**

### Privacy

The "We know who you are" card shows what the guest's phone already sends to
every website it opens (browser, system, IP address, device name). shin sends
none of it anywhere; it stays on your phone. Use it to prank family and
friends.

### Build

Every push to `portal` builds on GitHub Actions
([`.github/workflows/build.yml`](.github/workflows/build.yml)): datapath tests,
unit tests, lint, and a signed release APK. To publish a release: Actions →
Build → Run workflow → tick **release**.

Locally it needs the Android SDK with NDK 27, Go, and gomobile:

```
go install golang.org/x/mobile/cmd/gomobile@latest && gomobile init
./gradlew assembleDebug
```

### Credits and license

shin is a fork of [Shizzi](https://github.com/carlelieser/shizzi) by Carlos
Santos, which does the rootless hotspot routing through Shizuku. shin adds the
sign-in portal and everything above. [MIT](LICENSE).
