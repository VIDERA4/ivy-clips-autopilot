# Ivy Clips Autopilot 3.0

A zero-cost-to-start production pipeline for 60, 75 or 90-second vertical YouTube Shorts. It combines a topic-to-storyboard planner, optional Gemini-generated storyboards, offline text-to-speech, animated 2D stick characters, Blender-rendered low-poly 3D environments, camera motion, transitions and timed phrase captions.

**YouTube publishing is intentionally not included.** The workflow only creates downloadable video and storyboard files.

## Version 3.0 features
- Topic input generates an 8, 10 or 12-scene storyboard for 60, 75 or 90 seconds.
- Optional Gemini API storyboard generation when a `GEMINI_API_KEY` repository secret is configured and free-tier access is available.
- Offline template storyboard generation when no Gemini key is configured.
- 2D stick-character animation with multiple gestures, walking, expressions and narration-driven mouth movement.
- Blender-rendered 3D environments: city, office, studio, home, street and warehouse, with a procedural fallback if Blender backgrounds are unavailable.
- Camera movement options: push-in, pull-out, pan left and pan right.
- Crossfade-style scene transitions.
- Phrase-timed subtitles, scene headings and progress indicator.
- Offline British English or US English TTS using eSpeak NG.
- 1080x1920 MP4 output, plus editable storyboard JSON.

**Visual accuracy note:** Backgrounds are genuine Blender-rendered low-poly 3D scenes, not photorealistic AI-generated scenes. Stickman characters are 2D overlays. Mouth movement is approximate narration-driven animation, not phoneme-accurate lip-sync. Captions are phrase-timed estimates, not word-level forced alignment. Mouth movement is approximate narration-driven animation, not phoneme-accurate lip-sync. Captions are phrase-timed estimates, not word-level forced alignment.

## Run from GitHub Actions
1. Open the repository **Actions** tab.
2. Select **Ivy Clips 3.0 - Generate and Render**.
3. Tap **Run workflow**.
4. Enter a topic.
5. Choose 60, 75 or 90 seconds.
6. Choose whether to use Gemini AI. Leave it off for the completely offline storyboard planner.
7. Choose `en-gb` or `en-us` narration and a speech speed.
8. Start the workflow.
9. Download the `ivy-clips-3-video-and-storyboard` artifact.

The ZIP includes `ivy-clips.mp4` and `storyboard.json`.

## Optional Gemini setup
For AI-generated scripts and scene planning, add a Gemini API key as a repository Actions secret named `GEMINI_API_KEY`. The workflow never prints the key. Select **Use Gemini AI** when running the workflow.

Gemini free-tier availability, quotas, model access and terms can change. If no key is set, the generator automatically uses its offline template planner. No paid API is required for offline mode.

## Local setup
Requires Python 3.11+, FFmpeg, eSpeak NG and Blender for true 3D environment plates. Without Blender backgrounds, the renderer falls back to procedural illustrated environments.

```bash
python -m pip install -r requirements.txt
python -m engine.storyboard --topic "The rise of artificial intelligence" --duration 60 --output dist/storyboard.json
python -m engine.render --storyboard dist/storyboard.json --output dist/ivy-clips.mp4 --target-duration 60 --voice en-gb --speed 155
```

To request Gemini generation locally, set `GEMINI_API_KEY` in your environment and add `--ai` to the storyboard command.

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
Python, Pillow, FFmpeg and eSpeak NG are open-source. GitHub-hosted Actions usage is subject to the account's included minutes and usage limits. Gemini API use is optional and depends on available free-tier quota; it is not guaranteed to remain free. No paid image generation or paid TTS is required. Rendering 90-second videos takes longer and may use more GitHub Actions minutes.



## Android offline production (feature branch)

The active implementation branch is `feature/offline-scene-renderer`; its draft pull request is [#4](https://github.com/VIDERA4/ivy-clips-autopilot/pull/4).

### Implemented in the Android branch
- Local storyboard generation from the exact script entered by the user.
- Local Android TextToSpeech voice-over, but only when an installed English (UK) voice is marked as not requiring a network connection.
- Procedural 2D stickman scenes with camera motion and illustrated city, office, home, warehouse and studio backgrounds.
- H.264 video-track encoding using Android MediaCodec.
- PCM WAV to AAC conversion and MP4 audio/video muxing using Android MediaCodec, MediaExtractor and MediaMuxer.
- Local MediaStore export to Movies/Ivy Clips and storyboard export to Pictures/Ivy Clips.
- The Create Complete Video button is connected to the local production pipeline.
- The Android manifest does not request the INTERNET permission, and the obsolete cloud VideoWorkflow class has been removed.

### Build status
GitHub Actions Build #40 completed successfully for commit `281f0a3` and produced a debug APK. It compiled the offline-only manifest, local H.264/AAC pipeline, reusable frame buffer, progress updates, storyboard-export handling, and enhanced 2.5D scene backgrounds with perspective grids, gradients and shadows. Later UI/screen-awake changes are being checked in Builds #41–#42. Physical-device rendering and airplane-mode validation are still outstanding.

### Known limitations and required device tests
- The current Android renderer creates procedural illustrated 2D backgrounds; it does not yet render Blender-quality 3D environments.
- Offline narration requires a compatible English (UK) voice already installed on the device.
- Verify the device's H.264 YUV input support, WAV compatibility, AAC output, audio/video timing, 60/75/90-second render stability and Gallery playback.
- Run a complete airplane-mode test on a physical Android phone before describing the app as proven fully offline.
- A successful Gradle build proves compilation and packaging only; it does not prove real-device video rendering or playback.

## YouTube publishing
Not included by design. Uploading, OAuth permissions and channel integration will be developed separately after the video-generation pipeline is tested.


