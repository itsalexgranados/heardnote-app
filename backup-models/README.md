# Backup of the speech models

Copies of four of the speech models Heardnote can use, in case their original downloads go away. **The app doesn't use this backup: it downloads the models from Hugging Face.**

The files are too large for a Git repository, so they are attached to the [backup-models release](https://github.com/itsalexgranados/heardnote-app/releases/tag/backup-models). This folder has their hashes and licenses.

| File | Model | Size | Copied from | License |
|---|---|---|---|---|
| `parakeet-tdt-0.6b-v3-Q4_K_M.gguf` | Parakeet TDT 0.6B v3, by NVIDIA | 485 MB | [handy-computer](https://huggingface.co/handy-computer/parakeet-tdt-0.6b-v3-gguf/tree/d8d8c32cb2017c57e5307767343e97870f8a7f53) | [CC BY 4.0](licenses/parakeet-LICENSE.txt), [changes](licenses/parakeet-NOTICE.txt) |
| `ggml-large-v3-turbo-q8_0.bin` | Whisper Large v3 Turbo, by OpenAI | 874 MB | [ggerganov](https://huggingface.co/ggerganov/whisper.cpp/tree/5359861c739e955e79d9a303bcbc70fb988958b1) | [MIT](licenses/whisper-LICENSE.txt) |
| `ggml-base-q8_0.bin` | Whisper Base, by OpenAI | 82 MB | [ggerganov](https://huggingface.co/ggerganov/whisper.cpp/tree/5359861c739e955e79d9a303bcbc70fb988958b1) | [MIT](licenses/whisper-LICENSE.txt) |
| `ggml-silero-v5.1.2.bin` | Silero VAD, by Silero Team | 0.9 MB | [ggml-org](https://huggingface.co/ggml-org/whisper-vad/tree/9ffd54a1e1ee413ddf265af9913beaf518d1639b) | [MIT](licenses/silero-vad-LICENSE.txt) |

They are converted and quantized versions of the original models, copied without changes from the versions linked above, which are the ones the app asks for.

To check them, put `SHA256SUMS` next to the files and run:

```sh
sha256sum -c SHA256SUMS
```
