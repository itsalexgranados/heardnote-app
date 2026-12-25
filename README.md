# Heardnote

An Android voice recorder that keeps your audio, transcribes it on the phone and
plays it back in step with the text. Nothing is uploaded: the app only goes
online to download a speech model.

This is a modified version of [Scrib](https://github.com/23rd/Scrib) by 23rd,
started on 2026-12-25 from Scrib 0.46. Scrib does the hard part, the on-device
transcription, and its repository documents that part.

## What this fork changes

- The audio of every recording is kept. Scrib deletes a recording once it has its
  text.
- Files you transcribe have their own list, just like the recordings, and leave a
  light copy of their sound in a `Transcribed audios` folder inside the one for
  recordings. A setting keeps only the text instead.
- Finished recordings go to `Documents/Voice Notes`, or to the folder you choose in
  the settings, with their texts in a `Transcripts` folder inside. They stay there
  if the app is uninstalled. Audio that is already in the folder is listed too.
  Before Android 11 recordings stay inside the app until you choose a folder.
- The microphone writes to disk first and the model reads from there, so a slow,
  failed or cancelled transcription never costs any audio. A recording cut short
  by a crash is recovered the next time the app opens.
- Each recording has a player: tap a sentence to hear it, follow the text as it
  plays, or switch to the sound waves.
- Recordings can be cropped, or have any part removed, and the text is cut to
  match. The result is always saved as a new recording.
- The app opens on your recordings, grouped by month, with a search over names and
  texts. You can show only your favorites or the ones without text yet.
- It only does what a recorder needs. Scrib's voice keyboard, its transcription
  service for other apps, benchmarks, noise removal and floating dock are gone, and
  so are its Max and Remote versions.
- The app is in English and Spanish. Speech is still transcribed in every language
  the chosen model understands.
- A recording can be paused and resumed, and the microphone is released meanwhile.
- A short welcome suggests a speech model for your language and your phone, which
  is Parakeet when there is enough memory for it, and lets you pick another.
- The app has its own icon and colors.
- Android's automatic cloud backup is off, so recordings stay on the phone.

Recordings are saved as M4A (AAC), about 30 MB per hour. Files you
transcribe are copied that way too, unless they are already about that small.

## Building

You need JDK 17, Android SDK 35, NDK 27 and CMake 3.22.

```sh
git clone --recurse-submodules <repo-url>
./gradlew :app:assembleDebug
```

`-Pndk=<version>` and `-PbuildTools=<version>` use other installed versions of
those tools.

New code lives in `app/src/heardnote`. The rest comes from Scrib. The build applies
`app/src/main/jni/transcribe/spoken-language.patch` to transcribe.cpp, so that Parakeet
can be told which language to expect.

## License

[GPL-3.0 or later](LICENSE), the same as Scrib. The speech models run on
[transcribe.cpp](https://github.com/handy-computer/transcribe.cpp) (MIT).
