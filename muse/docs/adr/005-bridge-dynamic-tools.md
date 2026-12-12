# ADR-005: Thin Node.js bridge (plain JavaScript on the official MCP TypeScript SDK) with the tool list owned by the app

**Date:** 2026-12-12 · **Status:** Accepted

## Context
The PRD recommends the official MCP SDK in a companion bridge (§10). If both the bridge and the app
define tools, the two lists drift every release.

## Decision
The bridge uses `@modelcontextprotocol/sdk` over stdio and defines no tools itself. On `tools/list`
it calls the app's `app_get_capabilities`, which returns each tool's name, description, JSON schema
and read-only flag. On `tools/call` it forwards the call and maps the result to MCP content
(text JSON, or an image for preview tools). If the app is not reachable, the bridge returns a clear
error telling the user to open Muse and check pairing.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| App-owned tool catalog (chosen) | One source of truth; bridge rarely changes | Tool list unavailable when app is closed |
| Tools duplicated in bridge | Listable offline | Drift between bridge and APK versions |
| Python (FastMCP) bridge | Short code | Extra runtime in Termux; PRD prefers the official SDK |

## Consequences
- Tool annotations (`readOnlyHint`) come from the app's read-only flag.
- The bridge sends `notifications/tools/list_changed` after reconnecting to a newer app (P1).
