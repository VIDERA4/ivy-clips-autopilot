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



## Offline-first Android production roadmap

**Product requirement:** the Android app must be able to create and save a complete MP4 without GitHub Actions, a cloud renderer, or an internet connection. GitHub is only for downloading app updates and optional model/assets packs.

### Local Android pipeline (required implementation)
1. Accept the topic, exact user narration script, and 60/75/90-second target.
2. Generate a deterministic storyboard locally from the supplied script. Do not call Gemini or any network API in offline mode.
3. Use Android's on-device TextToSpeech engine with an installed offline English voice. Check voice availability before rendering; never silently fall back to a network voice.
4. Render animated stick-character scenes and procedural 3D-looking environments locally using Android graphics APIs. Reuse the scene data and timing model in `engine/storyboard.py` and `engine/render.py`; do not require Blender on the phone.
5. Encode H.264 video and mux narration audio locally using Android MediaCodec and MediaMuxer.
6. Save the MP4 under Movies/Ivy Clips and storyboard PNG under Pictures/Ivy Clips using MediaStore.
7. Keep rendering in a foreground service with progress, cancellation, and recovery from app backgrounding or interruption.
8. Verify the finished MP4 can be opened and played before reporting success.

### Offline acceptance tests
- Enable airplane mode before opening the production screen.
- Enter a topic and a complete narration script.
- Produce 60, 75, and 90-second outputs without any network request.
- Confirm the narration is derived from the supplied script, with no invented lines.
- Confirm video duration, audio track, portrait dimensions, and successful playback.
- Confirm both MP4 and storyboard appear in the public Gallery folders.
- Confirm missing offline TTS voice data produces a clear setup message instead of a network request.

### Current implementation status
The local storyboard JSON/PNG export exists. The current full MP4 path still dispatches GitHub Actions and is therefore online-only. The native Android video encoder, local TTS-to-audio pipeline, and offline scene renderer are not yet implemented. Do not label full video production as offline until the acceptance tests above pass.

## Android one-tap production (feature branch)

The Android app now has a topic field, a full voice-over script field, duration selection and a **Create Complete Video** action. On first use, connect a GitHub fine-grained personal access token with:
- **Actions: Read and write**
- **Contents: Read-only**

The app encrypts the token using Android Keystore on the device. It sends the topic, exact supplied script and duration to the repository's GitHub Actions renderer, waits for the job, downloads the MP4 artifact and saves the video to **Movies/Ivy Clips**. It also saves a storyboard PNG to **Pictures/Ivy Clips**.

The app needs an internet connection while the cloud render runs. The cloud workflow uses Blender-rendered low-poly 3D environment plates, animated 2D stick-character overlays, eSpeak NG synthesized British-English narration, FFmpeg and subtitles. Characters are 2D overlays rather than fully 3D rigged people; the voice is synthetic rather than a recorded human voice. Rendering is not performed offline on the Android device.

This feature must be merged into `main` before the app can dispatch the workflow on `main`. After merging, install the newly built Android APK from the **Build Ivy Clips Android APK** GitHub Actions artifact.

## YouTube publishing
Not included by design. Uploading, OAuth permissions and channel integration will be developed separately after the video-generation pipeline is tested.


## Offline mobile progress (December 2026)

Implemented in the Android app:
- Script-driven local storyboard JSON and PNG export to Pictures/Ivy Clips.
- Scene narration is partitioned by word ranges so scene generation does not duplicate sentence fragments merely to fill the selected scene count.
- Optional local voice-over generation through Android TextToSpeech. The app selects an installed English (UK) voice only when Android marks it as not requiring a network connection; otherwise it stops with an installation message.
- Generated voice-over WAV files are exported to Music/Ivy Clips.

Still not implemented:
- Native Android MP4 rendering and muxing.
- Local animated character/environment renderer.
- Combining offline narration with the encoded video.
- End-to-end airplane-mode validation on a physical Android phone.

The existing complete-video button remains the cloud GitHub Actions workflow and requires internet access. The offline storyboard and offline voice-over are separate local features; they do not yet produce a finished MP4.
