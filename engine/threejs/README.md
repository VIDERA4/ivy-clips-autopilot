# Ivy Clips Three.js Engine — staged port

This folder is the first isolated porting milestone for the original cartoon-short-kit Three.js renderer.

## Included in this stage
- `motion.js`: deterministic easing, spline camera interpolation, idle/breathing, blink and walk helpers ported from the supplied kit.
- `package.json`: pins the Three.js runtime dependency for the upcoming scene-engine port.

## Source audit / blockers
The supplied `cartoon-short-kit-optimized.zip` contains `engine/main.js`, `paint.js`, `motion.js`, and `roman.js`, but the archive does **not** contain several imports required by `main.js`: `engine/lib/three.module.js`, `engine/toon.js`, and `engine/story.js`. The example story lives separately under `example/soldier/story.js` and is coupled to the original scene. The original main module therefore cannot be copied into this app and executed as-is.

This first commit deliberately ports the reusable motion layer without pretending the complete renderer is already integrated. Next stages will rebuild the missing scene/story adapter, port the procedural texture and character systems, and connect the resulting frame renderer to the existing V4 MP4 pipeline. V3 remains untouched.

## Coordinate and output contract
The target remains portrait 9:16. Scene data comes from `engine/v4_storyboard.py`; the Three.js runtime will consume that JSON through an adapter rather than changing the user's narration or the existing storyboard format.
