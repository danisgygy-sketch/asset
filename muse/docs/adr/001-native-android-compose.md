# ADR-001: Native Android with Kotlin and Jetpack Compose

**Date:** 2026-12-12 · **Status:** Accepted (product owner chose Android-first native)

## Context
The PRD is Android-first and touch/stylus-heavy. A web prototype (`studio/`, "Kanvas") proved the
MCP idea but browsers add input latency and cannot reach Media3 for video export.

## Decision
Build the app in Kotlin with Jetpack Compose (Material 3). Rendering uses `android.graphics.Canvas`
drawn into Compose, so the same renderer produces on-screen frames and exported PNGs.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| Kotlin + Compose (chosen) | Native input and rendering, direct Media3 access, PRD default | Android only |
| Flutter | One codebase for iOS later | Extra layer over canvas and media; PRD is Android-first |
| Keep the web prototype | Already works | Stylus latency, no native video export, no background service |

## Consequences
- iOS needs a separate decision later.
- The web prototype stays as a reference for the MCP flow, not as product code.
