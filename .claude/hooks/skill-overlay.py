#!/usr/bin/env python3
"""Adds this repo's tweaks on top of shared skills.

The skills are shared by every project (`~/.claude/skills`, plugins) and stay
untouched. What this repo changes lives in `.claude/overlays/<skill>.md`; this
hook appends that text to the context when the skill is loaded, either typed
by the user (`/implement`) or called by Claude through the Skill tool.
"""

import json
import re
import sys
from pathlib import Path

OVERLAYS = Path(__file__).resolve().parent.parent / "overlays"

# `/skill`, or `/plugin:skill`, at the start of the prompt.
SLASH_COMMAND = re.compile(r"^\s*/(?:[\w-]+:)?([\w-]+)")


def skill_name(payload: dict):
    if payload.get("hook_event_name") == "UserPromptSubmit":
        match = SLASH_COMMAND.match(payload.get("prompt", ""))
        return match.group(1) if match else None
    return payload.get("tool_input", {}).get("skill", "").split(":")[-1] or None


def main() -> None:
    payload = json.load(sys.stdin)
    name = skill_name(payload)
    overlay = OVERLAYS / f"{name}.md" if name else None
    if overlay is None or not overlay.is_file():
        return
    print(
        json.dumps(
            {
                "hookSpecificOutput": {
                    "hookEventName": payload["hook_event_name"],
                    "additionalContext": overlay.read_text(),
                }
            }
        )
    )


if __name__ == "__main__":
    main()
