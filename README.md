# Nivertype

[Polski](README.pl.md)

A Polish and English keyboard for Android. Autocorrect, suggestions and swipe typing all run **on your phone**, and what you type is never sent anywhere by the keyboard.
From the author of the [Nivert](https://github.com/k0k0n/nivert) launcher.

<p align="center">
  <img src="docs/zrzuty/keyboard.png" width="48%" alt="Keyboard with suggestions, dark theme">
  <img src="docs/zrzuty/emoji_en.png" width="41%" alt="Emoji panel with search">
</p>
<p align="center">
  <img src="docs/zrzuty/settings.png" width="36%" alt="Look, sound and vibration settings">
</p>

## Privacy by design
- **No external libraries.** The app contains its own code and the Kotlin standard library, nothing else.
- **Network code in one place.** Internet access is used only for updates. That code lives in the `ota` package and runs in a separate process, away from what you type. A release build fails if network code shows up anywhere else.
- **Checked on every release build:** the exact list of 8 permissions, no logging calls, no debug mode, and the SHA-256 fingerprint of the signing certificate.
- **Signed updates only.** Before installing, the keyboard compares the signature of the new file with its own.
- **Dictionaries, autocorrect and swipe typing work offline.** Learned words stay on the phone and you can view and delete them.
- **Passwords:** no key pop-ups, no suggestions, no learning in password fields.

Voice typing is the one exception to know about: speech is handled by the system's speech service. It runs on the phone by default, but if you turn off "On this phone only (offline)", that service may send the recording to its own server.

Details: [PRIVACY.md](PRIVACY.md). Report vulnerabilities privately as described in [SECURITY.md](SECURITY.md).

## Features
- Polish autocorrect: diacritics, typos, missing spaces and fixes based on neighbouring words
- English typing with its own dictionary and autocorrect; swipe along the space bar to switch, or use both languages at once
- Corrections take into account where exactly your finger landed
- Polish language model that reads the whole sentence and suggests fixes to earlier words, and keeps learning on the phone (can be turned off)
- Swipe typing and next-word suggestions
- Emoji search in Polish and English
- Clipboard history and pinned texts
- Text shortcuts that expand to whole sentences
- One-handed mode, number row, custom keys next to the space bar, adjustable height
- Voice typing from the microphone above the keys, recognized on the phone by default
- The app is in English and Polish and follows the phone's language
- Password-encrypted backup of learned words

## Installation
Android 10 or newer.

1. Download `Nivertype.apk` from the [latest release](https://github.com/k0k0n/nivertype/releases/latest).
2. Open it and allow your browser or file manager to install apps.
3. Open **Nivertype**. A short guide walks you through turning the keyboard on, selecting it and trying it out. You can open it again in Settings → Guide.

The keyboard checks for new versions every few hours, downloads them on Wi-Fi and shows a notification. Tap it to install, or tap “What’s new?” to read the changes first. You can turn checks and downloads off in the app, under **Updates**.

## Reporting bugs
Open an [issue](https://github.com/k0k0n/nivertype/issues/new/choose) in English or Polish with your phone model, Android version and Nivertype version.
Issues are public, so cover anything private in screenshots.

## For developers
Kotlin without Compose, drawn on `Canvas`, `minSdk 29`, `targetSdk 36`, Java 17.

```bash
./gradlew :app:testDebugUnitTest   # logic and key presses, no phone needed
./gradlew :app:lintRelease         # lint errors stop the build
./gradlew :app:assembleDebug       # test APK
```

- `Layout.kt`: key layout, Polish letters, text logic
- `KeyboardView.kt`: look, touch, colors (`Theme`)
- `KeyboardService.kt`: connection to the system and the text field
- `Suggest.kt`, `Neighbors.kt`, `Swipe.kt`: suggestions, autocorrect and swipe typing
- `Touches.kt`, `Aim.kt`, `WordModel.kt`, `ModelLesson.kt`: touch positions, usual finger misses, the language model and what it learns on the phone
- `Habits.kt`, `Mistakes.kt`: typing habits and learning from corrections
- `Lang.kt`: differences between typing languages
- `SetupActivity.kt` and `ui/`: settings
- `res/values` and `res/values-pl`: English and Polish texts, read with `t()`
- `ota/`: updates, the only code that uses the internet

Test screenshots are written to `app/build/obrazy`. Code comments are in Polish.

## Data sources
Word lists are built by the scripts in `tools/`. The files contain words, hashes and counts, not the source texts. A step-by-step description is in the [Polish README](README.pl.md#słownik).

| Files | Built from |
|---|---|
| `slowa.txt` (Polish, about 482,000 words) | [FrequencyWords](https://github.com/hermitdave/FrequencyWords) (Hermit Dave, OpenSubtitles 2018, CC BY-SA 4.0), [Morfeusz/SGJP](http://morfeusz.sgjp.pl) (BSD, `licencje/MORFEUSZ-SGJP.txt`), [wordfreq](https://github.com/rspeer/wordfreq) (Robyn Speer, CC BY-SA 4.0), word counts from [OPUS](https://opus.nlpl.eu) |
| `odmiana.bin` (case, number and gender of Polish words) | [Morfeusz/SGJP](http://morfeusz.sgjp.pl) (BSD, `licencje/MORFEUSZ-SGJP.txt`) |
| `zwroty.txt`, `zwroty_en.txt` (corrections of fixed phrases) | part of the Polish and English rules of [LanguageTool](https://languagetool.org) (Marcin Miłkowski and others, LGPL 2.1 or later, `licencje/LGPL-2.1.txt`) |
| `slowa_en.txt` (English, about 169,000 words) | [SCOWL](http://wordlist.aspell.net) (Kevin Atkinson, `licencje/SCOWL.txt`), FrequencyWords and wordfreq (CC BY-SA 4.0) |
| `czasowniki_en.txt` (forms of English verbs) | `english-pos-dict` from LanguageTool (LGPL 2.1, `licencje/LGPL-2.1.txt`) |
| `pary*.txt`, `kontekst*.bin` (next words and context) | word-pair counts from OPUS: OpenSubtitles v2024 (P. Lison, J. Tiedemann, *OpenSubtitles2016: Extracting Large Parallel Corpora from Movie and TV Subtitles*, LREC 2016) and NLLB v1 |
| `model.bin` (Polish language model) | trained with `tools/model_*.py` on OpenSubtitles v2024 and NLLB v1 from OPUS |
| `emoji_pl.txt`, `emoji_en.txt` | [Unicode CLDR](https://github.com/unicode-org/cldr) (Unicode License v3, `licencje/UNICODE-LICENSE.txt`), flag names added by hand |

## License
Code: [GPL-3.0](LICENSE). Word lists (`slowa*.txt`, `pary*.txt`, `kontekst*.bin` and the `.txt` files in `tools/`): [CC BY-SA 4.0](licencje/CC-BY-SA-4.0.txt).
Other license texts are in [`licencje`](licencje).
