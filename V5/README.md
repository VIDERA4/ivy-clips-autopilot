# Ivy Clips Autopilot V5

V5 is the next development stage of the existing Ivy Clips Autopilot project.

## Branch and preservation
- V5 branch: `ivy-clips-v5/development`
- V4 source baseline: draft PR #5, branch `ivy-clips-v4/production-kit-integration`
- V4 is preserved. Do not merge, rewrite, or commit V5 changes to the V4 branch or `main`.
- V5 inherits the V4 renderer, storyboard pipeline, audio timing, contact sheets, QA checks, Android integration, production-kit documentation, and character/environment/prop catalogues.

## V5 priorities
1. Inspect and resolve the Three.js browser-loading/renderer readiness issue.
2. Upgrade environments with richer layered geometry, painted materials, coherent lighting, depth and composition.
3. Implement the intended toon/outline and post-processing look in the actual render path.
4. Improve character animation: continuous idle, expressive actions, anticipation, follow-through, settle and scene-to-scene continuity.
5. Improve camera paths, staging, focus and reference-driven shot composition.
6. Use the production kit and its reusable character library as source material; preserve stable character IDs and designs.
7. Strengthen visual review: representative frames, contact sheets, render QA and final MP4 inspection.
8. Keep Android controls and the V5 render workflow aligned with the engine.

## Authentication and account continuity
- Preserve the existing V4 GitHub connection/token storage and workflow access; do not ask the user to create a second GitHub token unless a verified permission issue requires it.
- The inspected V4 Android source currently stores an encrypted GitHub personal access token using Android Keystore and uses it for GitHub API/workflow access.
- No separate OAuth/login identity-provider integration or shared user-account database was found in the inspected V4 Android manifest, Gradle configuration, or workflow source.
- Therefore, do not claim that existing app login accounts can be shared until an actual identity provider/account system is identified. Keep the existing GitHub connection behavior intact while investigating this separately.

## Release safety
- Give V5 a distinct Android application ID before installing alongside V4, so it cannot replace the existing app.
- Do not alter V4 release configuration or credentials.
- Run tests and APK builds against the V5 branch only.
- Never claim an APK, render, test, or account-sharing behavior is complete until it has been built and verified.


## Milestone 1 progress — Three.js browser loading

Implementation changes are staged on `ivy-clips-v5/development`:
- The local renderer server now serves explicit JavaScript/module and asset MIME types, rejects paths outside the engine directory, and reports missing files clearly.
- Startup checks verify that the renderer HTML, entry module, scene module, motion module and installed Three.js module are reachable before Chromium starts.
- The browser entry point exposes a readiness flag and a readable startup error instead of silently remaining unready.
- The render runner now waits for either readiness or a startup error and fails on browser module-loading errors.
- The Three.js CI workflow now includes the V5 development branch and supports manual dispatch.

**Status:** implementation committed; automated browser smoke-render validation is still pending. Do not mark Milestone 1 complete until the V5 workflow has run successfully and its smoke-render artifact has been checked.


## Milestone 2 progress — Rendering engine upgrade

The V5 Three.js scene renderer now has an upgraded visual foundation:
- Toon-shaded character meshes with dark silhouette shells and more expressive face details.
- Articulated shoulder and hip pivots for walk/run cycles, talk, point, wave, think, celebrate and reaction gestures.
- More layered environment geometry, including depth planes, skyline/ridge silhouettes, trees, foreground framing and scene props.
- Camera framing presets for establishing, wide, full-body, medium, close-up and insert shots, with directional movement.
- Stable character colour selection derived from character IDs to reduce appearance changes when scene ordering changes.

**Status:** code is committed on the V5 development branch. The Three.js CI and smoke-render checks are running; this milestone is not complete until the browser render, visual contact sheet and QA report have been inspected. V4 and main remain unchanged.


## Milestone 2 progress — Audio timing

The audio timeline now uses one shared frame clock:
- Each scene is allocated enough whole video frames for the longer of its storyboard duration or measured narration plus padding.
- Scene start/end frame indices are contiguous, so rounding cannot introduce frame gaps or overlaps.
- Audio segment boundaries are derived from those same frame indices at 48 kHz.
- The renderer resamples narration, pads and trims each segment to its exact allocated sample count, and checks the assembled audio duration against the video timeline.
- The render fails if the captured frame count differs from the timing map.
- Regression coverage checks narration expansion, contiguous frame boundaries, audio sample alignment, and invalid timing input.

**Verification:** Core timing checks passed in an isolated Python run. The repository's GitHub Actions browser render has not yet produced a run/artifact for this commit, so end-to-end MP4 synchronization is still awaiting CI verification. Keep Milestone 2 marked implementation-complete / verification-pending until that render is inspected.
