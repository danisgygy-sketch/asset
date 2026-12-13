# ADR-004: Same-device loopback transport with a pairing token

**Date:** 2026-12-12 · **Status:** Accepted for MVP

## Context
The product owner runs the AI client (Claude Code or Antigravity) in Termux on the same phone, in
split screen with the app. Godot MCP Toolkit and Blender MCP use the same shape: an editor plugin
opens a localhost socket and a separate MCP server forwards tool calls to it. On Android every app
can reach `127.0.0.1`, and Termux cannot read the app's private files, so Godot's "read the token
from disk" does not carry over.

## Decision
- The app's MCP Adapter listens on `127.0.0.1:47615` (configurable), never on other interfaces.
- Protocol: newline-delimited JSON. The first message must be `{"type":"hello","token":"…"}`;
  then `{"id":n,"tool":"…","args":{…}}` → `{"id":n,"ok":true,"result":…}` or `{"id":n,"ok":false,"error":"…"}`.
- The token is 256 random bits, stored in app preferences, rotatable from the app.
- Pairing: the app shows and copies `muse-bridge pair <token>`; the bridge stores it in
  `~/.config/muse/bridge.json` inside Termux.
- While an agent is connected the adapter runs in a foreground service with a visible notification.
- LAN pairing (agent on a laptop) is P1 and will reuse the same protocol behind a QR-paired TLS socket.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| Loopback TCP + token (chosen) | Works in Termux and proot, no dependencies, same as Blender's pattern | Token must be pasted once |
| WebSocket (Godot's choice) | Browser clients could connect | Needs a server library in the APK; no client needs it yet |
| Android bound service / AIDL | No open port | Termux/proot Node cannot bind Android services |
| HTTP MCP server inside the APK | No bridge process | Many MCP clients in Termux expect stdio; harder to update tools |

## Consequences
- Users install the bridge once in Termux. Since 1.0.0 the APK ships it as one bundled file, which the adapter serves on
  the same loopback port (`GET /muse-bridge.mjs`, public, nothing else served), so setup is one pasted command and needs
  neither the repo nor the npm registry (docs/mcp-setup.md).
- A malicious app on the phone still cannot drive Muse without the token.
