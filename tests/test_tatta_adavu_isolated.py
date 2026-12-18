"""Independent test suite for the 7 teacher-approved Tatta Adavu 1 criteria inside AI_Updated."""

import json
import math
import os
import socket
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import cv2
import numpy as np

ROOT_DIR = Path(__file__).resolve().parents[2]
if str(ROOT_DIR) not in sys.path:
    sys.path.insert(0, str(ROOT_DIR))

from AI_Updated.backend import config  # noqa: E402
from AI_Updated.backend.criteria_loader import get_lesson, get_lesson_summary_list, load_curriculum  # noqa: E402
from AI_Updated.backend.evaluator import evaluate_lesson1_attempt  # noqa: E402
from AI_Updated.backend.pose_extractor import (  # noqa: E402
    MediaPipePoseExtractor,
    get_or_build_lesson1_reference_features,
)
from AI_Updated.backend.storage import IsolatedPracticeStorage  # noqa: E402


def _make_synthetic_features(
    n_frames: int = 24,
    baseline_standing_frames: int = 6,
    overall_conf: float = 0.92,
    head_conf: float = 0.95,
    torso_conf: float = 0.95,
    lower_conf: float = 0.92,
    foot_conf: float = 0.88,
    head_to_hip_v: float = 0.30,
    hip_lowering_ratio: float = 0.15,
    spine_tilt_deg: float = 2.0,
    head_tilt_deg: float = 1.5,
    head_offset_ratio: float = 0.03,
    foot_amp: float = 0.14,
    h2h_jitter: float = 0.0,
    ankle_shift: float = 0.0,
):
    feats = []
    standing_hip_y = 0.50
    active_hip_y = standing_hip_y + hip_lowering_ratio * head_to_hip_v
    base_ankle_y = 0.85

    for i in range(n_frames):
        is_standing = i < baseline_standing_frames
        hip_y = standing_hip_y if is_standing else active_hip_y
        h2h = head_to_hip_v + (h2h_jitter if i % 2 == 0 else -h2h_jitter)
        ank_y = base_ankle_y + (0.0 if is_standing else ankle_shift)
        knee_ang = 172.0 if is_standing else 142.0
        phase = 0.0 if is_standing else math.sin(i * 1.1) * foot_amp

        feats.append({
            "feat_idx": i,
            "frame_idx": i * 4,
            "time_sec": round(i * 0.15, 3),
            "head_conf": head_conf,
            "torso_conf": torso_conf,
            "lower_conf": lower_conf,
            "foot_conf": foot_conf,
            "overall_conf": overall_conf,
            "head_y": round(hip_y - h2h, 5),
            "mid_hip_y": round(hip_y, 5),
            "mid_ankle_y": round(ank_y, 5),
            "head_to_hip_v": round(h2h, 5),
            "hip_to_ankle_v": round(ank_y - hip_y, 5),
            "spine_tilt_deg": spine_tilt_deg,
            "head_tilt_deg": head_tilt_deg,
            "head_offset_ratio": head_offset_ratio,
            "avg_knee_angle": knee_ang,
            "world_knee_angle": knee_ang,
            "left_heel_y": round(1.25 + phase, 4),
            "right_heel_y": round(1.25 - phase, 4),
            "norm_pose": {
                "lk": [-0.30, 0.70], "rk": [0.30, 0.70],
                "la": [-0.25, 1.35], "ra": [0.25, 1.35],
                "lhe": [-0.25, round(1.35 + phase, 4)],
                "rhe": [0.25, round(1.35 - phase, 4)],
            },
        })
    return {"features": feats}


class TestApprovedTattaAdavu1(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.curriculum = load_curriculum()
        cls.lesson1 = get_lesson(1)
        cls.extractor = MediaPipePoseExtractor()
        cls.ref_features = get_or_build_lesson1_reference_features(cls.extractor, force_rebuild=True)

    def test_01_only_seven_approved_criteria_and_lessons_2_to_5_locked(self):
        keys = [c["criterion_key"] for c in self.lesson1["approved_criteria"]]
        self.assertEqual(
            keys,
            [
                "leg_turnout",
                "araimandi_depth",
                "leg_spacing",
                "facial_expression",
                "speed_transitions",
                "spine",
                "head_position",
            ],
        )
        # Ensure unapproved homework/extra criteria are absent
        for forbidden in ("arm_waist_posture", "core_stability", "alternating_foot_steps", "mudras_clarity"):
            self.assertNotIn(forbidden, keys)

        for num in (2, 3, 4, 5):
            lesson = get_lesson(num)
            self.assertEqual(lesson["status"], "LOCKED_AWAITING_CRITERIA")
            self.assertEqual(lesson["approved_criteria"], [])

    def test_02_validated_15pct_araimandi_plus_fastdtw_spine_head_earns_4_to_5_stars(self):
        # Simulate student starting upright then lowering hip by 15% of head-to-hip, straight spine & head, active motion
        good = _make_synthetic_features(
            n_frames=28,
            baseline_standing_frames=6,
            head_to_hip_v=0.30,
            hip_lowering_ratio=0.15,
            spine_tilt_deg=1.8,
            head_tilt_deg=1.5,
            foot_amp=0.18,
        )
        res = evaluate_lesson1_attempt(good, self.ref_features, self.lesson1, self.curriculum["unlock_rule"])
        self.assertEqual(res["assessment_status"], "EVALUATED")
        by_key = {c["criterion_key"]: c for c in res["criteria_results"]}

        # Araimandi validated & passed at 15%
        self.assertEqual(by_key["araimandi_depth"]["evaluation_state"], "VALIDATED_MEASURED")
        self.assertTrue(by_key["araimandi_depth"]["meets_criterion"])
        self.assertAlmostEqual(by_key["araimandi_depth"]["observed_value"], 15.0, delta=0.5)

        # Unmeasured / calibration-required items are never penalized or auto-awarded full marks
        self.assertEqual(by_key["leg_turnout"]["feedback_type"], "UNMEASURED")
        self.assertIsNone(by_key["leg_turnout"]["score_pct"])
        self.assertEqual(by_key["leg_spacing"]["feedback_type"], "UNMEASURED")
        self.assertEqual(by_key["facial_expression"]["feedback_type"], "UNMEASURED")

        # FastDTW timing disclaimer is explicitly preserved
        self.assertIsNotNone(res["fastdtw_summary"])
        self.assertIn("not technical posture correctness", res["fastdtw_summary"]["disclaimer"].lower())

        self.assertGreaterEqual(res["stars_awarded"], 4)
        self.assertTrue(res["step_passed"])
        self.assertTrue(res["next_step_unlocked"])

    def test_03_araimandi_validation_rejects_missing_baseline_or_camera_shift_without_penalty(self):
        # 1. Real Tatta_Adavu_1.mp4 starts already in stance (no 4-frame standing baseline <164 deg check) -> UNVALIDATED
        ref_eval = evaluate_lesson1_attempt(self.ref_features, self.ref_features, self.lesson1, self.curriculum["unlock_rule"])
        by_key_ref = {c["criterion_key"]: c for c in ref_eval["criteria_results"]}
        self.assertEqual(by_key_ref["araimandi_depth"]["feedback_type"], "UNVALIDATED")
        self.assertIsNone(by_key_ref["araimandi_depth"]["score_pct"])
        # Spine, head, and FastDTW speed transitions still evaluate cleanly without penalizing unvalidated Araimandi
        self.assertEqual(ref_eval["assessment_status"], "EVALUATED")
        self.assertGreaterEqual(ref_eval["stars_awarded"], 4)

        # 2. Unstable camera zoom/scale (head-to-hip CV > 0.08) -> UNVALIDATED, not scored
        unstable = _make_synthetic_features(h2h_jitter=0.06)
        res_unstable = evaluate_lesson1_attempt(unstable, self.ref_features, self.lesson1, self.curriculum["unlock_rule"])
        by_key_u = {c["criterion_key"]: c for c in res_unstable["criteria_results"]}
        self.assertEqual(by_key_u["araimandi_depth"]["feedback_type"], "UNVALIDATED")
        self.assertIsNone(by_key_u["araimandi_depth"]["score_pct"])

    def test_04_poor_posture_and_no_motion_awards_0_to_3_stars_and_retries(self):
        # Even if timing/spine/head fail, student gets 0-3 stars and must retry Step 1
        poor = _make_synthetic_features(
            baseline_standing_frames=6,
            hip_lowering_ratio=0.01,  # barely bent (1% vs 15%)
            spine_tilt_deg=22.0,
            head_tilt_deg=20.0,
            head_offset_ratio=0.35,
            foot_amp=0.0,
        )
        res = evaluate_lesson1_attempt(poor, self.ref_features, self.lesson1, self.curriculum["unlock_rule"])
        self.assertEqual(res["assessment_status"], "EVALUATED")
        self.assertLessEqual(res["stars_awarded"], 3)
        self.assertFalse(res["step_passed"])
        self.assertFalse(res["next_step_unlocked"])
        self.assertTrue(res["retry_required"])
        self.assertGreaterEqual(len(res["corrections"]), 3)

    def test_05_uncertain_visibility_never_penalizes_prior_stars(self):
        low_conf = _make_synthetic_features(overall_conf=0.30, head_conf=0.20, torso_conf=0.30, lower_conf=0.20)
        res_unc = evaluate_lesson1_attempt(low_conf, self.ref_features, self.lesson1, self.curriculum["unlock_rule"])
        self.assertEqual(res_unc["assessment_status"], "UNCERTAIN")
        self.assertIsNone(res_unc["stars_awarded"])
        self.assertFalse(res_unc["next_step_unlocked"])

        with tempfile.TemporaryDirectory() as tmp:
            storage = IsolatedPracticeStorage(db_path=Path(tmp) / "test.db")
            good = _make_synthetic_features(foot_amp=0.18)
            good_res = evaluate_lesson1_attempt(good, self.ref_features, self.lesson1, self.curriculum["unlock_rule"])
            storage.record_attempt(1, "good.webm", good_res, None)
            before = storage.get_lesson_progress(1)
            self.assertGreaterEqual(before["best_stars"], 4)

            storage.record_attempt(1, "uncertain.webm", res_unc, None)
            after = storage.get_lesson_progress(1)
            self.assertEqual(after["best_stars"], before["best_stars"])
            self.assertTrue(after["unlocked_next_step"])

    def test_06_lessons_2_to_5_remain_locked_after_lesson_1_unlock(self):
        # 5 stars on Lesson 1 satisfies ONLY Lesson 2 prerequisite; Lessons 3-5 stay strictly locked
        summaries_5 = get_lesson_summary_list({1: 5})
        self.assertTrue(summaries_5[0]["is_unlocked"])
        self.assertEqual(summaries_5[0]["unlock_state"], "ACTIVE")

        self.assertFalse(summaries_5[1]["is_unlocked"])
        self.assertTrue(summaries_5[1]["lesson1_prerequisite_met"])
        self.assertEqual(summaries_5[1]["unlock_state"], "PREREQUISITE_MET_AWAITING_CRITERIA")

        for item in summaries_5[2:]:
            self.assertFalse(item["is_unlocked"])
            self.assertFalse(item["lesson1_prerequisite_met"])
            self.assertEqual(item["unlock_state"], "LOCKED")

        # 4 stars also meets Lesson 2 prerequisite sequentially
        summaries_4 = get_lesson_summary_list({1: 4})
        self.assertTrue(summaries_4[1]["lesson1_prerequisite_met"])
        self.assertEqual(summaries_4[1]["unlock_state"], "PREREQUISITE_MET_AWAITING_CRITERIA")
        self.assertFalse(summaries_4[2]["lesson1_prerequisite_met"])

        # 3 stars keeps Lesson 2 locked (prerequisite NOT met)
        summaries_3 = get_lesson_summary_list({1: 3})
        for item in summaries_3[1:]:
            self.assertFalse(item["is_unlocked"])
            self.assertFalse(item["lesson1_prerequisite_met"])
            self.assertEqual(item["unlock_state"], "LOCKED")

    def test_08_unlock_and_stars_persist_across_storage_restart(self):
        with tempfile.TemporaryDirectory() as tmp:
            db_file = Path(tmp) / "persist.db"
            storage1 = IsolatedPracticeStorage(db_path=db_file)
            # 3-star attempt keeps unlock False
            storage1.record_attempt(
                1,
                "three_star.mp4",
                {"assessment_status": "EVALUATED", "confidence_status": "HIGH", "stars_awarded": 3, "overall_score": 60.0, "step_passed": False},
                None,
            )
            p1 = storage1.get_lesson_progress(1)
            self.assertEqual(p1["best_stars"], 3)
            self.assertFalse(p1["unlocked_next_step"])

            # 4-star attempt unlocks next step
            storage1.record_attempt(
                1,
                "four_star.mp4",
                {"assessment_status": "EVALUATED", "confidence_status": "HIGH", "stars_awarded": 4, "overall_score": 78.0, "step_passed": True},
                None,
            )
            # Uncertain attempt must NOT deduct stars or reset unlock
            storage1.record_attempt(
                1,
                "uncertain.mp4",
                {"assessment_status": "UNCERTAIN", "confidence_status": "UNCERTAIN", "stars_awarded": None, "overall_score": None, "step_passed": False},
                None,
            )

            # Re-instantiate storage (simulates backend/app restart)
            storage2 = IsolatedPracticeStorage(db_path=db_file)
            p2 = storage2.get_lesson_progress(1)
            self.assertEqual(p2["best_stars"], 4)
            self.assertTrue(p2["unlocked_next_step"])
            summaries = get_lesson_summary_list(storage2.get_best_stars_map())
            self.assertTrue(summaries[1]["lesson1_prerequisite_met"])
            self.assertFalse(summaries[2]["lesson1_prerequisite_met"])

    def test_07_live_http_api_pipeline(self):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]

        srv_tmp = tempfile.TemporaryDirectory()
        srv_env = os.environ.copy()
        srv_env["AI_UPDATED_RUNTIME_DIR"] = srv_tmp.name
        srv_env["AI_UPDATED_DATA_DIR"] = str(Path(srv_tmp.name) / "data")
        srv_env["AI_UPDATED_UPLOADS_DIR"] = str(Path(srv_tmp.name) / "uploads")
        srv_env["AI_UPDATED_SNAPSHOTS_DIR"] = str(Path(srv_tmp.name) / "snapshots")
        srv_env["AI_UPDATED_DELETE_UPLOAD_AFTER_EVAL"] = "true"

        proc = subprocess.Popen(
            [
                sys.executable, "-m", "uvicorn", "AI_Updated.backend.app:app",
                "--host", "127.0.0.1", "--port", str(port),
            ],
            cwd=str(ROOT_DIR),
            env=srv_env,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        base_url = f"http://127.0.0.1:{port}"
        try:
            healthy = False
            for _ in range(40):
                try:
                    with urllib.request.urlopen(f"{base_url}/api/health", timeout=2) as resp:
                        if resp.status == 200:
                            healthy = True
                            break
                except Exception:
                    time.sleep(0.4)
            self.assertTrue(healthy)

            with urllib.request.urlopen(f"{base_url}/api/curriculum", timeout=5) as resp:
                curr = json.loads(resp.read().decode("utf-8"))
                self.assertEqual(len(curr["active_lesson"]["approved_criteria"]), 7)

            # Lesson 2 must return 403
            req_l2 = urllib.request.Request(
                f"{base_url}/api/evaluate?lesson_number=2",
                data=b"0" * 2048,
                headers={"Content-Type": "video/mp4"},
                method="POST",
            )
            with self.assertRaises(urllib.error.HTTPError) as ctx:
                urllib.request.urlopen(req_l2, timeout=5)
            self.assertEqual(ctx.exception.code, 403)

            # Real clip from Tatta_Adavu_1.mp4 -> evaluates via MediaPipe + FastDTW and generates snapshot
            with tempfile.TemporaryDirectory() as tmp:
                clip_path = Path(tmp) / "clip_l1.mp4"
                cap = cv2.VideoCapture(str(config.REFERENCE_VIDEOS_DIR / "Tatta_Adavu_1.mp4"))
                w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
                h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
                writer = cv2.VideoWriter(str(clip_path), cv2.VideoWriter_fourcc(*"mp4v"), 15.0, (w, h))
                idx = 0
                written = 0
                while cap.isOpened() and written < 60:
                    ret, frm = cap.read()
                    if not ret:
                        break
                    if idx >= 180 and idx % 4 == 0:
                        writer.write(frm)
                        written += 1
                    idx += 1
                cap.release()
                writer.release()

                req_clip = urllib.request.Request(
                    f"{base_url}/api/evaluate?lesson_number=1",
                    data=clip_path.read_bytes(),
                    headers={
                        "Content-Type": "video/mp4",
                        "X-Filename": "clip_l1.mp4",
                        "X-Student-Id": "student_cloud_a",
                    },
                    method="POST",
                )
                with urllib.request.urlopen(req_clip, timeout=30) as resp:
                    self.assertEqual(resp.status, 200)
                    payload = json.loads(resp.read().decode("utf-8"))
                    self.assertEqual(payload["evaluation"]["assessment_status"], "EVALUATED")
                    self.assertEqual(len(payload["evaluation"]["criteria_results"]), 7)
                    self.assertIsNone(payload["snapshot_url"])

                # Uploaded temporary student video must be deleted after evaluation
                remaining_uploads = list((Path(srv_tmp.name) / "uploads").glob("*"))
                self.assertEqual(remaining_uploads, [])

                # Student progress isolation: student B has 0 stars while student A keeps recorded stars
                req_b = urllib.request.Request(
                    f"{base_url}/api/curriculum",
                    headers={"X-Student-Id": "student_cloud_b"},
                )
                with urllib.request.urlopen(req_b, timeout=5) as resp_b:
                    curr_b = json.loads(resp_b.read().decode("utf-8"))
                    self.assertEqual(curr_b["lesson_1_progress"]["best_stars"], 0)
                    self.assertEqual(curr_b["recent_attempts"], [])

                # Invalid non-video payload must be rejected cleanly with HTTP 415
                req_invalid = urllib.request.Request(
                    f"{base_url}/api/evaluate?lesson_number=1",
                    data=b"not-a-valid-mp4-video-payload" * 100,
                    headers={"Content-Type": "video/mp4", "X-Filename": "bad.mp4"},
                    method="POST",
                )
                with self.assertRaises(urllib.error.HTTPError) as ctx_bad:
                    urllib.request.urlopen(req_invalid, timeout=5)
                self.assertEqual(ctx_bad.exception.code, 415)

                # /snapshots endpoint must NOT expose student imagery publicly
                with self.assertRaises(urllib.error.HTTPError) as ctx_snap:
                    urllib.request.urlopen(f"{base_url}/snapshots/anything.jpg", timeout=5)
                self.assertEqual(ctx_snap.exception.code, 404)
        finally:
            proc.terminate()
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=5)
            srv_tmp.cleanup()

    def test_09_cloud_token_auth_and_deployment_assets(self):
        # All 5 reference videos, MediaPipe model, prebuilt cache, and Render assets must exist
        for idx in range(1, 6):
            self.assertTrue((config.REFERENCE_VIDEOS_DIR / f"Tatta_Adavu_{idx}.mp4").is_file())
        self.assertTrue(config.POSE_MODEL_PATH.is_file())
        self.assertTrue(config.PREBUILT_REF_1_CACHE_PATH.is_file())
        dockerfile_path = config.AI_UPDATED_DIR / "Dockerfile"
        render_yaml_path = config.AI_UPDATED_DIR / "render.yaml"
        self.assertTrue(dockerfile_path.is_file())
        self.assertTrue(render_yaml_path.is_file())
        self.assertTrue((config.AI_UPDATED_DIR / ".dockerignore").is_file())
        self.assertIn("rootDir: .", render_yaml_path.read_text(encoding="utf-8"))
        for line in dockerfile_path.read_text(encoding="utf-8").splitlines():
            if line.strip().startswith("COPY "):
                src_rel = line.strip().split()[1]
                self.assertTrue((config.AI_UPDATED_DIR / src_rel).exists(), f"Missing Dockerfile COPY source: {src_rel}")

        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]

        srv_tmp = tempfile.TemporaryDirectory()
        srv_env = os.environ.copy()
        srv_env["AI_UPDATED_RUNTIME_DIR"] = srv_tmp.name
        srv_env["AI_UPDATED_APP_TOKEN"] = "cloud-secret-token-42"

        proc = subprocess.Popen(
            [
                sys.executable, "-m", "uvicorn", "AI_Updated.backend.app:app",
                "--host", "127.0.0.1", "--port", str(port),
            ],
            cwd=str(ROOT_DIR),
            env=srv_env,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        base_url = f"http://127.0.0.1:{port}"
        try:
            healthy = False
            for _ in range(40):
                try:
                    with urllib.request.urlopen(f"{base_url}/api/health", timeout=2) as resp:
                        if resp.status == 200:
                            health_json = json.loads(resp.read().decode("utf-8"))
                            self.assertTrue(health_json["reference_videos_ready"])
                            self.assertNotIn("isolated_root", health_json)
                            healthy = True
                            break
                except Exception:
                    time.sleep(0.4)
            self.assertTrue(healthy)

            # Unauthenticated curriculum request must return 401 when APP_TOKEN is configured
            with self.assertRaises(urllib.error.HTTPError) as ctx_unauth:
                urllib.request.urlopen(f"{base_url}/api/curriculum", timeout=5)
            self.assertEqual(ctx_unauth.exception.code, 401)

            # Authenticated request succeeds
            req_auth = urllib.request.Request(
                f"{base_url}/api/curriculum",
                headers={"X-App-Token": "cloud-secret-token-42", "X-Student-Id": "s1"},
            )
            with urllib.request.urlopen(req_auth, timeout=5) as resp_ok:
                self.assertEqual(resp_ok.status, 200)

            # Oversized upload rejected with 413
            req_huge = urllib.request.Request(
                f"{base_url}/api/evaluate?lesson_number=1",
                data=b"small",
                headers={
                    "X-App-Token": "cloud-secret-token-42",
                    "Content-Length": str((config.MAX_UPLOAD_BYTES or 50 * 1024 * 1024) + 1024),
                },
                method="POST",
            )
            with self.assertRaises(urllib.error.HTTPError) as ctx_413:
                urllib.request.urlopen(req_huge, timeout=5)
            self.assertEqual(ctx_413.exception.code, 413)
        finally:
            proc.terminate()
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=5)
            srv_tmp.cleanup()


if __name__ == "__main__":
    unittest.main(verbosity=2)
