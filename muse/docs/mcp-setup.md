# Using Muse with an AI agent on the phone (MCP)

Muse works like the Godot and Blender MCP plugins: the app is the "editor" that opens a local socket, and a small MCP
server (`muse-bridge`) connects your AI client to it. Everything stays on the phone (ADR-004, ADR-005).

```
Claude Code (Termux) ──stdio MCP──▶ node ~/muse-bridge.mjs ──TCP 127.0.0.1:47615 + token──▶ Muse app
```

## Setup (once)

1. **Termux** from F-Droid (the Play Store build is outdated). In it, install Claude Code:
   `pkg install nodejs && npm install -g @anthropic-ai/claude-code`, then run `claude` once to log in.
2. **Muse → AI agent → Allow AI agent.** Muse shows a notification while it listens.
3. **Copy setup command** and paste it in Termux. It runs:
   ```sh
   (command -v node >/dev/null || pkg install -y nodejs) \
     && curl -fsS http://127.0.0.1:47615/muse-bridge.mjs -o ~/muse-bridge.mjs \
     && node ~/muse-bridge.mjs pair <token>
   ```
   The bridge is one file shipped inside the APK, served by Muse on its loopback port (no token needed for that file, and
   nothing else is served). `pair` saves the token in `~/.config/muse/bridge.json` (mode 600) and checks the connection:
   the last line is `OK: connected to Muse ...`.
4. **Copy Claude Code command** and paste it: `claude mcp add muse -- node ~/muse-bridge.mjs`.
5. Run `claude`. `/mcp` should list `muse` as connected. Put Muse and Termux side by side and ask for something.

## Other MCP clients

"Other apps (JSON)" copies the usual entry; put it in the client's MCP config (Gemini CLI: `~/.gemini/settings.json`):

```json
{"mcpServers":{"muse":{"command":"node","args":["/data/data/com.termux/files/home/muse-bridge.mjs"]}}}
```

Clients in proot (Debian/Ubuntu) reach Muse the same way: install Node there, fetch the bridge with the same `curl`, pair.

## After updating Muse

Tools come from the app itself (the bridge lists whatever the running Muse offers), so new tools show up without touching
the bridge. When the bridge itself changes, tap **Update bridge** and paste the `curl` line.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `curl: (7) Failed to connect` | Allow AI agent is off, or Android stopped Muse: open Muse and turn it on again. |
| `Pairing token rejected` | The token was rotated: tap **New token** (it copies the pairing command) and paste it. |
| Only `muse_status` is listed | Muse was not running when the client started: open it, then call `muse_status` (the tool list refreshes). |
| `node ~/muse-bridge.mjs doctor` | Checks the saved token and connection at any time. |
| Agent edits are unwanted | **Undo AI** reverts its last task; **Read-only** stops edits. |

Remote use (agent on a laptop) is not supported: Muse only listens on `127.0.0.1`.
