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

## Run Independent Backend Tests
```powershell
c:\xampp\htdocs\nrityahub_backend\ai_service\.venv\Scripts\python.exe -m unittest discover -s AI_Updated/tests -v
```

## Native Android App (`AI_Updated/android_app/`)
1. Start the isolated FastAPI backend:
```powershell
c:\xampp\htdocs\nrityahub_backend\ai_service\.venv\Scripts\python.exe -m uvicorn AI_Updated.backend.app:app --host 127.0.0.1 --port 8010
```
2. Build the debug APK & run unit tests:
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Set-Location AI_Updated\android_app
& "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.6.0-bin\42k10rwplmzkhuboz9kdazi7s\gradle-9.6.0\bin\gradle.bat" testDebugUnitTest assembleDebug --no-daemon
```
3. Connect an Android phone with USB debugging enabled, forward port `8010`, install, and launch:
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8010 tcp:8010
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r AI_Updated\android_app\app\build\outputs\apk\debug\app-debug.apk
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell am start -n com.nrityahub.tattaadavu/.MainActivity
```
