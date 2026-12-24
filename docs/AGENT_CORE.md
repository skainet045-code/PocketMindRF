# Agent Core

The agent core is the security boundary between generated plans and Android tools.

## Request lifecycle

1. A local model or command parser may propose a typed `ToolCall`.
2. `ToolRegistry` rejects unknown tools, unexpected arguments, malformed package names, and oversized values.
3. `AgentCore.inspect` reports whether user confirmation is required.
4. The Android UI displays elevated-risk actions in a confirmation dialog.
5. The confirmation callback executes the same immutable `ToolCall` value that was inspected and displayed; cancellation does not execute it.
6. The executor result, including structured data such as battery percentage, is returned through `AgentReply`.

## Current UI integration

The main screen exposes battery status and media-volume controls. Muting requires a second explicit confirmation. Low-risk controls run only after their own button is tapped. No free-form model output is interpreted as an Android command.

## Remaining limitations

This is a first safety layer, not a complete permission system. Camera runtime permission flow, lifecycle handling, stronger pending-action tokens, package visibility, and dedicated tests for the Android UI still need implementation. The language model must never call the executor directly. No background microphone listener is enabled.
