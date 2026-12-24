# Architecture

## Layers

1. Presentation: Android Activity/UI and voice interaction.
2. Agent orchestration: intent interpretation, planning, permission checks.
3. Tool boundary: typed, allowlisted Android capabilities.
4. Local intelligence: optional GGUF model through llama.cpp.
5. Memory: SQLite-backed memories, experiences, goals, reflections.
6. Verification: inspect tool results before claiming an action succeeded.

## Current implementation

- Android shell and a small allowlisted tool executor.
- Python SQLite memory core and rule-based reflection.
- Offline dream-analysis prototype.
- Local model interface and native llama.cpp integration are not wired yet.

## Safety boundaries

The LLM is an untrusted planner, not an authority. It cannot directly access Android APIs, filesystem paths, arbitrary intents, or shell execution. The app validates every proposed tool call and requests user confirmation when appropriate.

## Device target

Initial target: Samsung Galaxy A15, 8 GB RAM, Helio G99, ARM64. Performance and background microphone behavior must be measured on-device. Android and One UI may restrict background microphone access.
