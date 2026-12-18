"""Lesson 1 evaluator strictly implementing the 7 teacher-approved criteria with MediaPipe + FastDTW."""

import math
from typing import Any, Dict, List, Optional

import numpy as np
from fastdtw import fastdtw
from scipy.spatial.distance import euclidean

from . import config


def _build_movement_dtw_vector(f: Dict[str, Any]) -> np.ndarray:
    """Movement-landmark descriptor for FastDTW temporal alignment (no technical posture assumptions)."""
    np_pose = f.get("norm_pose", {})
    lk = np_pose.get("lk", (-0.25, 0.7))
    rk = np_pose.get("rk", (0.25, 0.7))
    la = np_pose.get("la", (-0.2, 1.3))
    ra = np_pose.get("ra", (0.2, 1.3))
    lhe = np_pose.get("lhe", (-0.2, 1.35))
    rhe = np_pose.get("rhe", (0.2, 1.35))
    l_heel = f["left_heel_y"] if f.get("left_heel_y") is not None else lhe[1]
    r_heel = f["right_heel_y"] if f.get("right_heel_y") is not None else rhe[1]
    return np.array([
        float(np.clip(lk[0], -2.0, 2.0)),
        float(np.clip(rk[0], -2.0, 2.0)),
        float(np.clip(la[1] - lk[1], -0.5, 2.0)),
        float(np.clip(ra[1] - rk[1], -0.5, 2.0)),
        float(np.clip(l_heel, 0.0, 2.5)),
        float(np.clip(r_heel, 0.0, 2.5)),
        float(np.clip(lhe[0], -2.0, 2.0)),
        float(np.clip(rhe[0], -2.0, 2.0)),
    ], dtype=np.float32)


def _score_to_stars(score_pct: float, star_thresholds: Dict[str, float]) -> int:
    for star in (5, 4, 3, 2, 1):
        cutoff = float(star_thresholds.get(str(star), star * 18.0))
        if score_pct >= cutoff:
            return star
    return 0


def _evaluate_araimandi_head_to_hip(
    s_feats: List[Dict[str, Any]],
    crit_cfg: Dict[str, Any],
) -> Dict[str, Any]:
    """
    Detects head and hip landmarks via MediaPipe, computes head-to-hip reference measurement,
    evaluates vertical lowering of the hip (target: 15% of vertical head-to-hip), and validates
    camera/baseline stability before allowing use in star scoring.
    """
    valid_frames = [
        f for f in s_feats
        if f.get("head_conf", 0.0) >= config.MIN_JOINT_VISIBILITY
        and f.get("torso_conf", 0.0) >= config.MIN_JOINT_VISIBILITY
        and f.get("lower_conf", 0.0) >= config.MIN_JOINT_VISIBILITY
        and f.get("head_to_hip_v", 0.0) > 0.05
    ]

    min_baseline_frames = int(crit_cfg.get("min_baseline_frames", 4))
    if len(valid_frames) < max(6, min_baseline_frames + 3):
        return {
            "validated": False,
            "status": "UNCERTAIN",
            "reason": "Insufficient frames with visible head, hip, and leg landmarks.",
            "head_to_hip_ref": None,
            "hip_lowering_ratio": None,
        }

    h2h_vals = np.array([float(f["head_to_hip_v"]) for f in valid_frames], dtype=np.float64)
    hip_y_vals = np.array([float(f["mid_hip_y"]) for f in valid_frames], dtype=np.float64)
    ank_y_vals = np.array([float(f["mid_ankle_y"]) for f in valid_frames], dtype=np.float64)

    head_to_hip_ref = float(np.median(h2h_vals))
    h2h_cv = float(np.std(h2h_vals) / max(1e-5, float(np.mean(h2h_vals))))
    max_cv = float(crit_cfg.get("max_head_to_hip_cv", 0.08))

    # Validate static camera / consistent subject scale
    if h2h_cv > max_cv:
        return {
            "validated": False,
            "status": "UNVALIDATED",
            "reason": f"Head-to-hip reference varied too much across frames (CV={h2h_cv:.3f} > {max_cv}); camera distance/framing was not steady.",
            "head_to_hip_ref": round(head_to_hip_ref, 4),
            "hip_lowering_ratio": None,
        }

    ank_shift_ratio = float(np.percentile(ank_y_vals, 90) - np.percentile(ank_y_vals, 10)) / max(1e-5, head_to_hip_ref)
    max_ank_shift = float(crit_cfg.get("max_ankle_shift_ratio", 0.12))
    if ank_shift_ratio > max_ank_shift:
        return {
            "validated": False,
            "status": "UNVALIDATED",
            "reason": f"Ankle floor baseline shifted excessively ({ank_shift_ratio:.2f} > {max_ank_shift}), so hip lowering cannot be reliably isolated from camera motion.",
            "head_to_hip_ref": round(head_to_hip_ref, 4),
            "hip_lowering_ratio": None,
        }

    # Check for upright standing baseline frames using 3D world knee angle (>= 165 deg)
    def _knee(f: Dict[str, Any]) -> Optional[float]:
        v = f.get("world_knee_angle")
        return float(v) if v is not None else (float(f["avg_knee_angle"]) if f.get("avg_knee_angle") is not None else None)

    standing_frames = [
        f for f in valid_frames
        if _knee(f) is not None and _knee(f) >= 165.0
    ]
    if len(standing_frames) < min_baseline_frames:
        return {
            "validated": False,
            "status": "UNVALIDATED",
            "reason": "No upright standing baseline detected (at least 4 upright frames needed before sitting into Araimandi to validate 15% hip lowering).",
            "head_to_hip_ref": round(head_to_hip_ref, 4),
            "hip_lowering_ratio": None,
        }

    standing_hip_y = float(np.median([float(f["mid_hip_y"]) for f in standing_frames]))
    active_frames = [
        f for f in valid_frames
        if _knee(f) is not None and _knee(f) < 162.0
    ]
    if len(active_frames) >= 4:
        active_hip_y = float(np.median([float(f["mid_hip_y"]) for f in active_frames]))
    else:
        # Student stayed standing throughout after baseline -> hip lowering is ~0
        active_hip_y = float(np.median(hip_y_vals))

    hip_lowering = max(0.0, active_hip_y - standing_hip_y)
    lowering_ratio = hip_lowering / max(1e-5, head_to_hip_ref)
    target_ratio = float(crit_cfg.get("target_lowering_ratio", 0.15))
    tol = float(crit_cfg.get("tolerance_ratio", 0.06))
    diff = abs(lowering_ratio - target_ratio)

    if diff <= tol:
        sub_score = 1.0 - (diff / max(1e-5, tol)) * 0.18
        meets = True
    else:
        sub_score = max(0.0, 0.80 - (diff - tol) / max(1e-5, target_ratio))
        meets = False

    return {
        "validated": True,
        "status": "DETECTED",
        "meets": meets,
        "sub_score": round(sub_score, 4),
        "head_to_hip_ref": round(head_to_hip_ref, 4),
        "hip_lowering_ratio": round(lowering_ratio, 4),
        "hip_lowering_pct": round(lowering_ratio * 100.0, 1),
        "confidence": round(float(np.mean([f["lower_conf"] for f in valid_frames])), 3),
    }


def evaluate_lesson1_attempt(
    student_data: Dict[str, Any],
    reference_data: Dict[str, Any],
    lesson_config: Dict[str, Any],
    unlock_rule: Optional[Dict[str, Any]] = None,
) -> Dict[str, Any]:
    """
    Evaluates a student attempt strictly using the 7 teacher-approved Tatta Adavu 1 criteria.
    Uses MediaPipe for landmarks and FastDTW for temporal alignment of speed transitions.
    Unmeasured, unvalidated, or calibration-dependent criteria never penalize the student.
    """
    if int(lesson_config.get("lesson_number", 0)) != 1 or lesson_config.get("status") != "ACTIVE":
        return {
            "valid": False,
            "error": "This step is locked until its teacher-approved evaluation criteria are supplied.",
        }

    s_feats = student_data.get("features", [])
    r_feats = reference_data.get("features", [])
    approved_criteria = lesson_config.get("approved_criteria", [])
    timing_reqs = lesson_config.get("timing_requirements", [])
    min_stars_to_unlock = int(lesson_config.get("min_stars_to_unlock", config.MIN_STARS_TO_UNLOCK))
    star_thresholds = (unlock_rule or {}).get("star_thresholds_pct", {
        "5": 88.0, "4": 74.0, "3": 56.0, "2": 36.0, "1": 16.0
    })

    overall_conf = float(np.mean([f["overall_conf"] for f in s_feats])) if s_feats else 0.0

    # Whole-attempt uncertainty gate
    if len(s_feats) < config.MIN_DETECTED_FRAMES or overall_conf < config.MIN_OVERALL_CONFIDENCE:
        uncertain_rows = [
            {
                "criterion_key": c["criterion_key"],
                "criterion_name": c["criterion_name"],
                "approved_requirement": c["approved_requirement"],
                "evaluation_state": "UNCERTAIN",
                "requires_calibration": bool(c.get("requires_calibration", False)),
                "calibration_status": c.get("calibration_status"),
                "meets_criterion": None,
                "score_pct": None,
                "observed_value": None,
                "confidence_score": round(overall_conf, 3),
                "feedback_type": "UNCERTAIN",
                "feedback_comment": c.get("uncertain_feedback") or "Insufficient pose visibility; not penalized.",
                "suggested_next_action": c.get("suggested_next_action"),
            }
            for c in approved_criteria
        ]
        return {
            "valid": True,
            "assessment_status": "UNCERTAIN",
            "confidence_status": "UNCERTAIN",
            "detection_confidence": round(overall_conf, 3),
            "stars_awarded": None,
            "overall_score": None,
            "step_passed": False,
            "next_step_unlocked": False,
            "retry_required": True,
            "overall_feedback": "Pose detection was uncertain, so this attempt was NOT scored and you were not penalized.",
            "encouraging_summary": "Step back slightly so your full head-to-foot posture is clearly visible in good lighting, then retry.",
            "strengths": [],
            "corrections": [],
            "next_actions": ["Ensure head, spine, hips, and feet are clearly inside the camera frame."],
            "criteria_results": uncertain_rows,
            "timing_requirements": timing_reqs,
            "fastdtw_summary": None,
            "aligned_keyframes": [],
            "metrics": {
                "detected_frames": len(s_feats),
                "overall_confidence": round(overall_conf, 3),
            },
        }

    # Run FastDTW temporal alignment on MediaPipe movement landmarks against Tatta_Adavu_1.mp4
    aligned_keyframes: List[Dict[str, Any]] = []
    fastdtw_summary: Optional[Dict[str, Any]] = None
    speed_cfg = next((c for c in approved_criteria if c["criterion_key"] == "speed_transitions"), {})
    dtw_radius = int(speed_cfg.get("fastdtw_radius", 12))

    if len(s_feats) >= 6 and len(r_feats) >= 6:
        s_vecs = np.array([_build_movement_dtw_vector(f) for f in s_feats])
        r_vecs = np.array([_build_movement_dtw_vector(f) for f in r_feats])
        dtw_dist, path = fastdtw(s_vecs, r_vecs, radius=dtw_radius, dist=euclidean)
        path_len = max(1, len(path))
        norm_dtw_dist = float(dtw_dist / path_len)

        s_coords = np.array([p[0] for p in path], dtype=np.float64)
        r_coords = np.array([p[1] for p in path], dtype=np.float64)
        if len(path) >= 4 and np.std(s_coords) > 1e-6:
            slope, intercept = np.polyfit(s_coords, r_coords, 1)
            pred_r = slope * s_coords + intercept
            rhythm_dev_norm = float(np.mean(np.abs(r_coords - pred_r))) / max(1.0, float(len(r_feats)))
            rhythm_consistency = max(0.0, 1.0 - rhythm_dev_norm * 4.5)
        else:
            rhythm_dev_norm = 1.0
            rhythm_consistency = 0.0

        # Check student actually performed movement transitions (prevents motionless video from scoring high)
        s_motion_mag = float(np.mean(np.linalg.norm(np.diff(s_vecs, axis=0), axis=1))) if len(s_vecs) > 1 else 0.0
        movement_factor = min(1.0, s_motion_mag / 0.08)
        pose_similarity = math.exp(-0.50 * max(0.0, norm_dtw_dist - 0.35))
        alignment_score = float(np.clip((0.60 * rhythm_consistency + 0.40 * pose_similarity) * movement_factor, 0.0, 1.0))

        fastdtw_summary = {
            "normalized_distance": round(norm_dtw_dist, 3),
            "rhythm_consistency": round(rhythm_consistency, 3),
            "transition_deviation_norm": round(rhythm_dev_norm, 3),
            "movement_activity_factor": round(movement_factor, 3),
            "temporal_alignment_score": round(alignment_score, 3),
            "disclaimer": speed_cfg.get("technical_disclaimer") or (
                "FastDTW measures temporal alignment only—not technical posture correctness."
            ),
        }

        candidates = []
        for s_idx, r_idx in path:
            sf = s_feats[s_idx]
            rf = r_feats[r_idx]
            pair_conf = min(float(sf["overall_conf"]), float(rf["overall_conf"]))
            pair_dist = float(euclidean(s_vecs[s_idx], r_vecs[r_idx]))
            rank = pair_conf * 2.0 - pair_dist * 0.7
            candidates.append({
                "s_feat_idx": int(sf.get("feat_idx", s_idx)),
                "r_feat_idx": int(rf.get("feat_idx", r_idx)),
                "s_time_sec": float(sf["time_sec"]),
                "r_time_sec": float(rf["time_sec"]),
                "pair_conf": round(pair_conf, 3),
                "rank_score": round(rank, 4),
            })
        candidates.sort(key=lambda x: x["rank_score"], reverse=True)
        for cand in candidates:
            if not aligned_keyframes:
                aligned_keyframes.append(cand)
            elif len(aligned_keyframes) < 2 and abs(cand["s_time_sec"] - aligned_keyframes[0]["s_time_sec"]) >= 1.2:
                aligned_keyframes.append(cand)
            elif len(aligned_keyframes) >= 2:
                break

    min_frames_crit = max(5, int(math.ceil(len(s_feats) * 0.35)))
    spine_vals = [float(f["spine_tilt_deg"]) for f in s_feats if f["torso_conf"] >= config.MIN_JOINT_VISIBILITY]
    head_tilt_vals = [
        float(f["head_tilt_deg"]) for f in s_feats
        if f.get("head_tilt_deg") is not None and f["head_conf"] >= config.MIN_JOINT_VISIBILITY
    ]
    head_off_vals = [
        float(f["head_offset_ratio"]) for f in s_feats
        if f.get("head_offset_ratio") is not None and f["head_conf"] >= config.MIN_JOINT_VISIBILITY
    ]

    criteria_results: List[Dict[str, Any]] = []
    scored_items: List[tuple] = []  # (sub_score, weight)
    strengths: List[str] = []
    corrections: List[str] = []
    next_actions: List[str] = []
    araimandi_meta: Dict[str, Any] = {}

    cam_calibrated = bool((lesson_config.get("camera_calibration") or {}).get("is_calibrated", False))
    face_available = bool((lesson_config.get("face_model") or {}).get("face_landmarker_available", False))

    for c in approved_criteria:
        key = c["criterion_key"]
        weight = float(c["weight"]) if c.get("weight") is not None else 1.0
        enabled = bool(c.get("enabled_for_scoring", False))

        # Criteria explicitly requiring calibration or unavailable models -> never penalize or fake full marks
        if key in ("leg_turnout", "leg_spacing", "facial_expression") or not enabled:
            state = "UNMEASURED"
            if key == "leg_spacing" and not cam_calibrated:
                state = "UNMEASURED_NEEDS_CALIBRATION"
            elif key == "leg_turnout":
                state = "UNRELIABLE_NEEDS_CALIBRATION"
            elif key == "facial_expression" and not face_available:
                state = "UNMEASURED_NO_FACE_MODEL"

            criteria_results.append({
                "criterion_key": key,
                "criterion_name": c["criterion_name"],
                "approved_requirement": c["approved_requirement"],
                "evaluation_state": state,
                "requires_calibration": True,
                "calibration_status": c.get("calibration_status"),
                "meets_criterion": None,
                "score_pct": None,
                "observed_value": None,
                "confidence_score": None,
                "feedback_type": "UNMEASURED",
                "feedback_comment": c.get("uncertain_feedback"),
                "suggested_next_action": c.get("suggested_next_action"),
            })
            continue

        if key == "araimandi_depth":
            ara = _evaluate_araimandi_head_to_hip(s_feats, c)
            araimandi_meta = ara
            if not ara.get("validated"):
                criteria_results.append({
                    "criterion_key": key,
                    "criterion_name": c["criterion_name"],
                    "approved_requirement": c["approved_requirement"],
                    "evaluation_state": ara.get("status", "UNVALIDATED"),
                    "requires_calibration": False,
                    "calibration_status": c.get("calibration_status"),
                    "meets_criterion": None,
                    "score_pct": None,
                    "observed_value": ara.get("head_to_hip_ref"),
                    "confidence_score": None,
                    "feedback_type": "UNVALIDATED",
                    "feedback_comment": f"{c['unvalidated_feedback']} ({ara.get('reason', '')})",
                    "suggested_next_action": c.get("suggested_next_action"),
                })
                continue

            sub_score = float(ara["sub_score"])
            meets = bool(ara["meets"])
            obs_pct = float(ara["hip_lowering_pct"])
            scored_items.append((sub_score, weight))
            if meets:
                fb = f"{c['positive_feedback']} (Measured lowering: {obs_pct}% of head-to-hip reference)."
                strengths.append(fb)
                fb_type = "POSITIVE"
                action = "Maintain this steady 15% head-to-hip Araimandi depth."
            else:
                fb = f"{c['corrective_feedback']} (Measured lowering: {obs_pct}% vs 15.0% target)."
                corrections.append(fb)
                fb_type = "CORRECTIVE"
                action = c.get("suggested_next_action")
                next_actions.append(action)

            criteria_results.append({
                "criterion_key": key,
                "criterion_name": c["criterion_name"],
                "approved_requirement": c["approved_requirement"],
                "evaluation_state": "VALIDATED_MEASURED",
                "requires_calibration": False,
                "calibration_status": c.get("calibration_status"),
                "meets_criterion": meets,
                "score_pct": round(sub_score * 100.0, 1),
                "observed_value": obs_pct,
                "metric_unit": "% head-to-hip",
                "confidence_score": ara.get("confidence"),
                "feedback_type": fb_type,
                "feedback_comment": fb,
                "suggested_next_action": action,
            })

        elif key == "speed_transitions":
            if fastdtw_summary is None:
                criteria_results.append({
                    "criterion_key": key,
                    "criterion_name": c["criterion_name"],
                    "approved_requirement": c["approved_requirement"],
                    "evaluation_state": "UNCERTAIN",
                    "requires_calibration": True,
                    "calibration_status": c.get("calibration_status"),
                    "meets_criterion": None,
                    "score_pct": None,
                    "observed_value": None,
                    "confidence_score": round(overall_conf, 3),
                    "feedback_type": "UNCERTAIN",
                    "feedback_comment": c.get("uncertain_feedback"),
                    "suggested_next_action": c.get("suggested_next_action"),
                })
                continue

            sub_score = float(fastdtw_summary["temporal_alignment_score"])
            target_align = float(c.get("target_min_alignment_score", 0.70))
            meets = sub_score >= target_align
            scored_items.append((sub_score, weight))
            if meets:
                fb = f"{c['positive_feedback']} (FastDTW alignment: {round(sub_score * 100, 1)}%)."
                strengths.append(fb)
                fb_type = "POSITIVE"
                action = "Keep transitions crisp; remember FastDTW measures timing alignment only."
            else:
                fb = f"{c['corrective_feedback']} (FastDTW alignment: {round(sub_score * 100, 1)}%)."
                corrections.append(fb)
                fb_type = "CORRECTIVE"
                action = c.get("suggested_next_action")
                next_actions.append(action)

            criteria_results.append({
                "criterion_key": key,
                "criterion_name": c["criterion_name"],
                "approved_requirement": c["approved_requirement"],
                "evaluation_state": "MEASURED_TIMING_ONLY",
                "requires_calibration": True,
                "calibration_status": c.get("calibration_status"),
                "technical_disclaimer": c.get("technical_disclaimer"),
                "meets_criterion": meets,
                "score_pct": round(sub_score * 100.0, 1),
                "observed_value": round(sub_score * 100.0, 1),
                "metric_unit": "% FastDTW alignment",
                "confidence_score": round(overall_conf, 3),
                "feedback_type": fb_type,
                "feedback_comment": fb,
                "suggested_next_action": action,
            })

        elif key == "spine":
            torso_conf = float(np.mean([f["torso_conf"] for f in s_feats]))
            if len(spine_vals) < min_frames_crit:
                criteria_results.append({
                    "criterion_key": key,
                    "criterion_name": c["criterion_name"],
                    "approved_requirement": c["approved_requirement"],
                    "evaluation_state": "UNCERTAIN",
                    "requires_calibration": True,
                    "calibration_status": c.get("calibration_status"),
                    "meets_criterion": None,
                    "score_pct": None,
                    "observed_value": None,
                    "confidence_score": round(torso_conf, 3),
                    "feedback_type": "UNCERTAIN",
                    "feedback_comment": c.get("uncertain_feedback"),
                    "suggested_next_action": c.get("suggested_next_action"),
                })
                continue

            med_spine = float(np.median(spine_vals))
            max_tilt = float(c.get("max_spine_tilt_deg", 10.0))
            sub_score = 1.0 if med_spine <= max_tilt else max(0.0, 1.0 - (med_spine - max_tilt) / 14.0)
            meets = med_spine <= max_tilt
            scored_items.append((sub_score, weight))
            if meets:
                fb = f"{c['positive_feedback']} (Median spine tilt: {med_spine:.1f}°)."
                strengths.append(fb)
                fb_type = "POSITIVE"
                action = "Maintain this straight vertical spine."
            else:
                fb = f"{c['corrective_feedback']} (Median spine tilt: {med_spine:.1f}° vs ≤{max_tilt:.0f}°)."
                corrections.append(fb)
                fb_type = "CORRECTIVE"
                action = c.get("suggested_next_action")
                next_actions.append(action)

            criteria_results.append({
                "criterion_key": key,
                "criterion_name": c["criterion_name"],
                "approved_requirement": c["approved_requirement"],
                "evaluation_state": "MEASURED_CONFIGURABLE_THRESHOLD",
                "requires_calibration": True,
                "calibration_status": c.get("calibration_status"),
                "meets_criterion": meets,
                "score_pct": round(sub_score * 100.0, 1),
                "observed_value": round(med_spine, 1),
                "metric_unit": "° tilt",
                "confidence_score": round(torso_conf, 3),
                "feedback_type": fb_type,
                "feedback_comment": fb,
                "suggested_next_action": action,
            })

        elif key == "head_position":
            head_conf = float(np.mean([f["head_conf"] for f in s_feats]))
            if len(head_tilt_vals) < min_frames_crit or len(head_off_vals) < min_frames_crit:
                criteria_results.append({
                    "criterion_key": key,
                    "criterion_name": c["criterion_name"],
                    "approved_requirement": c["approved_requirement"],
                    "evaluation_state": "UNCERTAIN",
                    "requires_calibration": True,
                    "calibration_status": c.get("calibration_status"),
                    "meets_criterion": None,
                    "score_pct": None,
                    "observed_value": None,
                    "confidence_score": round(head_conf, 3),
                    "feedback_type": "UNCERTAIN",
                    "feedback_comment": c.get("uncertain_feedback"),
                    "suggested_next_action": c.get("suggested_next_action"),
                })
                continue

            med_htilt = float(np.median(head_tilt_vals))
            med_hoff = float(np.median(head_off_vals))
            max_htilt = float(c.get("max_head_tilt_deg", 10.0))
            max_hoff = float(c.get("max_head_offset_ratio", 0.16))
            tilt_s = 1.0 if med_htilt <= max_htilt else max(0.0, 1.0 - (med_htilt - max_htilt) / 14.0)
            off_s = 1.0 if med_hoff <= max_hoff else max(0.0, 1.0 - (med_hoff - max_hoff) / 0.20)
            sub_score = 0.6 * tilt_s + 0.4 * off_s
            meets = (med_htilt <= max_htilt and med_hoff <= max_hoff)
            scored_items.append((sub_score, weight))
            if meets:
                fb = f"{c['positive_feedback']} (Head tilt: {med_htilt:.1f}°)."
                strengths.append(fb)
                fb_type = "POSITIVE"
                action = "Keep your head steady and level."
            else:
                fb = f"{c['corrective_feedback']} (Head tilt: {med_htilt:.1f}°, center offset: {med_hoff:.2f})."
                corrections.append(fb)
                fb_type = "CORRECTIVE"
                action = c.get("suggested_next_action")
                next_actions.append(action)

            criteria_results.append({
                "criterion_key": key,
                "criterion_name": c["criterion_name"],
                "approved_requirement": c["approved_requirement"],
                "evaluation_state": "MEASURED_CONFIGURABLE_THRESHOLD",
                "requires_calibration": True,
                "calibration_status": c.get("calibration_status"),
                "meets_criterion": meets,
                "score_pct": round(sub_score * 100.0, 1),
                "observed_value": round(med_htilt, 1),
                "metric_unit": "° tilt",
                "confidence_score": round(head_conf, 3),
                "feedback_type": fb_type,
                "feedback_comment": fb,
                "suggested_next_action": action,
            })

    # Require at least 2 reliably evaluated criteria to award stars; otherwise mark UNCERTAIN with zero penalty
    if len(scored_items) < 2:
        return {
            "valid": True,
            "assessment_status": "UNCERTAIN",
            "confidence_status": "UNCERTAIN",
            "detection_confidence": round(overall_conf, 3),
            "stars_awarded": None,
            "overall_score": None,
            "step_passed": False,
            "next_step_unlocked": False,
            "retry_required": True,
            "overall_feedback": "Too few measurable criteria could be verified reliably, so no stars were penalized.",
            "encouraging_summary": "Ensure full head-to-foot visibility in steady lighting and retry.",
            "strengths": [],
            "corrections": [],
            "next_actions": ["Step back so head, spine, hips, and feet are clearly visible."],
            "criteria_results": criteria_results,
            "timing_requirements": timing_reqs,
            "fastdtw_summary": fastdtw_summary,
            "aligned_keyframes": aligned_keyframes,
            "metrics": {
                "detected_frames": len(s_feats),
                "overall_confidence": round(overall_conf, 3),
                "scored_criteria_count": len(scored_items),
                "araimandi_validation": araimandi_meta,
            },
        }

    total_w = sum(w for _, w in scored_items)
    overall_score = round((sum(s * w for s, w in scored_items) / max(1e-6, total_w)) * 100.0, 1)
    stars = _score_to_stars(overall_score, star_thresholds)
    step_passed = stars >= min_stars_to_unlock
    confidence_status = "HIGH" if overall_conf >= 0.75 else ("MEDIUM" if overall_conf >= 0.55 else "LOW")

    if step_passed:
        encouraging = f"Well done! You earned {stars}/5 stars ({overall_score}% across reliably measured criteria)."
        overall_fb = "Lesson 1 passed (4–5 stars)! Steps 2–5 remain locked until their full teacher-approved criteria are supplied."
    else:
        encouraging = f"Good effort—you earned {stars}/5 stars ({overall_score}%). Reach 4–5 stars to unlock the next step."
        overall_fb = f"Please retry Lesson 1 with the targeted corrections below to reach {min_stars_to_unlock}+ stars."

    return {
        "valid": True,
        "assessment_status": "EVALUATED",
        "confidence_status": confidence_status,
        "detection_confidence": round(overall_conf, 3),
        "stars_awarded": stars,
        "overall_score": overall_score,
        "step_passed": step_passed,
        "next_step_unlocked": step_passed,
        "retry_required": not step_passed,
        "overall_feedback": overall_fb,
        "encouraging_summary": encouraging,
        "strengths": strengths,
        "corrections": corrections,
        "next_actions": next_actions if next_actions else ["Great posture and transition consistency—keep practicing!"],
        "criteria_results": criteria_results,
        "timing_requirements": timing_reqs,
        "fastdtw_summary": fastdtw_summary,
        "aligned_keyframes": aligned_keyframes,
        "metrics": {
            "detected_frames": len(s_feats),
            "overall_confidence": round(overall_conf, 3),
            "scored_criteria_count": len(scored_items),
            "araimandi_validation": araimandi_meta,
            "median_spine_tilt_deg": round(float(np.median(spine_vals)), 1) if spine_vals else None,
            "median_head_tilt_deg": round(float(np.median(head_tilt_vals)), 1) if head_tilt_vals else None,
        },
    }
