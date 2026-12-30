# Third-party licenses

Heardnote is distributed under the [GPL-3.0 or later](LICENSE). It is a modified version of
[Scrib](https://github.com/23rd/Scrib), copyright 23rd and the Scrib contributors, under the
same license. It also uses the work listed here.

## Speech models

No model is included in this repository or in the app. Each one is downloaded from Hugging Face
when you choose it, and its own license applies to it.

| Model | Made by | License |
|---|---|---|
| [Whisper](https://huggingface.co/openai/whisper-large-v3-turbo) | OpenAI | [MIT](https://github.com/openai/whisper/blob/main/LICENSE) |
| [Parakeet TDT 0.6B v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) | NVIDIA | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Parakeet Ultra](https://huggingface.co/moondream/parakeet-ultra) | Moondream from NVIDIA Parakeet | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Parakeet TDT CTC 110M](https://huggingface.co/nvidia/parakeet-tdt_ctc-110m) | NVIDIA | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Canary 180M Flash](https://huggingface.co/nvidia/canary-180m-flash) | NVIDIA | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Nemotron 3.5 ASR Streaming 0.6B](https://huggingface.co/nvidia/nemotron-3.5-asr-streaming-0.6b) | NVIDIA | [OpenMDW 1.1](https://openmdw.ai/license/1-1/) |
| [SenseVoice Small](https://huggingface.co/FunAudioLLM/SenseVoiceSmall) | FunAudioLLM | [FunASR Model License](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE) |
| [GigaAM v3](https://huggingface.co/ai-sage/GigaAM-v3) | ai-sage | [MIT](https://huggingface.co/ai-sage/GigaAM-v3) |
| [Moonshine Tiny](https://huggingface.co/UsefulSensors/moonshine-tiny) | Useful Sensors | [MIT](https://huggingface.co/UsefulSensors/moonshine-tiny) |
| [Moonshine Streaming Tiny](https://huggingface.co/UsefulSensors/moonshine-streaming-tiny) | Useful Sensors | [MIT](https://huggingface.co/UsefulSensors/moonshine-streaming-tiny) |
| [Silero VAD](https://github.com/snakers4/silero-vad) | Silero Team | [MIT](https://github.com/snakers4/silero-vad/blob/master/LICENSE) |

The files the app downloads are converted and quantized versions of the originals. Whisper comes from
[ggerganov/whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp), Silero VAD from
[ggml-org/whisper-vad](https://huggingface.co/ggml-org/whisper-vad) and the rest from
[handy-computer](https://huggingface.co/handy-computer). The app asks for one exact version of each file and
checks its hash.

Copies of four of those files are kept in the `backup-models` release, in case the originals go away. Their
licenses are in [backup-models/licenses](backup-models/licenses).

Two more models are left out of the normal build:

- [Fritter](https://huggingface.co/Fritter-ASR/Fritter), under CC BY-NC 4.0, which does not allow commercial use. It is
  only offered when the app is built with `-PwithCommunityModels`.
- The ones of [tinyasr](https://github.com/dkaraush/tinyasr), whose code is in
  `app/src/main/jni/tinyasr/vendor` under the GPL-3.0 or later. It is only built with `-PwithTinyAsr`.

## Android libraries

AndroidX, Jetpack Compose, Material 3, Kotlin and the Kotlin coroutines library are under the
[Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0), as are the Material icons.

## libc++

The C++ library of the Android NDK, part of the LLVM Project, under the
[Apache License 2.0 with LLVM Exceptions](https://llvm.org/LICENSE.txt).

## transcribe.cpp

Runs the speech models. Included as a submodule, with the changes in
`app/src/main/jni/transcribe/spoken-language.patch`.

```
MIT License

Copyright (c) 2026 The transcribe.cpp authors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## ggml

The library transcribe.cpp is built on.

```
MIT License

Copyright (c) 2023-2026 The ggml authors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## miniz

Included in transcribe.cpp.

```
Copyright 2013-2014 RAD Game Tools and Valve Software
Copyright 2010-2014 Rich Geldreich and Tenacious Software LLC

All Rights Reserved.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
```

## whisper.cpp

`app/src/main/jni/transcribe/silero_vad.cpp` is a port of its voice detection.

```
MIT License

Copyright (c) 2023-2025 Georgi Gerganov

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
