# Ivy Clips Autopilot

A zero-cost-to-start, GitHub Actions-based starter for producing vertical YouTube Shorts from a storyboard and optional voice-over.

## What works in this starter
- Python/Pillow renderer creates 1080x1920 scene cards with titles and narration captions.
- Optional MP3/WAV voice-over is muxed into MP4 with FFmpeg.
- GitHub Actions can render on demand and attach the MP4 as a downloadable artifact.
- No API keys are needed for the first rendering test.

## Local setup
Requires Python 3.11+ and FFmpeg on PATH.

```bash
python -m pip install -r requirements.txt
python -m engine.render --storyboard examples/storyboard.json --output dist/ivy-clips-demo.mp4
```

With narration, add `--voiceover assets/voiceover.mp3`.

## Cloud render
1. Open the **Actions** tab.
2. Select **Render Ivy Clips Short**.
3. Choose **Run workflow** and keep the default storyboard path.
4. Download `ivy-clips-video` from the completed run's Artifacts section.

The workflow is manual by default: it does not publish videos or spend resources unexpectedly.

## Storyboard format
A JSON object with a `title` and a `scenes` array. Each scene has `duration` (seconds), `heading`, `caption`, and optional `background` (hex color).

## YouTube publishing
Rendering and publishing are separate. This starter does **not** upload publicly. YouTube OAuth/API setup and a clear private/unlisted/public choice will be added after rendering is tested. Never put OAuth tokens in source files; use GitHub Actions secrets.

## Current limitations
This first version renders designed scene cards, not full 2D character animation or generated realistic 3D environments. Those can be added as separate stages after the render pipeline passes its first test.
