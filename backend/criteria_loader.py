"""Curriculum and teacher-approved criteria loader for AI_Updated."""

import json
from pathlib import Path
from typing import Any, Dict, List, Optional

from . import config


def load_curriculum(path: Optional[Path] = None) -> Dict[str, Any]:
    target = path or config.CURRICULUM_JSON_PATH
    with open(target, "r", encoding="utf-8") as fh:
        return json.load(fh)


def get_lesson(lesson_number: int, path: Optional[Path] = None) -> Optional[Dict[str, Any]]:
    curriculum = load_curriculum(path)
    for lesson in curriculum.get("lessons", []):
        if int(lesson.get("lesson_number", 0)) == int(lesson_number):
            return lesson
    return None


def get_lesson_summary_list(
    best_stars_by_lesson: Optional[Dict[int, int]] = None,
    curriculum_path: Optional[Path] = None,
) -> List[Dict[str, Any]]:
    curriculum = load_curriculum(curriculum_path)
    best_map = best_stars_by_lesson or {}
    default_min_stars = int(curriculum["unlock_rule"]["min_stars_to_unlock"])

    summaries: List[Dict[str, Any]] = []
    prev_active_and_passed = True

    for lesson in curriculum.get("lessons", []):
        num = int(lesson["lesson_number"])
        ref_file = lesson.get("reference_video_filename")
        ref_exists = bool(ref_file and (config.REFERENCE_VIDEOS_DIR / ref_file).is_file())
        approved = lesson.get("approved_criteria", [])
        scorable_count = sum(1 for c in approved if c.get("enabled_for_scoring"))
        unmeasured_count = sum(1 for c in approved if not c.get("enabled_for_scoring"))
        is_active = lesson.get("status") == "ACTIVE" and len(approved) > 0 and ref_exists
        min_stars = int(lesson.get("min_stars_to_unlock", default_min_stars))
        best_stars = int(best_map.get(num, 0))

        if num == 1:
            prerequisite_met = True
            is_unlocked = is_active
            unlock_state = "ACTIVE" if is_unlocked else "LOCKED_AWAITING_CRITERIA"
            unlock_note = (
                "Completed with 4+ stars."
                if (is_unlocked and best_stars >= min_stars)
                else "Available now — earn 4–5 stars to unlock the next lesson."
            )
        else:
            # Sequential unlock: strictly depends on the immediately preceding active lesson passing
            # AND never unlocks Lessons 3-5 just because Lesson 1 earned 5 stars.
            prerequisite_met = prev_active_and_passed
            if prerequisite_met and is_active:
                is_unlocked = True
                unlock_state = "ACTIVE"
                unlock_note = "Unlocked! Ready for practice."
            elif prerequisite_met and not is_active:
                is_unlocked = False
                unlock_state = "PREREQUISITE_MET_AWAITING_CRITERIA"
                unlock_note = (
                    "Step 1 complete! This lesson awaits its teacher-approved evaluation criteria."
                )
            else:
                is_unlocked = False
                unlock_state = "LOCKED"
                unlock_note = "Complete the previous lesson with 4–5 stars to unlock."

        summaries.append({
            "lesson_number": num,
            "slug": lesson["slug"],
            "title": lesson["title"],
            "sollukattu": lesson.get("sollukattu"),
            "description": lesson.get("description"),
            "reference_video_filename": ref_file,
            "reference_video_url": f"/reference_videos/{ref_file}" if (ref_exists and num == 1) else None,
            "reference_available_on_disk": ref_exists,
            "status": lesson.get("status"),
            "is_active": is_active,
            "is_unlocked": is_unlocked,
            "unlock_state": unlock_state,
            "lesson1_prerequisite_met": prerequisite_met,
            "unlock_note": unlock_note,
            "min_stars_to_unlock": min_stars,
            "best_stars": best_stars,
            "approved_criteria_count": len(approved),
            "scorable_criteria_count": scorable_count,
            "unmeasured_criteria_count": unmeasured_count,
            "timing_requirements": lesson.get("timing_requirements", []),
        })

        # Only an active lesson that achieved >= min_stars unlocks the *next* sequential lesson.
        prev_active_and_passed = is_active and (best_stars >= min_stars)

    return summaries
