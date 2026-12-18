---
name: cartoon-audio-short
description: Production workflow for original vertical animated shorts, from idea and script through storyboard, rendering, audio mix and QA.
---

# Cartoon short: idea → script → voiceover → finished MP4

The supplied production look is a hybrid world: expressive flat 2D cartoon character cards with dark plum/ink outlines, set inside colourful, richly designed 3D environments with painted textures, depth of field and gliding cameras. Default delivery is vertical 1080×1920 at 30 fps, timed to the supplied voice-over.

## Core rules
- Create original stories, characters, staging and shots. Learn general craft from references; never remake another creator shot-for-shot.
- Do not use real named living people as characters, brand mascots or logos.
- Do not add captions unless requested. Diegetic text must read correctly and must not be mirrored.
- Preserve supplied voice-over timing and content. Time picture to narration; do not rewrite or retime recorded speech.
- Music and SFX must remain subordinate to narration. The source workflow specifies a 50% voice-level target (approximately −6 dB gated RMS); validate the measured mix rather than assuming it.
- Keep the user informed with concise production milestones. Provide a still-frame contact sheet before a long render.

## Intake and script
1. Determine whether the user has a voice-over, a script, or needs ideas and a script.
2. If creating ideas, give exactly ten varied, visually animatable concepts. Clearly distinguish documented history, disputed accounts and folklore; verify factual claims before presenting them as true.
3. Write narration only in the spoken script. Use a strong opening hook, concrete setup, escalating beats, a pivot or reveal, and a memorable payoff.
4. Preserve the final script as the timing reference. If the recorded version differs, request the final spoken text.
5. Target runtime and word count must be reconciled with the actual voice recording, not estimated from word count alone.

## Audio-first timing
- Measure the voice file's exact duration and sample rate.
- Use word-level ASR timestamps when available; otherwise align script phrases to speech pauses.
- Review the timing map and ensure pauses fall at sentence boundaries.
- Total frames = rounded voice duration × target frame rate.
- If there is no voice-over and no script, ask for the missing input rather than inventing narration.

## Shot plan
Create PLAN.md before scene implementation. Each shot records frame/time range and exact narration phrase; setting, time of day, weather and lighting; shot size, camera angle, move, speed/easing and endpoint; characters, screen positions, poses and expressions; action start, anticipation, primary movement, follow-through and end pose; props, environment motion, effects and SFX cue; transition and continuity anchors.

Open on the hook image. Usually use one shot per spoken phrase, merging very short phrases where needed. Vary shot sizes: medium close-up, wide reveal, two-shot, insert close-up, reaction close-up and environment move. The twist/payoff should have a clear visual landing.

## 3D world construction
- Preserve the renderer's established material, lighting, render-target, post-processing and frame-render contracts.
- Build environments from reusable geometry and painted textures: timber, stone, plaster, moss/ivy, grass, dirt, roof tiles, marble, banners and carved text.
- Maintain consistent texel density and a readable two-step toon treatment where supported.
- Use layered hills, mountains, trees, buildings and cloud elements to establish depth.
- Animate set pieces through frame-driven progress values with eased, staggered motion.
- Check all text for correct orientation.

## Character library
- Maintain a stable character definition: silhouette, head geometry, face, proportions, outfit, palette, props, expressions and poses.
- Reuse character IDs and design references across scenes.
- Extend outfit, headgear, prop, arm-pose and expression libraries rather than making ad-hoc variants.
- Render a character test sheet before using a new design in a full video.
- Character cards should face the camera appropriately, receive contact shadows and integrate with the world lighting and occlusion.
- Keep character continuity across all shots unless a story event explains a change.

## Motion and camera
- Use eased camera glides, motivated reveals, tracking, curved paths and purposeful push-ins/pull-backs.
- Prefer continuous camera moves; use hard cuts for motivated place/time changes.
- Characters should not freeze: use restrained idle motion, blinks and speech emphasis.
- Actions need anticipation, primary movement, overshoot and settle.
- Walking should preserve foot contact and believable weight shifts.
- Add secondary movement only where it supports the scene: cloth, foliage, dust, water, smoke or small props.
- Use depth of field for close/medium shots with focus on the subject; keep wide establishing shots legible.
- Never stack many conflicting movements into a short shot.

## Look check before full render
Render representative stills from the middle of every shot, transitions and key actions. Build and inspect a contact sheet. Fix characters hidden by foreground objects or placed outside the vertical frame; camera paths crossing walls, roofs, rails or props; incorrect scale, perspective or screen direction; mirrored text, detached parts offset incorrectly or missing shadows; inconsistent character identity, missing outlines or unreadable action; excessive blur, clutter or captions covering the focal point.

## Audio and finishing
- Create a story-specific sound cue table.
- Use original or appropriately licensed music and sound effects.
- Mix narration, music and effects with a verified level process; never claim a target was met without measuring it.
- Lock picture timing before final audio mix. If timing changes, regenerate timing-dependent audio and mix.
- Encode a vertical H.264 MP4 with AAC audio.
- Run checks for duration, dimensions, black/frozen frames, audio clipping and loudness. Inspect the final QA sheet and watch the export.

## Architecture contract (reference engine)
The original kit describes a browser-based Three.js renderer with:
- main.js: toon materials, world, cards, render targets, ink/grade and depth-of-field passes; exposes frame rendering and readiness hooks.
- story.js: frame-pure shot, camera, depth-of-field, lighting, world, actor and effects functions.
- render.mjs: Playwright frame capture.
- motion.js: camera paths, easing, idle, walking and action helpers.
- paint.js: reusable painted surface textures.
- character drawing modules assembled into the final toon module.
- audio stem generation, a measured mixer and a finishing/QA script.

The current Ivy Clips Android repository has a separate Python/Pillow/FFmpeg renderer and Kotlin mobile app. Do not assume the original browser engine is already integrated. Port the production concepts into the existing renderer deliberately, preserving its working interfaces and offline constraints.

## Project hygiene
- Keep the original uploaded kit immutable.
- Work in a separate project/feature branch.
- Inspect manifests and command interfaces before running setup.
- Use short preview renders before full production.
- Keep a project state file with decisions, source assets, completed steps and blockers.
- Never report an APK, MP4, test or deployment as complete unless it exists and has been verified.
