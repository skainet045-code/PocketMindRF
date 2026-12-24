# Agent Core

The agent core is the security boundary between generated plans and Android tools.

## Request lifecycle

1. The local model or command parser proposes a typed `ToolCall`.
2. `ToolRegistry` rejects unknown tools, unexpected arguments, malformed package names, and oversized values.
3. `AgentCore.inspect` reports whether user confirmation is required.
4. The UI presents the action and obtains explicit user approval when required.
5. Only a user-triggered callback calls `executeFromUserAction`.
6. The executor result is returned; the assistant must not claim success unless the result says success.

## Important limitation

This is a first safety layer, not a complete permission system. Android runtime permissions, app lifecycle, package visibility, and user-facing confirmation UI still need implementation. The language model must never be allowed to call the executor directly.
