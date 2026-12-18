# Ivy Clips Autopilot 2.0

A zero-cost-to-start video pipeline for narrated vertical Shorts. It uses Python/Pillow for frame generation, FFmpeg for MP4 encoding, and eSpeak NG for offline text-to-speech. No paid API or API key is required.

## Ivy Clips 2.0 features
- 1080x1920 vertical video at 15 FPS.
- Animated 2D stickman with simple walking and gesturing cycles.
- Procedurally drawn cinematic environments (office, city, studio and home) with perspective and depth effects.
- British English or US English offline synthetic narration.
- Captions, scene headings, progress indicator and automatic scene timing.
- Manual GitHub Actions workflow and downloadable MP4 artifact.

**Visual note:** The environments are stylized, procedurally drawn pseudo-3D scenes, not photorealistic 3D renders. The character animation is a lightweight 2D stickman rig, not a full character animation suite.

## Cloud render (recommended)
1. Open the repository **Actions** tab.
2. Select **Render Ivy Clips Short** and tap **Run workflow**.
3. Keep `examples/storyboard.json`.
4. Choose `en-gb` or `en-us` and leave speed at `155` for the first test.
5. Start the workflow.
6. Download `ivy-clips-video` from the completed run's Artifacts section.

The workflow is manual. It does not publish to YouTube.

## Local setup
Requires Python 3.11+, FFmpeg and eSpeak NG.

```bash
python -m pip install -r requirements.txt
python -m engine.render --storyboard examples/storyboard.json --output dist/ivy-clips.mp4 --voice en-gb --speed 155
```

## Storyboard format
Each scene supports:
- `duration`: minimum scene duration in seconds.
- `heading`: on-screen scene title.
- `caption`: on-screen caption.
- `narration`: text spoken by the offline TTS voice (falls back to caption).
- `environment`: `office`, `city`, `studio` or `home`.
- `action`: `talk` or `explain`.

See `examples/storyboard.json` for a working example.

## Cost and limitations
The renderer and voice generation run with free open-source tools on the GitHub-hosted runner. GitHub Actions usage is subject to the repository/account's included minutes and usage limits. eSpeak NG is intentionally synthetic and less natural than premium cloud voices. No paid image generation is included. The current backgrounds are procedural pseudo-3D artwork; photorealistic AI backgrounds would require separately supplied assets or a suitable free service.

## YouTube
YouTube upload is not enabled yet. Rendering remains separate from publishing; a later integration should use YouTube's official OAuth flow and require explicit approval before uploading.
