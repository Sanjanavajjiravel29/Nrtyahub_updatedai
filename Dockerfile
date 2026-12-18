FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PYTHONPATH=/app \
    AI_UPDATED_RUNTIME_DIR=/var/data \
    AI_UPDATED_DELETE_UPLOAD_AFTER_EVAL=true

# System libraries needed by MediaPipe, OpenCV headless, and TFLite on Linux
RUN apt-get update && apt-get install -y --no-install-recommends \
    libglib2.0-0 \
    libgl1 \
    libgomp1 \
    libstdc++6 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY requirements.txt /app/AI_Updated/requirements.txt
RUN pip install --upgrade pip && pip install -r /app/AI_Updated/requirements.txt

# Copy runtime backend, frontend, criteria, models, cache, and 5 reference videos from repo root (.)
COPY backend /app/AI_Updated/backend
COPY cache /app/AI_Updated/cache
COPY criteria /app/AI_Updated/criteria
COPY frontend /app/AI_Updated/frontend
COPY models /app/AI_Updated/models
COPY reference_videos /app/AI_Updated/reference_videos

RUN mkdir -p /var/data/data /var/data/cache /var/data/uploads /var/data/snapshots

EXPOSE 8010

CMD ["sh", "-c", "uvicorn AI_Updated.backend.app:app --host 0.0.0.0 --port ${PORT:-8010}"]
