# Ivy Clips V4 renderer contract

The V4 renderer consumes these settings while drawing every frame. They are not interface-only preferences.

## Reference influence
A project can select a visual profile and supply a reference image. The renderer samples the image's colour palette and uses the extracted palette for environment grade, sky/ground colours, character accents and contrast. The profile also controls character rendering mode, outline treatment, composition, and default camera language. Set reference_influence from 0 to 1. The reference is a style guide, not a frame to reproduce; screen UI, creator marks, exact shots and distinctive character designs are excluded.

## Character library
Characters are stable IDs loaded from data/v4_characters.json. Each shot may select one or more character_ids, set character_positions, expression, pose/action and scale. IDs and visual traits remain stable across scenes.

## Scene templates
A scene can select template_id from data/v4_scene_templates.json. Explicit scene fields override template defaults. Templates include framing, camera, lighting, character scale/positions, environment and props.

## Camera and motion
Supported camera moves: static, push_in, pull_out, pan_left, pan_right, slow_dolly, tracking_left, tracking_right, orbit_left, orbit_right, tilt_up and tilt_down. Camera movement is applied as a frame-by-frame image transform. Camera easing supports linear, ease_in, ease_out, smoother and ease_in_out. Character motion supports idle, talk, explain, point, think, walk, run, celebrate and react with anticipation, action and settle phases.

## Current implementation boundary
The V4 Python/Pillow renderer executes these features on the GitHub Actions renderer. It still renders stylised 2D characters over illustrated/procedural backgrounds; it does not claim fully rigged 3D characters or physically simulated 3D camera paths. The renderer remains compatible with the existing FFmpeg MP4 pipeline.
