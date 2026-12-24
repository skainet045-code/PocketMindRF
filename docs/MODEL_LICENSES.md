# Third-party model notices

## Qwen2.5-3B-Instruct-GGUF (Q4_K_M)

- Source: https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF
- Pinned repository revision: `7dabda4d13d513e3e842b20f0d435c732f172cbe`
- File: `qwen2.5-3b-instruct-q4_k_m.gguf`
- SHA-256: `626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d`
- License: [Qwen Research License Agreement](https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/blob/main/LICENSE)

The Qwen Research License grants rights for **non-commercial purposes only**. Commercial use requires a separate license from Alibaba Cloud. The model weights are not bundled into this repository or APK; the app downloads them only after the user explicitly requests it. The app verifies the downloaded file against the SHA-256 digest above before marking the model as selected.

Required attribution notice for any distribution of Qwen Materials:
> Qwen is licensed under the Qwen RESEARCH LICENSE AGREEMENT, Copyright (c) Alibaba Cloud. All Rights Reserved.

The user is responsible for reviewing and complying with the model license before downloading or using the weights.

## Vosk Russian model

- Source: https://alphacephei.com/vosk/models
- Model: `vosk-model-small-ru-0.22`
- SHA-256 of archive: `961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4`
- The downloader verifies the archive digest before extraction.

## multilingual-e5-small (Q8_0) — optional semantic memory

- Original model: https://huggingface.co/intfloat/multilingual-e5-small
- GGUF conversion: https://huggingface.co/chris-cr/multilingual-e5-gguf
- Pinned conversion revision: `19c01d958e835bc2acb2f71a3670c2a568337a5d`
- File: `multilingual-e5-small-q8_0.gguf` (about 132 MB)
- SHA-256: `0c8121ff78e59b264eff9e4744898d1f870e10387acbacc68a2ba0124a220635`
- License: MIT, as declared by the upstream model and conversion repository.

The conversion repository reports that the Q8_0 vectors closely match the original multilingual E5 model. E5 uses the prefixes `query: ` for searches and `passage: ` for stored memories. The embedding model is downloaded only after an explicit user action, stored in the app-private models directory, and verified by SHA-256. It is not included in the APK. The encoder temporarily replaces the chat model in the single llama.cpp context; the chat model is reloaded for response generation. The model has 384-dimensional vectors and a 512-token input limit.

The conversion is community-produced, not an official release from intfloat. Review both the upstream model card and conversion repository before redistribution.
