# AI_Updated — Isolated Tatta Adavu Practice (MediaPipe + FastDTW)

This directory contains an isolated student-facing Tatta Adavu Lesson 1 evaluation app built strictly around the seven teacher-approved criteria, using **MediaPipe** for pose landmark detection and **FastDTW** for temporal alignment. It never modifies or calls the existing NrityaHub codebase or MySQL database.

## Lesson 1 Approved Criteria Coverage
1. **Leg turnout (180°)**: Marked `UNRELIABLE_NEEDS_CALIBRATION` (single 2D camera cannot reliably verify 180° external turnout; never auto-awards full marks or penalizes).
2. **Araimandi depth (15% of vertical head-to-hip)**: Detects head and hip landmarks via MediaPipe, computes head-to-hip reference and hip vertical lowering, and **validates** camera/standing baseline stability before using in star scoring.
3. **Leg spacing (three-finger gap)**: Marked `UNMEASURED_NEEDS_CALIBRATION` until physical camera calibration is provided.
4. **Facial expression (smile & pleasant face)**: Marked `UNMEASURED_NO_FACE_MODEL` in Pose-only mode unless a reliable FaceLandmarker model is configured.
5. **Speed transitions**: Measured via MediaPipe movement landmarks + **FastDTW** temporal alignment against `Tatta_Adavu_1.mp4` (explicitly separated from technical posture correctness).
6. **Spine straightness**: Measured via MediaPipe torso verticality (configurable threshold pending validation).
7. **Head position straightness**: Measured via MediaPipe eye-line tilt and head-to-shoulder centering (configurable threshold pending validation).

Lessons **2–5** (`Tatta_Adavu_2.mp4`–`Tatta_Adavu_5.mp4`) remain locked until their full teacher-approved criteria are supplied.

## Run Locally
```powershell
c:\xampp\htdocs\nrityahub_backend\ai_service\.venv\Scripts\python.exe -m uvicorn AI_Updated.backend.app:app --host 127.0.0.1 --port 8010
```
Open `http://127.0.0.1:8010/`.

## Render Cloud Deployment (`https://github.com/Sanjanavajjiravel29/Nrtyahub_updatedai`)
Because `AI_Updated/` is the root of the `Nrtyahub_updatedai` Git repository:
- **Runtime**: Docker (`Dockerfile`)
- **Root Directory**: `.`
- **Dockerfile Path**: `./Dockerfile`
- **Persistent Disk Mount Path**: `/var/data` (1 GB minimum)
- **Health Check Path**: `/api/health`
- **Required Environment Variables**:
  - `AI_UPDATED_RUNTIME_DIR=/var/data`
  - `AI_UPDATED_DELETE_UPLOAD_AFTER_EVAL=true`
  - `AI_UPDATED_MAX_UPLOAD_MB=100`
  - `AI_UPDATED_APP_TOKEN=<generate a strong random secret>` (optional; when set, Android must pass `-PappApiToken=<same token>` at build time)

All 5 reference videos (`reference_videos/Tatta_Adavu_1.mp4`–`5.mp4`), the approved criteria (`criteria/tatta_adavu_curriculum.json`), the MediaPipe pose model (`models/pose_landmarker_full.task`), and the Lesson 1 reference feature cache (`cache/tatta_adavu_1_ref_features.json`) are packaged inside the container image from the repository root. SQLite progress (`data/practice_progress.db`) persists on `/var/data`, isolated per student via `X-Student-Id`.

## Run Independent Backend Tests
```powershell
c:\xampp\htdocs\nrityahub_backend\ai_service\.venv\Scripts\python.exe -m unittest discover -s AI_Updated/tests -v
```

## Native Android App (`AI_Updated/android_app/`)
### Cloud Production / HTTPS Build (once Render URL is known)
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.6.0-bin\42k10rwplmzkhuboz9kdazi7s\gradle-9.6.0\bin\gradle.bat" -p AI_Updated\android_app testDebugUnitTest assembleDebug `
  -PbackendBaseUrl="https://YOUR-ACTUAL-RENDER-SERVICE.onrender.com" `
  -PappApiToken="YOUR_AI_UPDATED_APP_TOKEN" --no-daemon
```
For a signed release APK (`assembleRelease`), release builds enforce `https://` and disallow `127.0.0.1` / `localhost`.

### Local USB Testing (`adb reverse`)
1. Start the isolated FastAPI backend locally on port `8010`.
2. Build & run tests without `-PbackendBaseUrl` (debug defaults to `http://127.0.0.1:8010`):
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.6.0-bin\42k10rwplmzkhuboz9kdazi7s\gradle-9.6.0\bin\gradle.bat" -p AI_Updated\android_app testDebugUnitTest assembleDebug --no-daemon
```
3. Forward port `8010`, install, and launch:
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8010 tcp:8010
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r AI_Updated\android_app\app\build\outputs\apk\debug\app-debug.apk
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell am start -n com.nrityahub.tattaadavu/.MainActivity
```
