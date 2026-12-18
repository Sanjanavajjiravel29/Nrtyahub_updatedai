const state = {
  curriculum: null,
  stream: null,
  facingMode: "user",
  mediaRecorder: null,
  recordedChunks: [],
  recordedBlob: null,
  recordedUrl: null,
  timerInterval: null,
  recSeconds: 0,
};

const qs = (id) => document.getElementById(id);

function getStudentHeaders() {
  let studentId = localStorage.getItem("nrityahub_student_id");
  if (!studentId) {
    studentId = (window.crypto && typeof window.crypto.randomUUID === "function")
      ? window.crypto.randomUUID()
      : `web_${Date.now()}_${Math.random().toString(16).slice(2, 10)}`;
    localStorage.setItem("nrityahub_student_id", studentId);
  }
  return { "X-Student-Id": studentId };
}

function showView(viewId) {
  ["viewHome", "viewLesson", "viewCamera", "viewLoading", "viewResult"].forEach((id) => {
    qs(id).classList.toggle("active", id === viewId);
  });
}

function renderStars(stars) {
  if (stars === null || stars === undefined) return "☆☆☆☆☆";
  const n = Math.max(0, Math.min(5, Number(stars)));
  return "★".repeat(n) + "☆".repeat(5 - n);
}

function applySavedTheme() {
  const saved = localStorage.getItem("nrityahub_theme");
  const prefersDark = window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  const theme = saved || (prefersDark ? "dark" : "light");
  document.documentElement.setAttribute("data-theme", theme);
}

function toggleTheme() {
  const current = document.documentElement.getAttribute("data-theme") || "light";
  const next = current === "dark" ? "light" : "dark";
  document.documentElement.setAttribute("data-theme", next);
  localStorage.setItem("nrityahub_theme", next);
}

function toFriendlyPositive(key) {
  switch (key) {
    case "spine":
      return "Your posture is strong and your spine stayed straight.";
    case "head_position":
      return "Your head stayed steady throughout the movement.";
    case "araimandi_depth":
      return "Your araimandi stance was well balanced.";
    case "speed_transitions":
      return "Your transitions flowed smoothly.";
    default:
      return "Beautiful effort! Keep practising.";
  }
}

function toFriendlyCorrection(key) {
  switch (key) {
    case "spine":
      return "Your posture is improving. Keep your spine straight.";
    case "head_position":
      return "Keep your head steady throughout the movement.";
    case "araimandi_depth":
      return "Try sitting a little deeper in araimandi.";
    case "speed_transitions":
      return "Practise the transitions more smoothly.";
    default:
      return "Keep your posture steady and balanced.";
  }
}

function renderRoadmap(lessons) {
  const grid = qs("roadmapGrid");
  grid.innerHTML = "";
  lessons.forEach((lesson) => {
    const row = document.createElement("div");
    const available = Boolean(lesson.is_active && lesson.is_unlocked);
    const prereqMet = !available && lesson.unlock_state === "PREREQUISITE_MET_AWAITING_CRITERIA";
    row.className = `lesson-row ${available ? "available" : "locked"}`;

    let subText = "Complete previous step with 4–5 ★";
    if (available) {
      subText = lesson.best_stars >= 4
        ? "Completed • Earned 4+ stars"
        : "Available now • Watch and practise";
    } else if (prereqMet) {
      subText = "Step 1 complete • Next guide coming soon";
    }

    const pillText = available ? `${lesson.best_stars} / 5 ★` : (prereqMet ? "Unlocked Soon" : "Locked");
    const pillClass = available ? "open" : "locked";

    row.innerHTML = `
      <div>
        <div class="lesson-row-title">Step ${lesson.lesson_number}: ${lesson.title.replace(/^Lesson \d+:\s*/, "")}</div>
        <div class="lesson-row-sub">${subText}</div>
      </div>
      <span class="lesson-row-pill ${pillClass}">${pillText}</span>
    `;

    if (available) {
      row.addEventListener("click", () => showView("viewLesson"));
    }
    grid.appendChild(row);
  });
}

function renderRecentAttempts(attempts) {
  const container = qs("recentAttemptsList");
  if (!attempts || attempts.length === 0) {
    container.innerHTML = `<p class="muted">No practice recorded yet. Start Step 1 whenever you are ready.</p>`;
    return;
  }

  container.innerHTML = attempts
    .slice(0, 5)
    .map((a) => {
      const isUncertain = a.assessment_status === "UNCERTAIN";
      const label = isUncertain
        ? "Try again with clearer view"
        : a.step_passed
          ? "Great job • Next step unlocked"
          : "Keep practising";
      const right = isUncertain
        ? `<span class="muted">Not scored</span>`
        : `<span class="recent-stars">${renderStars(a.stars_awarded)}</span>`;

      return `
        <div class="recent-item">
          <div>
            <strong>Practice #${a.id}</strong>
            <div class="muted">${label}</div>
          </div>
          ${right}
        </div>
      `;
    })
    .join("");
}

async function loadCurriculum() {
  const res = await fetch("/api/curriculum", { headers: getStudentHeaders() });
  const data = await res.json();
  state.curriculum = data;

  const progress = data.lesson_1_progress || { best_stars: 0, unlocked_next_step: false };
  const bestStars = progress.best_stars || 0;

  qs("bestStarsBadge").textContent = `${bestStars} / 5 ★`;
  qs("homeBestStars").textContent = renderStars(bestStars);
  qs("homeProgressNote").textContent = progress.unlocked_next_step
    ? "Excellent! Step 1 completed"
    : bestStars > 0
      ? "Keep practising for 4–5 stars"
      : "Ready to begin";

  const active = data.active_lesson;
  const cleanTitle = active.title.replace(/^Lesson \d+:\s*/, "");
  qs("homeLessonTitle").textContent = cleanTitle;
  qs("homeSollukattu").textContent = "Tai Ya Tai Hi";
  qs("lessonTitle").textContent = cleanTitle;
  qs("lessonSollukattu").textContent = "Tai Ya Tai Hi";
  qs("refVideo").src = active.reference_video_url;

  renderRoadmap(data.lessons || []);
  renderRecentAttempts(data.recent_attempts || []);
}

async function startCameraPreview() {
  const errBox = qs("cameraErrorBox");
  errBox.classList.add("hidden");
  errBox.textContent = "";

  if (state.stream) {
    state.stream.getTracks().forEach((t) => t.stop());
    state.stream = null;
  }

  try {
    state.stream = await navigator.mediaDevices.getUserMedia({
      video: {
        width: { ideal: 1280 },
        height: { ideal: 720 },
        facingMode: state.facingMode,
      },
      audio: false,
    });
    const preview = qs("previewVideo");
    preview.srcObject = state.stream;
    preview.classList.toggle("mirrored", state.facingMode === "user");
  } catch (_err) {
    errBox.textContent = "Camera is unavailable right now. Please allow camera access or upload a recorded video below.";
    errBox.classList.remove("hidden");
  }
}

function stopTimer() {
  if (state.timerInterval) {
    clearInterval(state.timerInterval);
    state.timerInterval = null;
  }
}

function formatTime(sec) {
  const m = String(Math.floor(sec / 60)).padStart(2, "0");
  const s = String(sec % 60).padStart(2, "0");
  return `${m}:${s}`;
}

function resetCameraUI() {
  stopTimer();
  state.recSeconds = 0;
  state.recordedChunks = [];
  if (state.recordedUrl) {
    URL.revokeObjectURL(state.recordedUrl);
    state.recordedUrl = null;
  }
  state.recordedBlob = null;

  qs("previewVideo").classList.remove("hidden");
  qs("framingHint").classList.remove("hidden");
  qs("recordedPlaybackVideo").classList.add("hidden");
  qs("recordedPlaybackVideo").removeAttribute("src");
  qs("recIndicator").classList.add("hidden");
  qs("liveControls").classList.remove("hidden");
  qs("btnStartRecording").classList.remove("hidden");
  qs("btnStopRecording").classList.add("hidden");
  qs("reviewControls").classList.add("hidden");
}

async function beginCountdownAndRecord() {
  if (!state.stream) {
    await startCameraPreview();
    if (!state.stream) return;
  }
  resetCameraUI();
  qs("btnStartRecording").classList.add("hidden");

  const cd = qs("countdownBanner");
  cd.classList.remove("hidden");
  for (const num of ["3", "2", "1"]) {
    cd.textContent = num;
    await new Promise((r) => setTimeout(r, 850));
  }
  cd.classList.add("hidden");

  const mime = ["video/webm;codecs=vp8", "video/webm", "video/mp4"].find((m) =>
    MediaRecorder.isTypeSupported(m)
  ) || "";
  state.mediaRecorder = mime
    ? new MediaRecorder(state.stream, { mimeType: mime })
    : new MediaRecorder(state.stream);
  state.recordedChunks = [];

  state.mediaRecorder.ondataavailable = (ev) => {
    if (ev.data && ev.data.size > 0) state.recordedChunks.push(ev.data);
  };

  state.mediaRecorder.onstop = () => {
    stopTimer();
    const type = state.mediaRecorder.mimeType || "video/webm";
    state.recordedBlob = new Blob(state.recordedChunks, { type });
    state.recordedUrl = URL.createObjectURL(state.recordedBlob);

    qs("previewVideo").classList.add("hidden");
    qs("framingHint").classList.add("hidden");
    qs("recIndicator").classList.add("hidden");
    qs("liveControls").classList.add("hidden");

    const playback = qs("recordedPlaybackVideo");
    playback.src = state.recordedUrl;
    playback.classList.remove("hidden");
    qs("reviewControls").classList.remove("hidden");
  };

  state.mediaRecorder.start(250);
  qs("recIndicator").classList.remove("hidden");
  qs("recTimer").textContent = "00:00";
  qs("btnStopRecording").classList.remove("hidden");
  state.timerInterval = setInterval(() => {
    state.recSeconds += 1;
    qs("recTimer").textContent = formatTime(state.recSeconds);
  }, 1000);
}

async function submitVideoBlob(blob, filename = "practice.webm") {
  showView("viewLoading");
  try {
    const res = await fetch("/api/evaluate?lesson_number=1", {
      method: "POST",
      headers: {
        ...getStudentHeaders(),
        "Content-Type": blob.type || "video/webm",
        "X-Filename": filename,
      },
      body: blob,
    });
    const data = await res.json();
    if (!res.ok) {
      throw new Error("Could not review recording.");
    }
    renderFriendlyResult(data);
    showView("viewResult");
  } catch (_err) {
    qs("cameraErrorBox").textContent = "We could not review that video. Please try recording again.";
    qs("cameraErrorBox").classList.remove("hidden");
    showView("viewCamera");
  }
}

function renderFriendlyResult(payload) {
  const ev = payload.evaluation;
  const banner = qs("resultBanner");
  banner.classList.remove("passed", "retry", "uncertain");

  const positives = [];
  const corrections = [];

  (ev.criteria_results || []).forEach((cr) => {
    if (cr.feedback_type === "POSITIVE") {
      positives.push(toFriendlyPositive(cr.criterion_key));
    } else if (cr.feedback_type === "CORRECTIVE") {
      corrections.push(toFriendlyCorrection(cr.criterion_key));
    }
  });

  if (ev.assessment_status === "UNCERTAIN") {
    banner.classList.add("uncertain");
    qs("starsDisplay").textContent = "☆☆☆☆☆";
    qs("resultHeadline").textContent = "Let's try that again!";
    qs("resultSubtext").textContent = "\"Make sure your full body is clearly visible in bright lighting.\"";
    qs("resultOutcome").textContent = "No stars were deducted. Record again whenever you are ready.";
    corrections.push("Step back slightly so your head and feet fit comfortably in the frame.");
  } else if (ev.step_passed) {
    banner.classList.add("passed");
    qs("starsDisplay").textContent = renderStars(ev.stars_awarded);
    qs("resultHeadline").textContent = "Wonderful effort!";
    qs("resultSubtext").textContent = "\"You are improving. Keep practising!\"";
    qs("resultOutcome").textContent = "Excellent! Your next lesson is unlocked.";
  } else {
    banner.classList.add("retry");
    qs("starsDisplay").textContent = renderStars(ev.stars_awarded);
    qs("resultHeadline").textContent = "Good effort!";
    qs("resultSubtext").textContent = "\"You are improving. Keep practising!\"";
    qs("resultOutcome").textContent = "Good effort! Practise once more to improve your stars.";
  }

  if (ev.assessment_status !== "UNCERTAIN" && corrections.length === 0 && !ev.step_passed) {
    corrections.push("Work on your araimandi position.", "Practise the movement transitions smoothly.");
  }

  const posHtml = positives.length
    ? `<h3>What Went Well</h3><ul class="feedback-list">${positives.map((p) => `<li>${p}</li>`).join("")}</ul>`
    : "";

  const corrHtml = corrections.length
    ? `<h3>Tips for Next Practice</h3><ul class="feedback-list">${corrections.map((c) => `<li>${c}</li>`).join("")}</ul>`
    : `<h3>Keep Going!</h3><p class="muted">Maintain a pleasant smile and steady posture as you continue practising.</p>`;

  qs("feedbackDetailsCard").innerHTML = posHtml + corrHtml;

  if (payload.progress) {
    const best = payload.progress.best_stars || 0;
    qs("bestStarsBadge").textContent = `${best} / 5 ★`;
    qs("homeBestStars").textContent = renderStars(best);
    qs("homeProgressNote").textContent = payload.progress.unlocked_next_step
      ? "Excellent! Step 1 completed"
      : "Keep practising for 4–5 stars";
  }
  if (payload.lessons) renderRoadmap(payload.lessons);
  if (payload.recent_attempts) renderRecentAttempts(payload.recent_attempts);
}

// Navigation & Controls
qs("btnToggleTheme").addEventListener("click", toggleTheme);

qs("btnOpenLesson1").addEventListener("click", () => showView("viewLesson"));
qs("btnQuickPractice").addEventListener("click", async () => {
  resetCameraUI();
  showView("viewCamera");
  await startCameraPreview();
});

qs("btnBackHomeFromLesson").addEventListener("click", () => {
  qs("refVideo").pause();
  showView("viewHome");
});

qs("btnTogglePlay").addEventListener("click", () => {
  const v = qs("refVideo");
  if (v.paused) {
    v.play();
    qs("btnTogglePlay").textContent = "Pause Reference";
  } else {
    v.pause();
    qs("btnTogglePlay").textContent = "Play Reference";
  }
});

qs("refVideo").addEventListener("ended", () => {
  qs("btnTogglePlay").textContent = "Play Reference";
});

qs("btnReplayRef").addEventListener("click", () => {
  const v = qs("refVideo");
  v.currentTime = 0;
  v.play();
  qs("btnTogglePlay").textContent = "Pause Reference";
});

qs("btnStartPractice").addEventListener("click", async () => {
  qs("refVideo").pause();
  resetCameraUI();
  showView("viewCamera");
  await startCameraPreview();
});

qs("btnBackFromCamera").addEventListener("click", () => {
  if (state.mediaRecorder && state.mediaRecorder.state !== "inactive") {
    state.mediaRecorder.stop();
  }
  showView("viewLesson");
});

qs("btnSwitchCamera").addEventListener("click", async () => {
  state.facingMode = state.facingMode === "user" ? "environment" : "user";
  await startCameraPreview();
});

qs("btnStartRecording").addEventListener("click", beginCountdownAndRecord);
qs("btnStopRecording").addEventListener("click", () => {
  if (state.mediaRecorder && state.mediaRecorder.state !== "inactive") {
    state.mediaRecorder.stop();
  }
});
qs("btnRetakeRecording").addEventListener("click", async () => {
  resetCameraUI();
  await startCameraPreview();
});
qs("btnSubmitEvaluation").addEventListener("click", () => {
  if (state.recordedBlob) submitVideoBlob(state.recordedBlob, "student_practice.webm");
});

qs("fallbackFileInput").addEventListener("change", (ev) => {
  qs("btnEvaluateUploadedFile").disabled = !(ev.target.files && ev.target.files.length > 0);
});
qs("btnEvaluateUploadedFile").addEventListener("click", () => {
  const file = qs("fallbackFileInput").files[0];
  if (file) submitVideoBlob(file, file.name);
});

qs("btnRetrySameStep").addEventListener("click", async () => {
  resetCameraUI();
  showView("viewCamera");
  await startCameraPreview();
});

qs("btnBackToLessons").addEventListener("click", () => {
  loadCurriculum().catch(() => {});
  showView("viewHome");
});

applySavedTheme();
loadCurriculum().catch(() => {});
