# Ivy Clips Autopilot 3.0

A zero-cost-to-start production pipeline for 60, 75 or 90-second vertical YouTube Shorts. It combines a topic-to-storyboard planner, optional Gemini-generated storyboards, free local Piper neural text-to-speech, animated 2D stick characters, Blender-rendered low-poly 3D environments, camera motion, transitions and timed phrase captions.

**YouTube publishing is intentionally not included.** The workflow only creates downloadable video and storyboard files.

## Version 3.0 features
- Topic input generates an 8, 10 or 12-scene storyboard for 60, 75 or 90 seconds.
- Creator Script mode accepts your exact narration and divides it across scenes without AI rewriting it.
- Piper neural text-to-speech is the default, runs locally in the GitHub Actions runner, and requires no API key or paid voice subscription; eSpeak NG is available as a lightweight offline fallback.
- Optional Gemini API storyboard generation when a `GEMINI_API_KEY` repository secret is configured and free-tier access is available.
- Offline template storyboard generation when no Gemini key is configured.
- 2D stick-character animation with multiple gestures, walking, expressions and narration-driven mouth movement.
- Blender-rendered 3D environments: city, office, studio, home, street and warehouse, with a procedural fallback if Blender backgrounds are unavailable.
- Camera movement options: push-in, pull-out, pan left and pan right.
- Crossfade-style scene transitions.
- Phrase-timed subtitles, scene headings and progress indicator.
- Piper British English (`en_GB-alan-medium`) or US English (`en_US-lessac-medium`) neural voices; eSpeak NG fallback.
- 1080x1920 MP4 output, plus editable storyboard JSON.

**Visual accuracy note:** Backgrounds are genuine Blender-rendered low-poly 3D scenes, not photorealistic AI-generated scenes. Stickman characters are 2D overlays. Mouth movement is approximate narration-driven animation, not phoneme-accurate lip-sync. Captions are phrase-timed estimates, not word-level forced alignment. Mouth movement is approximate narration-driven animation, not phoneme-accurate lip-sync. Captions are phrase-timed estimates, not word-level forced alignment.

## Run from GitHub Actions
1. Open the repository **Actions** tab.
2. Select **Ivy Clips 3.0 - Generate and Render**.
3. Tap **Run workflow**.
4. Enter a topic and optionally paste your complete narration script. If a script is supplied, it takes priority and is preserved as written.
5. Choose 60, 75 or 90 seconds.
6. Choose whether to use Gemini AI when no creator script is supplied.
7. Choose free Piper neural narration (default) or lightweight eSpeak NG offline narration.
8. Start the workflow.
9. Download the `ivy-clips-3-video-and-storyboard` artifact.

The ZIP includes `ivy-clips.mp4` and `storyboard.json`.

## Free Piper voice setup
Piper is installed automatically from `requirements.txt`. The default voice is `en_GB-alan-medium`; you can select `en_US-lessac-medium` in the workflow. Voice models are downloaded and cached during the job. No API key, subscription or paid TTS service is required. Voice models have their own licenses; check the selected model card before redistributing voice files.

## Optional Gemini setup
For AI-generated scripts and scene planning, add a Gemini API key as a repository Actions secret named `GEMINI_API_KEY`. The workflow never prints the key. Select **Use Gemini AI** when running the workflow.

Gemini free-tier availability, quotas, model access and terms can change. If no key is set, the generator automatically uses its offline template planner. No paid API is required for offline mode.

## Local setup
Requires Python 3.11+, FFmpeg, Piper TTS (installed from requirements), eSpeak NG for fallback, and Blender for true 3D environment plates. Without Blender backgrounds, the renderer falls back to procedural illustrated environments.

```bash
python -m pip install -r requirements.txt
python -m engine.storyboard --topic "The rise of artificial intelligence" --duration 60 --output dist/storyboard.json
python -m engine.render --storyboard dist/storyboard.json --output dist/ivy-clips.mp4 --target-duration 60 --tts-provider piper --piper-voice en_GB-alan-medium
```

To use your own script locally, save it as UTF-8 text and add `--script-file path/to/script.txt` to the storyboard command. To request Gemini generation locally, set `GEMINI_API_KEY` in your environment and add `--ai` to the storyboard command.

## Storyboard scene fields
Each scene supports:
- `duration`: minimum scene duration in seconds.
- `heading`: short on-screen title.
- `caption`: subtitle text.
- `narration`: spoken narration.
- `environment`: city, office, studio, home, street or warehouse.
- `action`: talk, explain, walk, think, point or celebrate.
- `camera`: static, push_in, pull_out, pan_left or pan_right.
- `character`: ivy or companion.
- `transition`: crossfade or cut.

## Cost and limits
Python, Pillow, FFmpeg, Piper and eSpeak NG are open-source. GitHub-hosted Actions usage is subject to the account's included minutes and usage limits. Gemini API use is optional and depends on available free-tier quota; it is not guaranteed to remain free. No paid image generation or paid TTS is required. Rendering 90-second videos takes longer and may use more GitHub Actions minutes.

## YouTube publishing
Not included by design. Uploading, OAuth permissions and channel integration will be developed separately after the video-generation pipeline is tested.
