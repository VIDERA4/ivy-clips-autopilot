# Ivy Clips V4 storyboard schema

Each scene should support these fields (optional fields may be omitted where the current renderer cannot yet execute them):

- id, start_seconds, duration, narration, visual_purpose
- environment, environment_profile, time_of_day, weather, props
- character_ids, character_positions, start_pose, action, end_pose, expression
- shot_size, camera_angle, camera, camera_speed, camera_easing, focus_target, depth_of_field
- lighting_profile, foreground, midground, background, continuity_notes
- reference_image_ids, image_prompt, motion_prompt
- transition, sfx_cues, caption

A project-level style profile should include aspect ratio, frame rate, resolution, colour treatment, outline treatment, character rendering mode, environment rendering mode, lighting defaults and camera defaults.

The renderer must consume supported fields when producing frames. Unknown metadata may be retained in storyboard JSON but must not be described as implemented until an actual renderer path uses it.
