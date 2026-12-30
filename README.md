# Heardnote

**Heardnote is a free, open source voice recorder with transcription for Android that turns speech into text on your phone.** It is a private alternative to Google Recorder: your audio and your transcripts never leave the device, and it runs without Google services.

It keeps the audio of every recording, transcribes it with Parakeet, Whisper or another open model, and plays it back in step with the text.

## TL;DR

- **What it is:** a voice recorder and offline transcription app for Android 8.0 or newer, on 64-bit ARM phones.
- **Privacy first:** speech is transcribed on the phone. The app only goes online to download a speech model, and works offline from then on.
- **Without Google services:** nothing in it depends on Google Play Services or Firebase, and you don't sign in anywhere.
- **Transcription languages:** 25 European languages with the recommended model, Parakeet Ultra, and around 100 with Whisper. See [the full list](#transcription-languages).
- **App languages:** English and Spanish.
- **Your files stay yours:** recordings are M4A files in `Documents/Voice Notes`, about 30 MB per hour, and they stay there if you uninstall the app.
- **License:** GPL-3.0 or later, based on [Scrib](https://github.com/23rd/Scrib).

## Screenshots

<table>
  <tr>
    <td><img src="docs/screenshots/recordings.png" width="180" alt="Heardnote's list of recordings, with the start of each transcript and a sound wave"></td>
    <td><img src="docs/screenshots/transcript.png" width="180" alt="A recording playing in step with its transcript"></td>
    <td><img src="docs/screenshots/wave.png" width="180" alt="Player showing the sound wave of a recording"></td>
    <td><img src="docs/screenshots/editor.png" width="180" alt="Editor to crop a recording or remove a part of it"></td>
    <td><img src="docs/screenshots/models.png" width="180" alt="Speech models grouped by language, with Parakeet recommended"></td>
  </tr>
  <tr>
    <td align="center">Recordings</td>
    <td align="center">Transcript</td>
    <td align="center">Sound wave</td>
    <td align="center">Editor</td>
    <td align="center">Speech models</td>
  </tr>
</table>

## Install

**Download `Heardnote-0.4.0.apk` from the [latest release](https://github.com/itsalexgranados/heardnote-app/releases/latest)**, or add this repository to [Obtainium](https://github.com/ImranR98/Obtainium) to get updates. It needs Android 8.0 or newer on a 64-bit ARM phone, plus room for a speech model (486 MB for Parakeet Ultra, the recommended one).

### Verify your download

**Every official Heardnote APK is signed with the same key.** You can check it with [AppVerifier](https://github.com/soupslurpr/AppVerifier) by pasting this into it:

```
com.alexgranados.heardnote
79:2D:F7:79:87:C5:27:FF:84:03:90:FD:C8:F4:50:75:08:AD:3D:6F:B3:3A:F8:9F:00:A7:9C:DD:38:45:F9:52
```

Or on a computer, with the Android SDK's build tools:

```sh
apksigner verify --print-certs Heardnote-0.4.0.apk
```

The `SHA-256 digest` line must read `792df77987c527ff840390fdc8f4507508ad3d6fb33af89f00a79cdd3845f952`. If it doesn't, don't install that APK.

## Features

- **Record:** pause and resume, and read the text as you speak or once you finish. The microphone writes to disk first, so a slow, failed or cancelled transcription never costs any audio, and a recording cut short by a crash is recovered.
- **Listen and read:** tap a sentence to hear it, follow the text as it plays, or switch to the sound wave. The playback speed can be changed.
- **Transcribe files:** pick audio or video on the phone, or share it from another app. Transcribed files have their own list.
- **Search:** find a recording by its name or by what was said.
- **Edit:** crop a recording or remove any part, and the text is cut to match. The result is always saved as a copy.
- **Organize:** recordings are grouped by month, with favorites, a filter for the ones without text, and a dot on new transcripts.
- **Use your own folder:** choose where recordings are kept. Audio that is already there is listed too.

## Privacy

**Heardnote is built around privacy: your recordings and their text stay on your phone.** It has no servers of its own.

- **What it uses the internet for:** downloading the speech model you choose, and a small one that finds where there is speech, from [Hugging Face](https://huggingface.co). Your audio is never part of that request.
- **Google services:** none. The app doesn't use Google Play Services, Firebase or Google's speech recognition.
- **Backups:** Android's automatic cloud backup is turned off for the app.
- **Microphone:** it is used only while you record, and released while a recording is paused.

## Languages

### App languages

**The app is available in English and Spanish.** It follows the language of your phone.

### Transcription languages

**The language of the app and the language of your recordings are separate: you can transcribe any language the model you choose understands.** Models are downloaded inside the app and can be changed at any time.

| Model | Languages | Download |
|---|---|---|
| **Parakeet Ultra** (recommended) | **25 European languages** | 486 MB |
| Parakeet Multilingual | The same 25 European languages | 485 MB |
| Whisper Large v3 Turbo | Around 100 | 874 MB |
| Whisper Medium | Around 100 | 823 MB |
| Whisper Small | Around 100 | 264 MB |
| Whisper Base | Around 100 | 82 MB |
| Whisper Tiny | Around 100 | 44 MB |
| Nemotron Streaming | 28 | 496 MB |
| Canary Flash | English, German, Spanish and French | 139 MB |
| SenseVoice Small | Chinese, Cantonese, English, Japanese and Korean | 146 MB |
| GigaAM v3 | Russian | 182 MB |
| Parakeet English | English | 90 MB |
| Whisper Small, Base and Tiny (English) | English | 44 to 264 MB |
| Moonshine Tiny and Tiny Live | English | 35 and 50 MB |

**Parakeet Ultra and Parakeet Multilingual:** Bulgarian, Croatian, Czech, Danish, Dutch, English, Estonian, Finnish, French, German, Greek, Hungarian, Italian, Latvian, Lithuanian, Maltese, Polish, Portuguese, Romanian, Russian, Slovak, Slovenian, Spanish, Swedish and Ukrainian.

**Nemotron Streaming:** Arabic, Bulgarian, Chinese, Croatian, Czech, Danish, Dutch, English, Estonian, Finnish, French, German, Hindi, Hungarian, Italian, Japanese, Korean, Norwegian, Polish, Portuguese, Romanian, Russian, Slovak, Spanish, Swedish, Turkish, Ukrainian and Vietnamese.

<details>
<summary><b>Whisper: all the languages</b></summary>

Afrikaans, Albanian, Amharic, Arabic, Armenian, Assamese, Azerbaijani, Bangla, Bashkir, Basque, Belarusian, Bosnian, Breton, Bulgarian, Burmese, Cantonese, Catalan, Chinese, Croatian, Czech, Danish, Dutch, English, Estonian, Faroese, Finnish, French, Galician, Georgian, German, Greek, Gujarati, Haitian Creole, Hausa, Hawaiian, Hebrew, Hindi, Hungarian, Icelandic, Indonesian, Italian, Japanese, Javanese, Kannada, Kazakh, Khmer, Korean, Lao, Latin, Latvian, Lingala, Lithuanian, Luxembourgish, Macedonian, Malagasy, Malay, Malayalam, Maltese, Māori, Marathi, Mongolian, Nepali, Norwegian, Norwegian Nynorsk, Occitan, Pashto, Persian, Polish, Portuguese, Punjabi, Romanian, Russian, Sanskrit, Serbian, Shona, Sindhi, Sinhala, Slovak, Slovenian, Somali, Spanish, Sundanese, Swahili, Swedish, Tagalog, Tajik, Tamil, Tatar, Telugu, Thai, Tibetan, Turkish, Turkmen, Ukrainian, Urdu, Uzbek, Vietnamese, Welsh, Yiddish and Yoruba.

Accuracy varies a lot between them. The larger the model, the better it does with less common languages.

</details>

### Which model should I choose?

**Parakeet Ultra for European languages, and Whisper for everything else.** Parakeet needs a phone with about 6 GB of memory. With less, the app suggests a smaller Whisper model.

| | Parakeet Ultra | Whisper Large v3 Turbo |
|---|---|---|
| Time for 32 seconds of audio | **15 s** | 104 s |
| Word errors in English | **4.3%** | 4.4% |
| Word errors in Spanish | 3.1% | 3.1% |
| Languages | 25 | **Around 100** |
| Download | **486 MB** | 874 MB |

Times are our own test on a moto g54 5G with synthetic Spanish speech, 26 December 2026. The Parakeet time is from Parakeet Multilingual, which ran at the same speed as Parakeet Ultra on that phone. Word errors are for the FLEURS test set with 8-bit models, as published by [transcribe.cpp](https://github.com/handy-computer/transcribe.cpp/tree/main/docs/models).

## Heardnote vs Google Recorder

**Heardnote brings the idea of Google Recorder, a recorder whose text you can read, search and play, to Android phones that aren't Pixels, as open source.**

| | Heardnote | Google Recorder |
|---|---|---|
| Open source | **Yes (GPL-3.0 or later)** | No |
| Phones | **Android 8.0 or newer, 64-bit ARM** | [Google Pixel](https://support.google.com/pixelphone/answer/16267698?hl=en) |
| Choice of speech model | **Yes** | No |
| Transcribes on the phone | Yes | Yes |
| Search in transcripts | Yes | Yes |
| Summaries | No | **Yes, on Pixel 8 and newer** |
| Price | Free | Free |

**Conclusion:** on a Pixel with Google's apps, Google Recorder already does the basics and adds summaries. For any other Android phone, or if you prefer an open source app without Google services, use Heardnote.

## Common mistakes

- **The transcript is in the wrong language.** *Problem:* the model is guessing the language. *Solution:* choose yours in Settings → Transcription options → Language you speak most.
- **English words in a transcript in another language.** *Problem:* Parakeet can slip into English in long recordings. *Solution:* choose your language in the same place, or use Whisper Large v3 Turbo.
- **Transcribing is slow.** *Problem:* the largest models are heavy for a phone. *Solution:* use Parakeet or a smaller Whisper model.
- **Old recordings don't show up.** *Problem:* they are in another folder, or Android hides them until you allow access. *Solution:* choose their folder in Settings → Recordings folder, or allow access in Settings → Show other audio in this folder.

## FAQ

### Is there a Google Recorder alternative for phones that aren't Pixels?

**Yes: Heardnote.** It records, transcribes on the phone, and lets you search and play the text on Android 8.0 or newer. It is free and open source.

### Does Heardnote work offline?

**Yes, once a speech model is downloaded.** Recording, transcribing, searching and editing all happen on the phone.

### Does Heardnote need Google Play Services?

**No.** It has no dependency on them, so it doesn't need them on phones that come without Google.

### Can it transcribe audio files and voice messages?

**Yes.** Choose the files in the Transcribe tab, or share them to Heardnote from another app. It takes audio and video, one file or several at once.

### Is it a Whisper app for Android?

**Yes, and it also runs other models.** You can choose Whisper from Tiny to Large v3 Turbo, or Parakeet, Nemotron, Canary, SenseVoice, GigaAM and Moonshine.

### Where are my recordings saved?

**In `Documents/Voice Notes`, as M4A files, with their texts in a `Transcripts` folder inside.** You can choose another folder. Before Android 11, recordings stay inside the app until you choose one.

## Building

You need JDK 17, Android SDK 35, NDK 27 and CMake 3.22.

```sh
git clone --recurse-submodules https://github.com/itsalexgranados/heardnote-app.git
cd heardnote-app
./gradlew :app:assembleDebug
```

`-Pndk=<version>` and `-PbuildTools=<version>` use other installed versions of those tools.

New code lives in `app/src/heardnote`. The rest comes from Scrib. The build applies `app/src/main/jni/transcribe/spoken-language.patch` to transcribe.cpp, so that Parakeet can be told which language to expect.

## Donate

**Heardnote is free and open source, because privacy only works when anyone can check the code.** If it's useful to you, you can support its development:

**Monero (XMR)**

```
42W62vgtk2B5xTACMtnTYp4wRVy1bU8C7KdsKN1NATUXC5iqQN6gtZ1T7H42BKHGDqTThUc1Rp8dTAgVR1XJnpRpU5boZL9
```

**Bitcoin (BTC)**

```
bc1qdm2gkyg0fksqwtpmqx23a6zrjqwmu3vakjuctk
```

## Based on Scrib

**Heardnote is a modified version of [Scrib](https://github.com/23rd/Scrib) by 23rd, started on 25 December 2026 from Scrib 0.46.** Scrib is an offline transcription app, and Heardnote still relies on its transcription engine, its model downloads and its model catalog. Its full history is kept in this repository.

Much of the rest has changed:

- It is now a recorder. Scrib deletes the audio once it has the text; Heardnote keeps it, plays it and edits it.
- The list of recordings, the player, the editor, the search, the sound waves, the welcome and the design are new.
- Scrib's voice keyboard, its transcription service for other apps, benchmarks, noise removal and floating dock are gone, and so are its Max and Remote versions.

Heardnote is a separate project. Please report its problems here, not to Scrib.

## License

**Heardnote is [GPL-3.0 or later](LICENSE), the same as Scrib.** Copyright 23rd and the Scrib contributors; changes for Heardnote, Alex Granados.

Speech runs on [transcribe.cpp](https://github.com/handy-computer/transcribe.cpp) and [ggml](https://github.com/ggml-org/ggml), both MIT. The speech models are not part of this repository or of the app. Each one is downloaded when you choose it, under its own license. Copies of four of them are kept as a [backup](backup-models/README.md):

| Model | Made by | License |
|---|---|---|
| Whisper | OpenAI | MIT |
| Parakeet TDT 0.6B v3 and TDT CTC 110M | NVIDIA | CC BY 4.0 |
| Parakeet Ultra | Moondream from NVIDIA Parakeet | CC BY 4.0 |
| Canary 180M Flash | NVIDIA | CC BY 4.0 |
| Nemotron 3.5 ASR Streaming 0.6B | NVIDIA | OpenMDW 1.1 |
| SenseVoice Small | FunAudioLLM | FunASR Model License |
| GigaAM v3 | ai-sage | MIT |
| Moonshine Tiny and Streaming Tiny | Useful Sensors | MIT |
| Silero VAD | Silero Team | MIT |

Links to every model and license, and the notices of the libraries, are in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) and in the app, in Settings → Open source licenses.
