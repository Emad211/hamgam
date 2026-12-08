<div dir="rtl">

# همگام · Hamgam

**متن، همگام با صدای تو.**
تله‌پرامپتر صوتی اندروید برای تولیدکننده‌های محتوا: روی اینستاگرام، تیک‌تاک یا دوربین گوشی شناور می‌ماند و با هر کلمه‌ای که می‌گویی، متن را جلو می‌برد. لازم نیست چیزی حفظ کنی.

ساخته‌ی **عماد کریمی** · [@emad_builds_systems](https://instagram.com/emad_builds_systems)

- **فارسی و انگلیسی:** برای هر دو زبان، تشخیص گفتار آفلاین داخل خود اپ است. اپ اجازه‌ی اینترنت ندارد و صدایت از گوشی بیرون نمی‌رود.
- **دنبالت می‌کند:** اگر جمله‌ای را دوباره بگویی، متن برمی‌گردد. اگر پاراگرافی را جا بیندازی، خودش پیدایت می‌کند. مکث و حرف اضافه متن را جابه‌جا نمی‌کند.
- **روی دوربین:** پنجره‌ی شناور زیر دوربین جلو می‌نشیند. حالت قفل لمس را به دکمه‌های دوربین می‌رساند و حالت افقی هم دارد.
- **کنترل:** ریموت بلوتوث، دکمه‌های صدا، اسکرول زمان‌دار، شمارش معکوس و حالت آینه‌ای.
- **متن‌ها:** وارد کردن از Word، PDF، Markdown و متن ساده. `[توضیح صحنه]` روی صفحه دیده می‌شود ولی منتظر خواندنش نمی‌ماند.
- **قابل توسعه:** مدل گفتار خودت را جایگزین کن (پایین‌تر را ببین) یا زبان تازه اضافه کن.

</div>

## Hamgam (English)

A voice-following teleprompter for Android creators, made by **Emad Karimi**. It floats over Instagram, TikTok or the
camera and scrolls your script as you speak, fully offline, in **Persian and English**.

### Install
Download the APK from Releases (arm64, Android 10+). Then open the app, allow the microphone and turn on the Hamgam
accessibility service (it lets the app hear you while another app records).

### Build
```powershell
.\gradlew.bat assembleRelease   # downloads the models (pinned, SHA-256 checked) on the first build
```
JDK 17 and the Android SDK (platform 36). Release signing: `tools/studio/make-release-key.ps1` (one time).

### Make it yours
- **Your own speech model:** put any [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) streaming model (`tokens.txt` and
  `.onnx` files: a transducer, or a NeMo / Zipformer2 CTC) in `Android/data/com.emadbuilds.hamgam/files/models/fa` (or `en`).
  It replaces the built-in model. An optional `model.json` holds `{"label": "...", "type": "zipformer2_ctc"}`.
  See `app/src/main/java/com/olerast/suflyor/speech/CustomModels.kt`.
- **A new language:** write its word rules (copy `WordNorm.FA` in `script/WordNorm.kt`), add it to `script/SpeechLang.kt`,
  give it a model in `speech/SherpaAsr.kt`, and add a tracker stress test (`TrackerStressTest.kt`).
- **Scripts from a PC:** `tools/studio/push-script.ps1 script.md` copies a script to the phone over adb. A script
  with the same title is replaced.

### Credits and licenses
Hamgam is free software under the **GPL-3.0**, built on [Suflyor](https://github.com/olerast67/voice-teleprompter-android)
by olerast67 (GPL-3.0). Speech: sherpa-onnx (Apache-2.0). The Persian model is
[Shenava Koochik](https://huggingface.co/Reza2kn/Shenava-Koochik-v1.0) by Reza2kn (**CC BY-NC 4.0, non-commercial**).
The English model is icefall's LibriSpeech Zipformer (Apache-2.0). The typeface is
[Vazirmatn](https://github.com/rastikerdar/vazirmatn) (OFL). Full list: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
