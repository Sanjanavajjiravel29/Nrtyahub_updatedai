"""MediaPipe-only PoseLandmarker feature extractor for the 7 teacher-approved criteria."""

import json
import math
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import cv2
import mediapipe as mp
import numpy as np
from mediapipe.tasks import python
from mediapipe.tasks.python import vision

from . import config


class MediaPipePoseExtractor:
    """Extracts MediaPipe PoseLandmarker landmarks needed for Lesson 1 evaluation and FastDTW alignment."""

    def __init__(self, model_path: Optional[Path] = None):
        target_model = Path(model_path) if model_path else config.POSE_MODEL_PATH
        if not target_model.is_file():
            raise FileNotFoundError(f"MediaPipe model not found at {target_model}")

        base_options = python.BaseOptions(model_asset_path=str(target_model))
        options = vision.PoseLandmarkerOptions(
            base_options=base_options,
            running_mode=vision.RunningMode.IMAGE,
            output_segmentation_masks=False,
        )
        self.detector = vision.PoseLandmarker.create_from_options(options)

    @staticmethod
    def _is_blank_or_title_frame(rgb_frame: np.ndarray) -> bool:
        small = cv2.resize(rgb_frame, (64, 36))
        gray = cv2.cvtColor(small, cv2.COLOR_RGB2GRAY)
        mean_lum = float(np.mean(gray))
        std_lum = float(np.std(gray))
        return (mean_lum > 238.0 or mean_lum < 10.0) and std_lum < 12.0

    @staticmethod
    def _resize_preview(rgb_frame: np.ndarray, max_h: int = 480) -> np.ndarray:
        h, w = rgb_frame.shape[:2]
        if h <= max_h:
            return rgb_frame.copy()
        scale = max_h / float(h)
        return cv2.resize(rgb_frame, (max(1, int(round(w * scale))), max_h), interpolation=cv2.INTER_AREA)

    @staticmethod
    def _angle_3d(a: Tuple[float, float, float], b: Tuple[float, float, float], c: Tuple[float, float, float]) -> float:
        ba = np.array([a[0] - b[0], a[1] - b[1], a[2] - b[2]], dtype=np.float64)
        bc = np.array([c[0] - b[0], c[1] - b[1], c[2] - b[2]], dtype=np.float64)
        nba = float(np.linalg.norm(ba))
        nbc = float(np.linalg.norm(bc))
        if nba < 1e-6 or nbc < 1e-6:
            return 180.0
        cos_v = max(-1.0, min(1.0, float(np.dot(ba, bc) / (nba * nbc))))
        return float(np.degrees(np.arccos(cos_v)))

    def extract_video_features(
        self,
        video_path: str,
        target_fps: float = 8.0,
        max_detected_frames: int = 180,
        keep_frame_cache: bool = True,
    ) -> Dict[str, Any]:
        cap = cv2.VideoCapture(str(video_path))
        if not cap.isOpened():
            raise FileNotFoundError(f"Could not open video file: {video_path}")

        source_fps = float(cap.get(cv2.CAP_PROP_FPS) or 30.0)
        if source_fps <= 1.0 or source_fps > 240.0:
            source_fps = 30.0
        total_frames = int(cap.get(cv2.CAP_PROP_FRAME_COUNT) or 0)
        frame_w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH) or 640)
        frame_h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT) or 480)
        aspect = float(frame_w) / max(1.0, float(frame_h))

        if total_frames > 0:
            adaptive_step = int(math.ceil(total_frames / float(max(1, max_detected_frames))))
            fps_step = max(1, int(round(source_fps / max(1.0, target_fps))))
            frame_step = max(fps_step, adaptive_step)
            duration_sec = total_frames / source_fps
        else:
            frame_step = max(1, int(round(source_fps / max(1.0, target_fps))))
            duration_sec = 0.0

        features: List[Dict[str, Any]] = []
        frame_cache: Dict[int, Tuple[int, float, np.ndarray, List[Tuple[float, float, float]]]] = {}
        sampled_attempts = 0
        blank_skipped = 0
        frame_idx = 0
        last_time_sec = 0.0

        while cap.isOpened():
            if len(features) >= max_detected_frames + 20:
                break
            if total_frames > 0 and frame_idx >= total_frames:
                break

            if frame_idx % frame_step != 0:
                if not cap.grab():
                    break
                frame_idx += 1
                continue

            ret, frame = cap.read()
            if not ret or frame is None:
                break

            sampled_attempts += 1
            pos_msec = float(cap.get(cv2.CAP_PROP_POS_MSEC) or 0.0)
            time_sec = (pos_msec / 1000.0) if pos_msec > 0.0 else (frame_idx / source_fps)
            last_time_sec = max(last_time_sec, time_sec)

            rgb_frame = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            if self._is_blank_or_title_frame(rgb_frame):
                blank_skipped += 1
                frame_idx += 1
                continue

            mp_image = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb_frame)
            result = self.detector.detect(mp_image)

            if result.pose_landmarks and len(result.pose_landmarks) > 0:
                lm = result.pose_landmarks[0]

                def pt(idx: int) -> Tuple[float, float]:
                    return (float(lm[idx].x) * aspect, float(lm[idx].y))

                def vis(idx: int) -> float:
                    v = getattr(lm[idx], "visibility", None)
                    return float(v) if v is not None else 1.0

                head_conf = min(vis(0), vis(2), vis(5))
                torso_conf = min(vis(11), vis(12), vis(23), vis(24))
                lower_conf = min(vis(23), vis(24), vis(25), vis(26), vis(27), vis(28))
                foot_conf = min(vis(27), vis(28), vis(29), vis(30))
                overall_conf = float(np.mean([vis(i) for i in (0, 2, 5, 11, 12, 23, 24, 25, 26, 27, 28)]))

                if torso_conf < 0.35:
                    frame_idx += 1
                    continue

                nose = pt(0)
                l_eye, r_eye = pt(2), pt(5)
                ls, rs = pt(11), pt(12)
                lh, rh = pt(23), pt(24)
                lk, rk = pt(25), pt(26)
                la, ra = pt(27), pt(28)
                lhe, rhe = pt(29), pt(30)

                mid_shoulder = ((ls[0] + rs[0]) * 0.5, (ls[1] + rs[1]) * 0.5)
                mid_hip = ((lh[0] + rh[0]) * 0.5, (lh[1] + rh[1]) * 0.5)
                mid_ankle = ((la[0] + ra[0]) * 0.5, (la[1] + ra[1]) * 0.5)

                torso_len = max(0.04, math.hypot(mid_shoulder[0] - mid_hip[0], mid_shoulder[1] - mid_hip[1]))

                # Head & Hip vertical landmarks for Araimandi depth (Criterion 2)
                head_y = float(lm[0].y)
                mid_hip_y = float(mid_hip[1])
                mid_ankle_y = float(mid_ankle[1])
                head_to_hip_v = round(mid_hip_y - head_y, 5)
                hip_to_ankle_v = round(mid_ankle_y - mid_hip_y, 5)

                # Spine verticality (Criterion 6)
                dx_sp = mid_shoulder[0] - mid_hip[0]
                dy_sp = mid_hip[1] - mid_shoulder[1]
                spine_tilt_deg = round(abs(math.degrees(math.atan2(dx_sp, max(1e-4, dy_sp)))), 2)

                # Head position straightness (Criterion 7): eye-line roll tilt & horizontal offset from shoulder center
                head_tilt_deg: Optional[float] = None
                head_offset_ratio: Optional[float] = None
                if head_conf >= config.MIN_JOINT_VISIBILITY:
                    eye_dx = abs(r_eye[0] - l_eye[0])
                    eye_dy = r_eye[1] - l_eye[1]
                    head_tilt_deg = round(abs(math.degrees(math.atan2(eye_dy, max(1e-4, eye_dx)))), 2)
                    head_offset_ratio = round(abs(nose[0] - mid_shoulder[0]) / torso_len, 3)

                # Normalized movement coordinates for FastDTW speed-transition alignment (Criterion 5)
                scale = max(0.08, torso_len)

                def norm_pt(p: Tuple[float, float]) -> Tuple[float, float]:
                    return (
                        round((p[0] - mid_hip[0]) / scale, 4),
                        round((p[1] - mid_hip[1]) / scale, 4),
                    )

                l_knee_ang = self._angle_3d((lh[0], lh[1], 0.0), (lk[0], lk[1], 0.0), (la[0], la[1], 0.0)) if lower_conf >= config.MIN_JOINT_VISIBILITY else None
                r_knee_ang = self._angle_3d((rh[0], rh[1], 0.0), (rk[0], rk[1], 0.0), (ra[0], ra[1], 0.0)) if lower_conf >= config.MIN_JOINT_VISIBILITY else None
                avg_knee_ang = round((l_knee_ang + r_knee_ang) * 0.5, 2) if (l_knee_ang and r_knee_ang) else None

                world_knee_ang: Optional[float] = None
                if lower_conf >= config.MIN_JOINT_VISIBILITY and result.pose_world_landmarks and len(result.pose_world_landmarks) > 0:
                    wlm = result.pose_world_landmarks[0]

                    def wpt(idx: int) -> Tuple[float, float, float]:
                        return (float(wlm[idx].x), float(wlm[idx].y), float(wlm[idx].z))

                    wl_k = self._angle_3d(wpt(23), wpt(25), wpt(27))
                    wr_k = self._angle_3d(wpt(24), wpt(26), wpt(28))
                    world_knee_ang = round((wl_k + wr_k) * 0.5, 2)

                feat_idx = len(features)
                raw_lm = [
                    (round(float(p.x), 4), round(float(p.y), 4), round(float(getattr(p, "visibility", 1.0) or 1.0), 3))
                    for p in lm
                ]

                features.append({
                    "feat_idx": feat_idx,
                    "frame_idx": frame_idx,
                    "time_sec": round(time_sec, 3),
                    "head_conf": round(head_conf, 3),
                    "torso_conf": round(torso_conf, 3),
                    "lower_conf": round(lower_conf, 3),
                    "foot_conf": round(foot_conf, 3),
                    "overall_conf": round(overall_conf, 3),
                    "head_y": round(head_y, 5),
                    "mid_hip_y": round(mid_hip_y, 5),
                    "mid_ankle_y": round(mid_ankle_y, 5),
                    "head_to_hip_v": head_to_hip_v,
                    "hip_to_ankle_v": hip_to_ankle_v,
                    "spine_tilt_deg": spine_tilt_deg,
                    "head_tilt_deg": head_tilt_deg,
                    "head_offset_ratio": head_offset_ratio,
                    "avg_knee_angle": avg_knee_ang,
                    "world_knee_angle": world_knee_ang,
                    "left_heel_y": round((lhe[1] - mid_hip[1]) / scale, 4) if foot_conf >= 0.35 else None,
                    "right_heel_y": round((rhe[1] - mid_hip[1]) / scale, 4) if foot_conf >= 0.35 else None,
                    "norm_pose": {
                        "lk": norm_pt(lk),
                        "rk": norm_pt(rk),
                        "la": norm_pt(la),
                        "ra": norm_pt(ra),
                        "lhe": norm_pt(lhe),
                        "rhe": norm_pt(rhe),
                    },
                    "landmarks": raw_lm,
                })

                if keep_frame_cache:
                    frame_cache[feat_idx] = (frame_idx, time_sec, self._resize_preview(rgb_frame), raw_lm)

            frame_idx += 1

        cap.release()

        return {
            "video_path": str(video_path),
            "width": frame_w,
            "height": frame_h,
            "source_fps": round(source_fps, 2),
            "duration_sec": round(duration_sec if duration_sec > 0.0 else last_time_sec, 2),
            "sampled_attempts": sampled_attempts,
            "blank_frames_skipped": blank_skipped,
            "sampled_frames_count": len(features),
            "features": features,
            "frame_cache": frame_cache,
        }


def get_or_build_lesson1_reference_features(
    extractor: Optional[MediaPipePoseExtractor] = None,
    force_rebuild: bool = False,
) -> Dict[str, Any]:
    """Loads cached Lesson 1 reference features (preserving prebuilt image cache) or extracts from Tatta_Adavu_1.mp4."""
    cache_path = config.REF_1_CACHE_PATH
    prebuilt_path = config.PREBUILT_REF_1_CACHE_PATH
    ref_video = config.REFERENCE_VIDEOS_DIR / "Tatta_Adavu_1.mp4"

    if not force_rebuild:
        for candidate in (cache_path, prebuilt_path):
            if candidate.is_file():
                with open(candidate, "r", encoding="utf-8") as fh:
                    cached = json.load(fh)
                feats = cached.get("features", [])
                if feats and "head_to_hip_v" in feats[0] and "world_knee_angle" in feats[0]:
                    if candidate != cache_path:
                        cache_path.parent.mkdir(parents=True, exist_ok=True)
                        with open(cache_path, "w", encoding="utf-8") as out_fh:
                            json.dump(cached, out_fh)
                    return cached

    if not ref_video.is_file():
        raise FileNotFoundError(f"Lesson 1 reference video missing: {ref_video}")

    ext = extractor or MediaPipePoseExtractor()
    data = ext.extract_video_features(str(ref_video), target_fps=6.0, max_detected_frames=200, keep_frame_cache=False)
    serializable = {k: v for k, v in data.items() if k != "frame_cache"}
    with open(cache_path, "w", encoding="utf-8") as fh:
        json.dump(serializable, fh)
    return serializable
