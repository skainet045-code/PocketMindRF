# PocketMind JARVIS

Локальный Android-ассистент для Samsung Galaxy A15 и других ARM64-устройств.

## Статус

Проект находится в разработке. В репозитории есть Android-оболочка, allowlisted Android tools, Agent Core и первый JNI-мост к llama.cpp. **Сборка native-библиотеки, запуск модели и тестирование на Galaxy A15 пока не подтверждены.** Это не готовый APK.

## Принципы

- Offline-first: inference выполняется локально и не требует облака или платного API.
- Android API используются только через явные разрешения.
- Языковая модель не получает прямого доступа к системе.
- Опасные действия требуют отдельного подтверждения.
- Память и рефлексия — программные механизмы, не человеческое сознание.

## Структура

- `app/` — Android-приложение на Kotlin.
- `app/src/main/java/.../llm/` — Kotlin API для локального inference.
- `native/` — JNI bridge и CMake-конфигурация llama.cpp.
- `core/python/` — локальная память, рефлексия и планирование (пока reference/prototype code).
- `docs/` — архитектура, безопасность и план разработки.

## Локальная модель

- llama.cpp закреплён на upstream commit `7b923e60af99239b876f33c192b736623ab573cf` (release v1.2.0).
- Целевая ABI — `arm64-v8a`; Android NDK `27.2.12479018`; CMake `3.31.6`.
- Первый native build скачивает закреплённый исходный код llama.cpp через CMake FetchContent. После сборки inference не требует интернета.
- GGUF-модель должна находиться в приватном хранилище приложения; модель не включается в Git или APK.
- Kotlin API: `LocalLlmEngine.loadModel(file)`, `generate(prompt)`, `close()`. Вызовы синхронные — выполнять только на worker thread.
- Текущий JNI-прототип использует CPU и greedy sampling; chat templates, потоковая генерация, отмена и UI импорта модели ещё не реализованы.

Подробности и ограничения: [docs/LOCAL_LLM.md](docs/LOCAL_LLM.md).

## Сборка

Открой репозиторий в Android Studio с JDK 17, Android SDK 35, NDK 27.2.12479018 и CMake 3.31.6. Первый native build требует сетевого доступа для загрузки pinned llama.cpp source. Затем запусти конфигурацию app на ARM64-устройстве или эмуляторе.

CI запускает Python-тесты и Android debug build. До успешного CI и теста на физическом устройстве сборку нельзя считать проверенной.

## Лицензии моделей

Перед выбором или распространением GGUF проверь лицензию конкретного checkpoint, условия перераспространения, tokenizer/chat template и checksum. Не включай большие файлы моделей в Git.

## Безопасность

Не добавляй в репозиторий пароли, API-ключи, токены, личные записи или дампы памяти. См. [SECURITY.md](SECURITY.md).
