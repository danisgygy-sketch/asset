# Product Requirements Document (PRD)

## Project: Unified Creative Application

**Working codename:** Project Muse  
**Document version:** 0.1 (Draft)  
**Date:** 12 December 2026  
**Platform assumption:** Android-first; tablet-aware; other platforms are future scope  
**Product type:** Digital creation and editing application with an external-agent MCP integration

---

# 1. Executive Summary

Project Muse is a mobile creative application that combines two independent but interconnected workspaces:

1. **Drawing Studio** — a digital illustration workspace inspired by ibisPaint, focused on drawing, painting, layers, and creating original visual assets.
2. **Creative Studio** — a design and multimedia workspace inspired by Alight Motion and CapCut, focused on posters, thumbnails, graphic layouts, motion graphics, and video editing.

The workspaces are not steps in a required workflow. A user may only draw, only edit video, only design posters, or move assets between the two. A shared Asset Library allows artwork created in Drawing Studio to be used in Creative Studio without leaving the application or manually exporting and importing files.

The product also exposes application capabilities through a **Model Context Protocol (MCP) integration**. External AI clients such as Claude can use the app's tools to create and modify real, editable projects at the user's request. MCP is not the AI assistant; it is the standardized interface through which an AI client can call application functions.

**Product promise:** Two purpose-built creative workspaces, one shared asset ecosystem, and an open interface that lets compatible AI agents create editable work inside the application.

## 1.1 Product principles

- Two dedicated workspaces, not one overloaded canvas.
- Drawing and Creative Studio can each be used independently.
- Shared assets should move between workspaces with minimal friction.
- AI-generated work should remain editable as a native project, not be flattened into a final PNG/MP4 only.
- MCP tools must call safe, documented application actions; they must not execute arbitrary code inside the app.
- Local-first editing: ordinary drawing and editing should work without an internet connection.

# 2. Problem and Opportunity

## 2.1 User problems

Creators commonly move between multiple mobile apps to complete a visual project. An illustrator may draw a character in one app, export it, open a video or design app, import the image, rebuild the composition, and repeat the process when the source art changes.

This creates several points of friction:

- Repeated export/import steps and duplicate files.
- Poor continuity between illustration assets and poster/video projects.
- Separate project libraries and inconsistent asset organization.
- A steep learning curve when switching between apps with different interfaces.
- AI tools may generate a flattened output, but users still need an editable project they can refine manually.

## 2.2 Opportunity

Build a focused creative ecosystem with two strong editors and a shared asset layer. Add MCP as an automation interface so an external AI agent can assemble an editable poster or video project using the same capabilities available to a human user.

This is not an assertion that no other app combines graphics and video. Alight Motion already supports multiple graphics, video and audio layers, vector/bitmap content, keyframes and effects. The opportunity is to differentiate through clearly separated specialist workspaces, frictionless asset sharing, and agent-operable native project creation.

## 2.3 Jobs to be Done

- “When I draw an illustration, I want to reuse it in a poster or video without moving between apps.”
- “When I need a poster, I want a dedicated design workspace rather than a drawing canvas with video controls added to it.”
- “When I edit a video, I want a timeline-focused interface and don't want to open the drawing editor unless I need original artwork.”
- “When I ask an AI agent to make something, I want it to create an editable project in my app, not just describe the steps or give me a flattened file.”

# 3. Product Vision and Positioning

**Vision:** Make mobile creative production feel like one connected workshop instead of a chain of disconnected applications.

**Positioning statement:** A mobile creative suite with a professional drawing workspace and a separate design/video workspace, connected by a shared asset library and an open MCP interface for AI-driven project creation.

**Core differentiator:** Not “one canvas for everything.” It is “two specialist editors that share assets and can both be operated through structured tools.”

# 4. Target Users and Personas

## Persona A — Digital Illustrator

- Draws characters, backgrounds, icons, stickers, or original artwork.
- Needs precise brushes, layers, selection, undo/redo, and transparent exports.
- May never use the video editor.
- Success means drawing comfortably and reusing an illustration without tedious file handling.

## Persona B — Social Content Creator

- Creates short-form videos, thumbnails, posters, and promotional graphics.
- Needs timeline editing, text, image overlays, audio, templates/presets, and export controls.
- May never open Drawing Studio.
- Success means producing a finished asset in one app.

## Persona C — Motion/Visual Designer

- Combines custom illustrations, typography, shapes, effects, and animation.
- Needs reusable assets, keyframes, layer organization, and editable projects.
- Success means retaining control over details after an initial composition is made.

## Persona D — AI-assisted Creator

- Uses Claude or another MCP-compatible AI client.
- Describes the desired output in natural language and supplies/selects source assets.
- Wants the AI to build a native project that can be opened and refined manually.
- Success means the agent makes valid project changes, shows a preview, and saves an editable result.

# 5. Competitor Landscape

| Product | Main strength | What Project Muse should learn | Gap/opportunity (not a claim of total absence) |
|---|---|---|---|
| ibisPaint | Mobile illustration, brushes, layers, materials, filters and animation features | Drawing needs its own high-quality, touch-first workspace | Project Muse adds a separate full design/video workspace and shared assets |
| Alight Motion | Motion design, video compositing, graphic/video/audio layers, vector/bitmap, keyframes and effects | This is the closest direct competitor; motion editing must be taken seriously | Differentiate through a dedicated drawing app-section, shared asset workflow and MCP project control |
| CapCut | Accessible video editing, clip/timeline operations, text, audio, effects and export | Keep basic video workflows easy to learn | Add specialist illustration and poster-design workspaces, plus native editable AI-created projects |
| Clip Studio Paint | Illustration plus frame-based animation, timeline and animation tools | Drawing and animation workflows can coexist while remaining structured | Project Muse aims at broader poster and timeline-based video editing, not only animation |

**Competitive caution:** Do not market the product as the first app to combine drawing and video. Alight Motion already overlaps substantially with that claim. Validate whether users value the two-workspace structure and MCP workflow enough to switch or add another app.

# 6. Goals, Non-Goals and Success Metrics

## 6.1 Product goals

1. Deliver two independent, usable workspaces in one Android application.
2. Allow assets to be reused across workspaces without manual export/import.
3. Support creation of a simple poster and a simple short video from start to export.
4. Let an external MCP-compatible agent create and modify editable Drawing and Creative Studio projects.
5. Preserve manual editing control after an AI-created project is saved.

## 6.2 Non-goals for MVP

- Replacing every advanced feature of ibisPaint, CapCut, or Alight Motion.
- Full desktop-class compositing, advanced color grading, 3D modelling, or professional audio mixing.
- Social network, public asset marketplace, collaboration/team workspaces, or creator monetization.
- Building a proprietary AI model or requiring users to use one specific AI provider.
- Executing arbitrary Python, JavaScript, shell commands, or generated scripts inside the app through MCP.
- Mandatory cloud account or cloud storage for ordinary editing.

## 6.3 Provisional success metrics

These are initial hypotheses for closed beta, not industry benchmarks. Adjust after observing actual users and target devices.

| Metric | Initial target | Why it matters |
|---|---:|---|
| New users who create their first project in the first session | ≥70% | Measures onboarding and time-to-value |
| New users who export at least one result in the first 7 days | ≥40% | Measures whether the editor completes a useful job |
| Users who use both workspaces within 30 days | ≥25% | Tests the value of the connected ecosystem |
| Successful MCP task completion on supported tasks | ≥85% | Measures reliability of AI-driven creation |
| MCP-created projects that remain editable after reopening | 100% in acceptance tests | Core product promise |
| Crash-free editing sessions | ≥99% in beta target | Basic product stability |
| Data-loss incidents | 0 known | Critical trust requirement |

# 7. Product Structure and Navigation

The home screen presents two primary destinations:

- **Drawing** — opens Drawing Studio.
- **Studio** — opens Creative Studio.

Other shared destinations:

- **Projects** — all projects, with type labels (Drawing or Studio).
- **Asset Library** — imported files and reusable artwork.
- **Settings** — storage, permissions, export defaults, MCP connection and security controls.

The two editors have different interaction models and toolbars. They share project navigation, asset references, import/export infrastructure, and account/storage settings.

# 8. MVP Scope and Functional Requirements

Priority definitions: **P0** = required for MVP; **P1** = post-MVP; **P2** = later/advanced.

## 8.1 Shared foundation

### P0

- Create, rename, duplicate, open, and delete projects.
- Autosave project state and recover after an interrupted session.
- Asset Library supports images and video/audio files from device storage.
- Store thumbnails, dimensions, duration (for media), file type, and source project metadata.
- Import an image into either workspace.
- Use a Drawing Studio artwork in Creative Studio through an asset reference or rendered copy.
- Support PNG export for artwork and MP4 export for videos.
- Keep projects editable after closing and reopening the app.

### P1

- Cloud backup/sync.
- Asset tags, folders, favorites, and advanced search.
- Cross-device project transfer and collaborative review.

## 8.2 Drawing Studio

### P0

- Create a canvas using common presets and custom width/height.
- Pan and zoom canvas.
- Brush and eraser with size and opacity controls.
- Color picker and palette.
- Basic layer system: create, rename, reorder, hide/show, adjust opacity, delete.
- Undo and redo.
- Basic selection/move/transform for a layer or selected content.
- Save native editable drawing project.
- Export full artwork or a selected layer as transparent PNG.
- Send an artwork/layer to the shared Asset Library.

### P1

- Clipping masks, blend modes, layer folders, stabilizer improvements, custom brushes, symmetry/rulers, advanced selection, filters, time-lapse, and frame-by-frame animation.

### P2

- Vector drawing tools, perspective tools, advanced brush engine, animation timeline and professional color-management features.

## 8.3 Creative Studio — design/poster workspace

### P0

- Create a static design project with presets: 1:1, 4:5, 9:16, 16:9, and custom dimensions.
- Add image, text, and basic shape layers.
- Move, resize, rotate, crop, reorder, duplicate, hide/show, and adjust opacity of layers.
- Basic alignment guides and snapping.
- Basic typography controls: font, size, color, alignment, line spacing, outline/shadow where feasible.
- Import assets directly from the shared Asset Library.
- Save an editable native Studio project.
- Export PNG/JPEG.

### P1

- Layout templates, richer text styling, masks, blend modes, reusable components, brand kits, and more effects.

## 8.4 Creative Studio — basic video timeline

### P0

- Create a video project using common aspect-ratio presets, especially 9:16 and 16:9.
- Import at least one video clip, image, and audio file.
- Timeline with basic video, image/graphic, text, and audio tracks.
- Trim clip start/end, split, move, reorder, and delete clips.
- Add image and text overlays.
- Set basic position, scale, rotation, opacity, and duration for overlays.
- Basic audio volume and clip trimming.
- Preview the composition before export.
- Export MP4 with a practical baseline preset (720p or 1080p, 30 fps where device capabilities permit).
- Save and reopen an editable project.

### P1

- Keyframe animation, transitions, speed controls, color adjustment, audio fades, subtitles/captions, chroma key and more effects.

### P2

- Advanced graph editor/easing, motion tracking, multi-camera workflows, advanced compositing and professional color grading.

## 8.5 MCP integration — P0

MCP is an interface for external agents. The MVP must expose a small, well-defined set of safe operations. It is not necessary to expose every manual UI action.

### Initial MCP tool categories

**Discovery and context**

- `app.get_capabilities` — return supported actions and limits.
- `projects.list` — list accessible projects.
- `projects.get_state` — return structured state for a selected project.
- `assets.search` — find usable assets by name/type/tag.
- `assets.get_metadata` — return dimensions, duration, type and permitted path/asset ID.

**Drawing tools**

- `drawing.create_document`
- `drawing.add_layer`
- `drawing.set_brush`
- `drawing.draw_stroke` — accept validated point arrays and brush settings.
- `drawing.create_shape`
- `drawing.import_asset`
- `drawing.render_preview`
- `drawing.save_project`

**Creative Studio tools**

- `studio.create_design_project`
- `studio.add_image_layer`
- `studio.add_text_layer`
- `studio.add_shape_layer`
- `studio.transform_layer`
- `studio.set_layer_order`
- `studio.create_video_project`
- `studio.add_video_clip`
- `studio.trim_clip`
- `studio.add_audio_track`
- `studio.add_keyframe` (only if keyframes are included in the MVP build)
- `studio.render_preview`
- `studio.export_project`

**Project and safety tools**

- `projects.save`
- `projects.undo_last_agent_transaction`
- `projects.get_operation_log`

### MCP interaction requirements

- MCP tools operate on stable project/layer/clip IDs, not fragile screen coordinates or UI clicks.
- Every write operation validates input types, limits, ranges, file permissions, and project ownership.
- Destructive operations (delete project, delete source asset, overwrite project) require explicit confirmation or a reversible transaction.
- The app provides preview/inspection results so the agent can verify its work.
- The AI must be able to create a native project and leave it editable.
- Tool results must state what succeeded, what failed, and which project objects changed.
- Support a read-only permission mode and a write-enabled mode.
- Keep an undo/rollback boundary around a sequence of agent changes.
- Do not expose arbitrary code execution in the production MCP surface.

### MVP MCP demonstration tasks

1. **Poster:** “Create a 1080×1350 event poster using my selected character artwork. Add a title, date, venue, and a dark gradient background. Keep every element editable and save it as a Studio project.”
2. **Short video:** “Create a 15-second 9:16 video from these selected clips. Trim the clips to fit, add a title overlay and background music, and save an editable project before exporting.”
3. **Drawing:** “Create a 2000×2000 drawing project, add sketch and color layers, draw a simple blue geometric emblem, and save the project.”

# 9. MCP Architecture: How the Unity/Godot/Blender Pattern Applies

## 9.1 The basic idea

In common editor integrations, an add-on or plugin runs inside the creative application and exposes an application-specific command interface. A companion MCP server makes those commands available to an AI client. The AI client discovers the tools and calls them as needed. The application executes the actual operation and returns a structured result or preview.

For Project Muse, the equivalent mapping is:

| Role | Project Muse equivalent |
|---|---|
| MCP host/client | Claude Code, Claude Desktop, or another compatible AI client |
| MCP server | Project Muse MCP server or local companion bridge |
| App-side plugin/adapter | Muse MCP Adapter inside the app |
| Editor API | Drawing and Creative Studio domain services |
| Editable result | Native Drawing or Studio project |
| Verification | Structured project state, preview image/video, export result |

## 9.2 Recommended architecture

`Claude / AI client → MCP client → Muse MCP server/bridge → authenticated app command API → Drawing or Studio engine → project + preview + export`

The MCP server should translate AI tool calls into a small application command API. The editor engines remain independent from MCP. This means the app can still function normally when no AI agent is connected, and the MCP server can evolve without rewriting the drawing or video engines.

## 9.3 Android connection options

There are two deployment cases to validate:

- **AI client and app on the same device:** a local loopback connection can be used if the client/runtime can reach the app's local service.
- **AI client on a computer, app on an Android phone:** `localhost` on the computer is not the phone. Use a paired local-network bridge (for example, QR pairing plus a short-lived token) or a secured remote HTTP endpoint. Do not assume a laptop's local MCP process can automatically see an Android app.

Recommended MVP approach: implement a stable app-side command API first, then build a thin MCP bridge that connects to it. This keeps the design flexible while testing whether the agent runs on the phone, a computer, or a remote host.

## 9.4 Security requirements

- Bind locally by default; do not expose the editor to the public internet by default.
- Require explicit pairing and short-lived credentials for remote/LAN access.
- Restrict MCP access to the selected project and approved asset folders.
- Validate every command at the app boundary.
- No arbitrary shell, Python, JavaScript or native code execution through MCP.
- Require user confirmation for destructive/high-impact operations.
- Keep an operation log and provide undo for agent-created changes.
- Show a visible “AI agent connected” status and allow immediate disconnect.

# 10. Suggested Technical Direction (To Be Validated)

This is a starting recommendation, not a locked architecture.

- **Platform:** Native Android first.
- **Application/UI shell:** Kotlin with Jetpack Compose for navigation, panels, settings, and touch-friendly interface.
- **Drawing engine:** A dedicated canvas/rendering module with a document/layer model and stroke history. Benchmark Android Canvas/Skia and GPU-backed rendering before locking the brush renderer.
- **Video editing/export:** Evaluate Android Jetpack Media3 Transformer for trimming, scaling, rotation, overlays/effects, composition and export. Validate codecs, preview performance and memory use on mid-range phones.
- **Project format:** Versioned native document format. Store project metadata/layer graph separately from heavy image, video and audio assets.
- **Shared Asset Library:** Stable asset IDs, metadata, thumbnails, source references and imported copies where needed.
- **MCP server:** Use the official MCP SDK (TypeScript or another supported SDK) in a companion bridge process, with a narrow app command API. Choose transport after testing phone/desktop connection needs.
- **Architecture rule:** Drawing engine, Studio engine, asset library, project persistence, export pipeline, and MCP adapter should be separate modules with explicit interfaces.

# 11. Quality and Non-Functional Requirements

- **Data integrity:** Autosave and crash recovery; never silently discard a saved project.
- **Offline use:** Drawing, poster design, basic video editing and local export should work offline after app installation.
- **Responsiveness:** Target smooth touch/stylus interaction; profile on actual low/mid-range Android hardware. Do not rely only on emulator performance.
- **Memory:** Large media should be decoded/rendered progressively; avoid loading every full-resolution asset into memory at once.
- **Export reliability:** Display progress, allow cancellation where safe, and return a clear failure reason.
- **Accessibility:** Readable labels, adequate touch targets, contrast, and support for system font scaling where practical.
- **Project compatibility:** Version project files and provide migrations or an explicit compatibility warning when formats change.
- **Privacy:** The app should not upload projects or assets unless the user explicitly chooses a cloud feature or an external AI provider requires sending selected context.

# 12. MVP Acceptance Criteria

The MVP is ready for closed beta when all of the following can be demonstrated on supported Android devices:

1. A user can create, save, close, and reopen an editable Drawing project.
2. A user can create, save, close, and reopen an editable Studio poster project.
3. A user can import a basic video, trim it, add a text/image overlay and audio, preview it, and export an MP4.
4. An illustration created in Drawing Studio can be used in Creative Studio through the Asset Library without leaving the app.
5. A compatible MCP client can discover the app's tools, create a poster project, inspect a preview, and save the native editable project.
6. A compatible MCP client can build a basic short-video timeline using selected local media and save the editable project.
7. MCP writes can be undone or rolled back, and destructive actions are protected by confirmation.
8. The app continues to work manually when no MCP client is connected.

# 13. Roadmap

## Phase 0 — Product and technical proof

- Test device performance and storage limits.
- Prototype Drawing canvas/layers.
- Prototype Studio layer compositor and simple timeline.
- Test video import/export using Media3.
- Build one MCP bridge proof-of-concept with 5–8 tools.
- Validate phone-to-computer MCP connection and permissions.

## Phase 1 — MVP foundation

- Project management and Asset Library.
- Drawing Studio P0.
- Static design/poster Studio P0.
- Basic video timeline and export P0.
- MCP discovery, project read, create poster, add layers, preview, save.

## Phase 2 — Closed beta quality

- Improve brush responsiveness and layer rendering.
- Improve timeline preview and export reliability.
- Add undo/redo and AI transaction rollback.
- Add more MCP tools for video clips and audio tracks.
- Gather feedback from illustrators and short-form content creators.

## Phase 3 — Expansion

- Keyframes, richer effects, animation, templates, brush customization, cloud sync, tablet layouts, and additional platforms based on usage data.

# 14. Risks and Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Scope becomes “ibisPaint + CapCut + Alight Motion all at once” | MVP becomes too large to finish | Keep P0 small; defer advanced brushes/effects/keyframes and professional editing features |
| Video editing is too slow on mid-range phones | Poor user experience | Profile early, use hardware-accelerated APIs where supported, offer preview-quality settings |
| Drawing renderer feels imprecise | Core illustration workflow fails | Prototype brush latency and stroke quality before implementing many tools |
| AI creates flattened or invalid results | MCP differentiator fails | Use native project objects, stable IDs, schema validation, preview and reopen tests |
| MCP permissions are too broad | User projects may be changed unexpectedly | Narrow tools, selected-project scope, pairing, transaction log and undo |
| Competitors already offer overlapping features | Weak differentiation | Validate demand for two specialist workspaces + MCP, don't claim “first combined app” |
| Device fragmentation | Bugs and inconsistent exports | Define minimum supported devices and test on representative Android hardware |

# 15. Open Decisions

These decisions should be resolved before the implementation plan is locked:

1. Is Android the first and only MVP platform, or should tablet/desktop be part of the first release?
2. Will the MCP server run embedded in the app, as a companion process, or on a remote service? Decide after testing the actual Claude client/device setup.
3. Which project format should be native to Drawing and Studio?
4. What is the minimum Android device/RAM/storage target?
5. Should the first video release include basic keyframes, or defer them to P1?
6. Will there be an optional in-app AI service later, or will the product remain AI-provider-neutral and expose MCP only?
7. Which export presets and media formats are required for the first target users?

# 16. Instructions for Claude Code / Implementation Agent

Before writing substantial code:

1. Read this PRD fully and identify assumptions, unresolved decisions and contradictions.
2. Produce a technical architecture document and an ADR for each major technology decision.
3. Define the project/document data model before building complex UI.
4. Create a small vertical slice: one editable drawing, one poster composition, one basic video export, and one MCP-created poster.
5. Build the manual workflow before automating it through MCP. MCP should call the same domain services used by the UI.
6. Use test-driven or spec-driven development for project persistence, layer transforms, timeline operations, MCP validation and export.
7. Test on real Android devices, not only emulators.
8. Do not add cloud accounts, a marketplace, social features or large AI features unless the product owner approves them.
9. Preserve the two-workspace product structure. Do not merge Drawing and Studio into one canvas.
10. Every AI-created result must remain editable and reopenable as a native project.

---

# Appendix A — Reference Implementations and Documentation

These are examples to study, not code that must be copied verbatim.

- **Unity MCP — CoplayDev:** https://github.com/CoplayDev/unity-mcp  
  Unity package + MCP bridge. Agents can manage assets/scenes/scripts, run tests and inspect screenshots.
- **Unity MCP — IvanMurzak:** https://github.com/mcp/IvanMurzak/Unity-MCP  
  Example of an editor plugin registering tools with an MCP server, including local operation.
- **Godot Editor MCP — Godot Asset Library listing:** https://store.godotengine.org/asset/john-d-studios/godot-editor-mcp-addon/  
  Example of an EditorPlugin connecting to a companion MCP server and editing the live scene/editor state.
- **Godot MCP Toolkit:** https://github.com/NPGameDev/godot-mcp-toolkit  
  Example of editor operations exposed to AI through MCP.
- **Blender MCP (community implementation):** https://github.com/ahujasid/mcp-for-blender  
  Example architecture with a Blender add-on and companion MCP server; study the security model carefully because this type of integration can execute generated Python inside Blender.
- **Blender MCP Server (Blender Lab page):** https://www.blender.org/lab/mcp-server/  
  Blender Lab also documents an MCP integration requiring an add-on, an MCP server and an LLM client; the page includes a security warning about generated code execution.
- **MCP introduction:** https://modelcontextprotocol.io/introduction  
- **MCP TypeScript SDK:** https://github.com/modelcontextprotocol/typescript-sdk  
- **Android Media3 Transformer guide:** https://developer.android.com/media/implement/editing-app
- **ibisPaint feature overview:** https://ibispaint.com/about.jsp?lang=en-US
- **Alight Motion feature overview:** https://alightmotion.com/
- **CapCut video editor:** https://www.capcut.com/tools/online-video-editor
- **Clip Studio Paint animation guide:** https://support.clip-studio.com/en-us/faq/articles/20210092

# Appendix B — Claude Skills to Use

Use these skills as focused assistants, not as a substitute for product decisions or testing. Review each repository's license and instructions before adding it to a project.

1. **PM Spec Writing** — turns product ideas into actionable specs, requirements and acceptance criteria.  
   https://github.com/rampstackco/claude-skills/tree/main/skills/pm-spec-writing
2. **Build MCP Server (Anthropic official plugin skill)** — helps choose transport, deployment model, tool patterns and server architecture.  
   https://github.com/anthropics/claude-plugins-official/tree/main/plugins/mcp-server-dev/skills/build-mcp-server
3. **Mobile Design** — design guidance for mobile screens across Jetpack Compose, SwiftUI, Flutter and React Native.  
   https://github.com/ulugbekeshnazarov409/mobile-design
4. **Architecture Designer** — system boundaries, architecture trade-offs and Architecture Decision Records.  
   https://github.com/xcrrr/claude-skills/tree/main/skills/coding/architecture-designer
5. **Write Tests** — helps build unit, integration and end-to-end coverage.  
   https://github.com/nicoguedes/claude-code-skills/tree/main/skills/write-tests
6. **Remotion Best Practices (optional)** — useful for producing product demos or motion prototypes; it is not the video engine for the Android application.  
   https://github.com/remotion-dev/remotion/tree/main/packages/skills/skills/remotion-best-practices

Suggested order for Claude:

- First: PM Spec Writing + Architecture Designer.
- When designing app screens: Mobile Design.
- When building the MCP bridge: Build MCP Server.
- Throughout implementation: Write Tests.
- Only for demo reels or motion prototypes: Remotion Best Practices.

