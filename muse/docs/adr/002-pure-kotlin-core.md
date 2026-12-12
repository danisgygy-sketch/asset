# ADR-002: Modular monolith with a pure-Kotlin core

**Date:** 2026-12-12 · **Status:** Accepted

## Context
The PRD asks for separate modules (§10) and test-driven persistence, transforms and MCP validation
(§16.6). Android-dependent code is slow to test and cannot run in plain CI.

## Decision
One APK, four modules: `core` (model, commands, history, store; pure Kotlin), `adapter` (loopback
server; pure Kotlin), `app` (Android UI and rendering), and `bridge` (Node MCP server, outside the APK).
UI and agent share one entry point: `CommandApi.call(tool, args, actor)`.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| Modular monolith (chosen) | Fast JVM tests, one command path, simple deploy | Module boundaries need discipline |
| Single app module | Least setup | Domain code tangled with Android, untestable in CI |
| Separate services/processes | Strong isolation | Pointless overhead on one phone |

## Consequences
- Every rule (limits, undo, validation) is tested without a device.
- Rendering lives in `app`, so preview tests need a device (accepted for MVP).
