# Ivy Clips V4 production-kit integration

This directory preserves the uploaded Claude production instructions and companion design references in the repository.

## Source-derived requirements
- Audio-first timing and exact script preservation.
- Shot-by-shot storyboard and camera direction.
- Reusable character identity and continuity.
- Detailed 3D environments with painted materials and coherent lighting.
- Character/world integration, shadows, scale and occlusion.
- Purposeful camera movement and character animation.
- Preview contact sheets and technical QA before full export.

## Important architecture difference
The uploaded kit's original engine is a Three.js/Playwright renderer with frame-based scene functions. The current main branch of Ivy Clips Autopilot uses a Python/Pillow frame renderer, FFmpeg, Blender background plates and a Kotlin Android app. Copying the skill text alone does not make the renderer behave like the original kit.

## Renderer work still required
1. Add a validated V4 project/style profile and storyboard fields.
2. Add reusable character definitions and per-shot character selection.
3. Add scene templates and environment/lighting profiles.
4. Add camera framing, angle, movement, easing and focus controls to the actual frame renderer.
5. Add action/pose presets and continuous character motion.
6. Add reference-image ingestion and reference-profile controls; reference observations must alter scene parameters and frame generation, not merely app colours.
7. Add preview/contact-sheet and QA gates.
8. Update Android UI and project persistence to expose and save these settings.
9. Add tests and build a new APK only after renderer integration is complete.

No claim is made here that those renderer features are already implemented. This commit adds the production source package and an explicit integration contract.
