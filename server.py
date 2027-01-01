import os
import json
import time
import uuid
import base64
import subprocess
from typing import Dict, Any, Optional
from fastapi import FastAPI, Request, Query, HTTPException
from fastapi.responses import JSONResponse, Response
from pydantic import BaseModel

app = FastAPI(title="KYC Flow Deepfake API")

ALLOWED_ORIGINS = {
    "capacitor://localhost",
    "http://localhost",
    "https://localhost",
}

JOBS: Dict[str, Dict[str, Any]] = {}
OUTPUT_DIR = os.path.abspath("/opt/kycflow/outputs")
WORKER_SCRIPT = "/opt/kycflow/worker.py"
VENV_PYTHON = "/opt/kycflow/venv/bin/python"
os.makedirs(OUTPUT_DIR, exist_ok=True)


class GenerateRequest(BaseModel):
    model: str = "Avatar Alpha (CEO)"
    photo1: Optional[str] = None
    photo2: Optional[str] = None
    prompt: str = ""


def apply_cors_headers(response: Response, origin: Optional[str]) -> Response:
    allow_origin = origin if origin in ALLOWED_ORIGINS else "capacitor://localhost"
    response.headers["Access-Control-Allow-Origin"] = allow_origin
    response.headers["Vary"] = "Origin"
    response.headers["Access-Control-Allow-Methods"] = "POST, GET, OPTIONS"
    response.headers["Access-Control-Allow-Headers"] = "Content-Type, Authorization, X-WebView-Origin"
    response.headers["Access-Control-Max-Age"] = "86400"
    return response


@app.middleware("http")
async def cors_middleware(request: Request, call_next):
    origin = request.headers.get("origin") or request.headers.get("x-webview-origin")
    if request.method == "OPTIONS":
        resp = Response(status_code=204)
        return apply_cors_headers(resp, origin)
    response = await call_next(request)
    return apply_cors_headers(response, origin)


def save_data_url_image(data_url: Optional[str], target_path: str) -> bool:
    if not data_url or "," not in data_url:
        return False
    _, b64 = data_url.split(",", 1)
    try:
        raw = base64.b64decode(b64)
        with open(target_path, "wb") as f:
            f.write(raw)
        return True
    except Exception:
        return False


def build_job_response(request: Request, job_id: str, job: Dict[str, Any]) -> Dict[str, Any]:
    base_url = str(request.base_url).rstrip("/")
    payload: Dict[str, Any] = {
        "jobId": job_id,
        "status": job["status"],
    }
    if job["status"] == "completed" and job.get("video_file"):
        payload["videoUrl"] = f"{base_url}/api/deepfake/video/{job_id}"
    if job.get("error"):
        payload["error"] = job["error"]
    return payload


@app.post("/api/deepfake/generate")
async def generate_deepfake(req: GenerateRequest, request: Request):
    job_id = str(uuid.uuid4())
    job_dir = os.path.join(OUTPUT_DIR, job_id)
    os.makedirs(job_dir, exist_ok=True)

    save_data_url_image(req.photo1, os.path.join(job_dir, "photo1.png"))
    save_data_url_image(req.photo2, os.path.join(job_dir, "photo2.png"))

    with open(os.path.join(job_dir, "meta.json"), "w", encoding="utf-8") as f:
        json.dump({"model": req.model, "prompt": req.prompt}, f)

    subprocess.Popen(
        [VENV_PYTHON, WORKER_SCRIPT, job_dir],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        start_new_session=True,
    )

    video_path = os.path.join(job_dir, "result.mp4")
    JOBS[job_id] = {
        "status": "processing",
        "created_at": time.time(),
        "model": req.model,
        "prompt": req.prompt,
        "video_file": video_path,
        "error": None,
    }
    return JSONResponse(status_code=202, content={"jobId": job_id, "status": "processing"})


@app.get("/api/deepfake/generate")
async def poll_deepfake(request: Request, jobId: str = Query(...)):
    job = JOBS.get(jobId)
    job_dir = os.path.join(OUTPUT_DIR, jobId)
    video_path = os.path.join(job_dir, "result.mp4")
    status_path = os.path.join(job_dir, "status.json")

    if not job and not os.path.exists(job_dir):
        raise HTTPException(status_code=404, detail="Job not found")

    if not job:
        job = {"status": "processing", "video_file": video_path, "error": None}
        JOBS[jobId] = job

    if os.path.exists(video_path) and os.path.exists(status_path):
        job["status"] = "completed"
        job["video_file"] = video_path

    return JSONResponse(content=build_job_response(request, jobId, job))


@app.get("/api/deepfake/video/{job_id}")
async def get_video(job_id: str):
    video_path = os.path.join(OUTPUT_DIR, job_id, "result.mp4")
    if not os.path.exists(video_path):
        raise HTTPException(status_code=404, detail="Video not ready")
    with open(video_path, "rb") as f:
        data = f.read()
    return Response(content=data, media_type="video/mp4")
