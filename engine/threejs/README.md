# Ivy Clips Three.js Engine — V4 scene pipeline

A rebuilt Three.js scene runtime around the motion primitives already staged in this folder. It is isolated from the legacy Python/Pillow renderer and preserves the V3 path.

## Pipeline
- `scene.js`: real Three.js scene graph, lighting, reusable environment geometry, cartoon character meshes, props, camera motion and frame updates.
- `renderer.html` / `renderer.js`: deterministic browser entry point.
- `render.mjs`: Playwright frame capture, per-scene narration generation, FFmpeg muxing, per-scene preview contact sheet and automated QA gate.
- `timing.py`: frame-accurate, audio-first timeline from measured WAV durations; scene boundaries use contiguous whole-frame indices and matching 48 kHz audio-sample boundaries. Narration is never truncated to fit storyboard estimates.
- `contact_sheet.py`: labelled visual previews, one representative frame per scene.
- `qa.py`: validates storyboard fields, rendered frame assets, MP4 dimensions, codecs, duration and audio presence.
- `motion.js`: easing, camera spline, idle, blink and walk helpers.
- `motion.test.js` and `../../tests/test_threejs_pipeline.py`: deterministic motion, frame/audio synchronization, invalid-timing guards and QA regression tests.

## Run locally
Requirements: Node 20+, Python 3.11+, FFmpeg/ffprobe, eSpeak NG.

```bash
cd engine/threejs
npm install
npx playwright install chromium
node render.mjs --storyboard ../../examples/storyboard-v4.json --output ../../dist/ivy-clips-threejs.mp4
```

Outputs: MP4, scene contact sheet, audio timing map, storyboard copy and machine-readable QA report. Defaults are 1080×1920 at 15 fps. Voice is generated per scene with eSpeak NG; measured speech duration drives the timeline. Set `--voice en-gb` or `--voice en-us`.

## Source-port boundary
The original uploaded renderer archive is not present as an accessible source file in this repository or current file library. The production-kit notes also identify missing `three.module.js`, `toon.js` and `story.js` dependencies in the original main module. This implementation therefore rebuilds the scene/story adapter and rendering path from the documented contract and available motion helpers; it is not a byte-for-byte port of unavailable source files. When the complete archive and dependencies are supplied, its procedural paint, toon post-processing and character modules can be integrated into this runtime.

This is a working 3D scene foundation, not yet a full bespoke rigging, physics or cloth-simulation system. Do not merge PR #5 until the new CI render artifact and Android build are inspected.
