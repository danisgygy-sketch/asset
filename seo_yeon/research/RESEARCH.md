# Anime 3D (Genshin / Wuthering Waves style): how the community does it

Working notes for this session. Each point is marked **[src]** (read in a source listed at the bottom) or
**[practice]** (common practice I know, not verified this session).

## 1. The look comes from 4 layers, not from the mesh alone
1. **Mesh and proportions:** clean, simple forms with little surface detail. [practice]
2. **Hand-controlled normals** so cel shadows fall in clean shapes. [src]
3. **Toon shader:** a ramp with 2–3 tones, texture-controlled shadows, rim light, and stylised specular. [src]
4. **Outlines:** an inverted hull whose thickness is controlled per vertex. [src]

You can't "model" a Genshin character and skip layers 2–4. Most of the anime feel lives there.

## 2. Modeling and proportions [practice]
- Body is about 6.5–7.5 heads tall. Legs are long, hands and feet small, neck thin.
- Face: large eyes at roughly the middle of the head's height, a very simple nose (a small edge or a point), a small mouth, and a sharp side profile at the chin.
- Topology: edge loops around the eyes and mouth so blendshapes work (blink, A/I/U/E/O, smile). The face is made of large planes because there is little sculpted detail.
- Eyes are **flat or concave with textures** (iris, highlight, eyelash as a separate mesh or texture), not real eyeballs.
- Hair is built as **separate strands/clumps (mesh cards or strips)**, with one UV island per strand, all pointing the same direction. [src: WuWa HM hair]
- Hair, skirts and accessories get **many extra bones** for physics. A WuWa model is known for a very high bone count. [src]

## 3. Normals (the key to a clean face)
- Problem: the real normals of a face produce blotchy shadows around the nose, eyes and lips.
- Community fix: **transfer normals from a proxy sphere/ellipsoid** with the *Data Transfer* modifier (Custom Normals), or "sphereize" the normals with the Abnormal add-on. Position the sphere so the nose normals point straight forward. [src]
- Keep the head and body **as separate meshes** (or separate normal regions) when doing this. [src]
- Catch: Blender can't apply Data Transfer on a mesh that has shape keys. Do the normal transfer **before** adding shape keys, or keep the modifier live. [src: vendor claim]
- Genshin itself doesn't rely on custom normals for the face. It uses a **face shadow map (SDF)**, see §4. Custom normals are the close approximation. [src]

## 4. Toon shader (Genshin-style)
- **Base:** compare the light with the normal (N·L), then threshold it with a step or smoothstep into 2 tones. The light/shadow transition should be slightly soft, with an extra thin shadow band in a different colour (a second offset N·L). [src]
- **Shadow ramp:** shadow colour comes from a ramp texture, often split by material ID (skin, cloth, metal, hair). [src: HoyoToon]
- **Lightmap (Genshin, HoyoToon), verified in source code** (`Shaders/Genshin Impact/Includes/HoyoToonGenshin-program.hlsl` and `-common.hlsl`, clone of github.com/Hoyotoon/HoyoToon, GPL-3.0: take the concepts, don't copy the code into a commercial project):
  - **R** = metal/specular area. `lightmap.x > 0.90` = metal (specular switched off there), `0.5 < x < 0.85` = specular path.
  - **G** = shadow/AO input for the shadow function. `lightmap.y > 0.95` = eye-glow mask (when `_ToggleEyeGlow` is on).
  - **B** = specular area. On the face it can act as AO via `_UseFaceBlueAsAO`.
  - **A** = material ID via `materialID(lightmap.w)`: picks the region and its colour/ramp settings.
  - Don't confuse this with ZZZ, which uses two packed textures with a different channel layout (for example R = material ID, G = metallic, B = specular mask). [source: user, not checked yet]
- **Face shadow (Genshin), verified in source** `shadow_area_face()`:
  - `head_forward` and `head_right` come from the head, then `rdotl = dot(head_right.xz, light.xz)` and `fdotl = dot(head_forward.xz, light.xz)`.
  - UV: if `rdotl > 0` use the normal UV, otherwise mirror it horizontally (`uv*(-1,1)+(1,0)`).
  - Threshold: `step = 1 - (fdotl*0.5+0.5)`, then remapped by a rotation offset (`_FaceMapRotateOffset`).
  - `lit = smoothstep(step - soft, step + soft, FaceMap.A)` (the face map's **alpha** channel), optionally multiplied by LightMap.B as AO.
  - In the vertex stage, outline thickness on the face is scaled by **FaceMap.B** (`_UseFaceMapNew`).
  - So the threshold comes from **fdotl** (light from the front). The Godot version (acos of rdotl) is a different variant.
- **Authoring the face map:** how Genshin itself makes it isn't documented. "About 9 painted masks merged by an SDF generator" is the **Anime Shading Plus** tool's workflow, **not** Genshin's. It's only one way to author a similar texture.
- **Genshin's face isn't custom normals:** per Ben Ayers' analysis the face uses a directional face light map. Custom normals in Blender are an alternative that gives similar shading, not a reproduction of the original mechanism. [source: user, from Ben Ayers' article]
- **Rim light, specular matcap, and fake SSS** are standard features of community Genshin shaders. [src: Ben Ayers EEVEE shader]
- **Hair:** a "Hair Map (HM)" texture controls the strand shadow and the ring of light (angel ring). [src: Weytant]
- **Blender 5.3** adds new EEVEE nodes: *Light Evaluation, Light Accumulation, Light Info, Shadow Raycast*, plus an Attribute node in "Light" mode. They allow per-light toon control inside a material (SouthernShotty tutorial). The exact wiring isn't documented in writing yet. [src]

- **Outlines in Blender (Ben Ayers):** Solidify with negative thickness, flip normals, and an outline material with backface culling. [source: user]
- **Glowing outline / "rim" in Genshin** isn't always a physical rim light. It can be reproduced in the compositor: blur the alpha, mask it, then Color Dodge. [source: user, Ben Ayers]

## 5. Outlines (Guilty Gear Xrd standard, used across the industry) [src]
- **Inverted hull:** duplicate the mesh, push it out along the normals, render back faces only in a solid colour. In Blender: *Solidify* modifier (flip normals, material offset) plus a black backface-culled material.
- **Vertex colour A = thickness:** 0 = no line, 0.5 = standard, 1.0 = 2× standard. Set 0 on eyelids and lashes, thin on hair, thick on large volumes.
- **Vertex colour B = Z-offset:** pushes the hull back from the camera so only the outer silhouette stays (removes inner lines on hair).
- Lines float in concave areas (wrinkles, nose bridge), so lower the alpha to about 0.1 there.
- Thickness should scale with **camera distance × tan(FOV/2)** so it looks constant on screen.
- A **second normal set** for the hull (separate from the edited shading normals), because edited normals or hard edges break the hull. Arc System Works stores it in tangents.
- Blender geometry-nodes alternative: offset in screen space, driven by focal length and resolution.

## 6. Plan for applying this in Blender 5.3 (headless, this session)
1. Base mesh: body, head and hair strands from parameterised primitives, at anime proportions.
2. Face normals: an ellipsoid proxy plus Data Transfer (custom normals) before shape keys.
3. Toon material: Shader to RGB, then a Color Ramp with 2–3 stops, plus rim and the second shadow band. Export-friendly version: base colour texture plus a ramp/lightmap for the engine.
4. Outline: Solidify (offset outward, flip normals, outline material, thickness from a vertex group).
5. Face SDF: generate the masks in Blender (render the face shadow boundary for each light angle), then merge with a simple distance transform in Python.
6. Rig: humanoid plus hair and skirt bones, blendshapes for blink and vowels.
7. Validate: renders from several angles and light directions, check for blotchy shadows and floating lines.

## Sources
- Guilty Gear Toon Line Control Techniques (ASW): https://docswell.com/s/ASW_Academy/5LVY67-GG-Toonline-Eng
- Geometry-node screen-space outlines: https://19829984.github.io/tech_art/2023/03/02/GeonodeOutline.html
- Face shadow map workflow (Anime Shading Plus): https://erichu33.github.io/ASPDocs/en/articles/face-shadow-map-creation-and-baking-workflow.html
- Anime face shader (Godot): https://godotshaders.com/?p=12040
- Normal sphering (BNPR): https://bnpr.gitbook.io/bnpr/shaders/toon-shading-nbpr-abnormal-normal-sphering
- HoyoToon wiki: https://github.com/Melioli/HoyoToon/wiki/Using-the-Genshin-Shader
- Genshin shader for EEVEE (Ben Ayers): https://80.lv/articles/genshin-impact-character-shader-for-eevee
- Blender 5.3 lighting nodes toon shader: https://80.lv/articles/how-to-build-an-anime-toon-shader-with-blender-5-3-s-lighting-nodes
- WuWa-style hair (HM map): https://80.lv/articles/how-to-create-dynamic-wuthering-waves-style-hair-in-blender
- WuWa bone count: https://80.lv/articles/chisa-s-wuthering-waves-3d-model-has-mind-blowing-number-of-bones
- Custom normals threads/tools: https://forums.unrealengine.com/t/normal-editing-and-3d-modeling-discussion/150158 , https://superhivemarket.com/products/shadefix

## Anime eye / face construction (web guides, read for the face checkpoint)
- [src] "Fake eyeball" layout common in VRoid/toon models: sclera painted in a near-flat socket, iris/pupil on a semi-concave almost flat mesh or texture; round eyeballs bulge and clip in side views (CG Paws "customizing 3d eyes for VRM"; Blender Artists "3d anime eye design insights").
- [src] Flat eyes read best from the side for strict anime proportions; side-view fixes use inverted-normal/backface-culled extra shells (80.lv: MAO side-eye trick, Mr Zingy).
- [src] Anime Shading Plus eye guide: flat lighting on eyes (Lambert "too three-dimensional"), eyes must not cast shadows; highlight as top layer shapes.
- [practice, applied here] eye area flattened onto a plane turned ~17 deg outward and set back 1.2 mm; eye decal projected along that plane's normal; faces landing on grazing surfaces culled -> no stretched streaks in 3/4/side.
- [src] Anime chin reads sharp from every angle and looks odd if modelled literally; check jaw corner vs ear in side view (Blender Artists anime head thread; Blender Studio stylized character workflow).
