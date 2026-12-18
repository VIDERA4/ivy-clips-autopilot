# Ivy Clips Three.js Engine — V4 scene pipeline

This is a rebuilt Three.js scene runtime around the motion primitives already staged in this folder. It is deliberately isolated from the legacy Python/Pillow V3/V4 renderer.

## Pipeline
- `scene.js`: real Three.js 3D scene graph, lighting, environments, character geometry, props, camera motion and frame updates.
- `renderer.html` / `renderer.js`: browser entry point for deterministic frame rendering.
- `render.mjs`: Playwright frame capture, narration generation, FFmpeg muxing, contact-sheet generation and QA gate.
- `timing.py`: audio-first per-scene timeline built from measured WAV durations; narration is not truncated to fit storyboard estimates.
- `contact_sheet.py`: labelled visual previews from representative rendered frames.
- `qa.py`: validates storyboard fields, rendered frame assets, MP4 dimensions, codecs, duration and audio presence.
- `motion.js`: easing, camera spline, idle, blink and walk helpers.
- `motion.test.js` and `../../tests/test_threejs_pipeline.py`: deterministic motion, audio timing and QA tests.

## Run locally
Requirements: Node 20+, Python 3.11+, FFmpeg/ffprobe, eSpeak NG.

```bash
cd engine/threejs
npm install
npx playwright install chromium
node render.mjs --storyboard ../../examples/storyboard-v4.json --output ../../dist/ivy-clips-threejs.mp4
```

The output directory receives the MP4, a scene contact sheet, a timing map, a storyboard copy and a machine-readable QA report. The renderer defaults to 1080x1920 at 15 fps. Voice is synthesized per scene with eSpeak NG so measured speech duration drives the timeline. Use `--voice en-gb` or `--voice en-us`.

## Integration boundary
The original uploaded renderer archive is not present as an accessible source file in this repository or current file library. The earlier kit notes also identify missing `three.module.js`, `toon.js` and `story.js` dependencies in the archive's main module. Therefore this implementation rebuilds the scene/story adapter and rendering path from the documented contract and available motion helpers; it does not claim a byte-for-byte port of unavailable source files. Once the complete original archive and dependencies are available, its procedural paint, toon post-processing and character modules can be ported into this scene runtime.

The pipeline is a 3D scene foundation, not yet a full bespoke rigging/physics/cloth simulation system. V3 remains untouched. Do not merge PR #5 until the new CI render artifact and Android build are inspected.
