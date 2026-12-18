"""Generate 60-90 second Ivy Clips storyboards.

Without GEMINI_API_KEY this uses a deterministic offline story planner.
With GEMINI_API_KEY it can ask Gemini for a structured storyboard.
"""
import argparse
import json
import os
import urllib.request
from pathlib import Path

SCENE_COUNT = {60: 8, 75: 10, 90: 12}
ENVIRONMENTS = ["city", "office", "studio", "home", "street", "warehouse"]
ACTIONS = ["talk", "explain", "walk", "think", "point", "celebrate"]


def script_story(topic, script, duration):
    """Split the user's exact narration across scenes without rewriting or adding words."""
    count = SCENE_COUNT[duration]
    words = script.strip().split()
    if not words:
        raise ValueError("The supplied voice-over script is empty.")
    chunks = [" ".join(words[round(i*len(words)/count):round((i+1)*len(words)/count)]) for i in range(count)]
    headings = ["THE HOOK", "THE BACKGROUND", "THE FIRST TURN", "WHAT CHANGED",
                "THE BIG REVEAL", "THE CONSEQUENCE", "THE LESSON", "THE TAKEAWAY",
                "A CLOSER LOOK", "WHY IT MATTERS", "WHAT COMES NEXT", "THE FINAL THOUGHT"]
    scenes = []
    for i, narration in enumerate(chunks):
        scenes.append({
            "duration": duration / count, "heading": headings[i],
            "caption": " ".join(narration.split()[:14]), "narration": narration,
            "environment": ENVIRONMENTS[i % len(ENVIRONMENTS)],
            "action": ACTIONS[i % len(ACTIONS)],
            "camera": ["push_in", "pan_left", "pan_right", "pull_out"][i % 4],
            "character": "ivy" if i % 3 else "companion", "transition": "crossfade"
        })
    return {"title": topic.strip().rstrip(".!?")[:80], "duration_target": duration,
            "generation_mode": "user-script", "script_source": "user-provided", "scenes": scenes}

def offline_story(topic, duration):
    count = SCENE_COUNT[duration]
    clean = topic.strip().rstrip(".!?")
    beats = [
        ("THE QUESTION", f"What makes {clean} worth understanding? Start with the question that pulls people in."),
        ("THE BACKGROUND", f"To understand {clean}, first look at the situation behind it."),
        ("THE FIRST TURN", f"The first important change gives this story its direction."),
        ("WHAT CHANGED", f"Look closely at the details. They help explain why {clean} matters."),
        ("THE BIG REVEAL", f"Here is the part many people overlook when they hear about {clean}."),
        ("THE CONSEQUENCE", f"This is where the effects become easier to see."),
        ("THE LESSON", f"The wider lesson is about understanding the facts, not jumping to conclusions."),
        ("THE TAKEAWAY", f"Now you know the key ideas behind {clean}. Follow Ivy Clips for more stories."),
        ("A CLOSER LOOK", f"There is more context worth exploring before drawing a conclusion."),
        ("WHY IT MATTERS", f"The details show why this topic continues to matter."),
        ("WHAT COMES NEXT", f"The next chapter will depend on the choices and events that follow."),
        ("THE FINAL THOUGHT", f"Keep asking questions, checking evidence and learning more.")
    ]
    scenes = []
    for i in range(count):
        heading, narration = beats[i]
        env = ENVIRONMENTS[i % len(ENVIRONMENTS)]
        action = ACTIONS[i % len(ACTIONS)]
        scenes.append({
            "duration": duration / count,
            "heading": heading,
            "caption": narration,
            "narration": narration,
            "environment": env,
            "action": action,
            "camera": ["push_in", "pan_left", "pan_right", "pull_out"][i % 4],
            "character": "ivy",
            "transition": "crossfade"
        })
    return {
        "title": clean[:80],
        "duration_target": duration,
        "generation_mode": "offline-template",
        "scenes": scenes
    }

def gemini_story(topic, duration, model):
    api_key = os.environ.get("GEMINI_API_KEY")
    if not api_key:
        raise RuntimeError("GEMINI_API_KEY is not configured.")
    count = SCENE_COUNT[duration]
    prompt = f"""Create a fact-conscious YouTube Shorts storyboard about: {topic}
Target runtime: {duration} seconds. Return exactly {count} scenes.
Each scene must have: duration (number), heading (max 7 words), caption (one short subtitle),
narration (natural spoken narration), environment (one of city, office, studio, home, street, warehouse),
action (one of talk, explain, walk, think, point, celebrate),
camera (one of static, push_in, pull_out, pan_left, pan_right),
character (ivy or companion), transition (crossfade or cut).
Aim for about {int(duration*2.2)} to {int(duration*2.5)} spoken words total.
Do not invent real-world facts, dates, statistics or quotations. If the topic is factual,
use cautious language and mark claims that need source verification in a final note.
Return JSON only with title and scenes."""
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
    payload = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"responseMimeType": "application/json"}
    }
    req = urllib.request.Request(
        url, data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json", "x-goog-api-key": api_key}, method="POST"
    )
    with urllib.request.urlopen(req, timeout=90) as response:
        data = json.loads(response.read().decode("utf-8"))
    text = data["candidates"][0]["content"]["parts"][0]["text"]
    result = json.loads(text)
    scenes = result.get("scenes", [])
    if len(scenes) != count:
        raise ValueError(f"Gemini returned {len(scenes)} scenes; expected {count}.")
    allowed_env = set(ENVIRONMENTS)
    allowed_actions = set(ACTIONS)
    for scene in scenes:
        scene["environment"] = scene.get("environment", "city")
        scene["action"] = scene.get("action", "talk")
        scene["camera"] = scene.get("camera", "static")
        scene["character"] = scene.get("character", "ivy")
        scene["transition"] = scene.get("transition", "crossfade")
        if scene["environment"] not in allowed_env: scene["environment"] = "city"
        if scene["action"] not in allowed_actions: scene["action"] = "talk"
        if scene["camera"] not in {"static", "push_in", "pull_out", "pan_left", "pan_right"}: scene["camera"] = "static"
        if scene["character"] not in {"ivy", "companion"}: scene["character"] = "ivy"
        if scene["transition"] not in {"crossfade", "cut"}: scene["transition"] = "crossfade"
        scene["duration"] = float(scene.get("duration", duration/count))
        scene["narration"] = str(scene.get("narration", ""))
        scene["caption"] = str(scene.get("caption", scene["narration"][:110]))
        scene["heading"] = str(scene.get("heading", "THE STORY"))
    result["duration_target"] = duration
    result["generation_mode"] = "gemini"
    return result

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--topic", required=True)
    parser.add_argument("--duration", type=int, choices=[60, 75, 90], default=60)
    parser.add_argument("--output", default="examples/generated-storyboard.json")\n    parser.add_argument("--script-file", help="Optional UTF-8 file containing the exact voice-over narration.")
    parser.add_argument("--ai", action="store_true", help="Use Gemini when GEMINI_API_KEY is configured.")
    parser.add_argument("--model", default=os.environ.get("GEMINI_MODEL", "gemini-3.8-flash"))
    args = parser.parse_args()
    if args.ai and os.environ.get("GEMINI_API_KEY"):
        result = gemini_story(args.topic, args.duration, args.model)
    elif args.script_file:
        script = Path(args.script_file).read_text(encoding="utf-8")
        result = script_story(args.topic, script, args.duration)
    else:
        result = offline_story(args.topic, args.duration)
        if args.ai:
            result["generation_note"] = "No Gemini key configured; generated with the offline template planner."
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Created {len(result['scenes'])} scenes: {output} ({result['generation_mode']})")

if __name__ == "__main__":
    main()
