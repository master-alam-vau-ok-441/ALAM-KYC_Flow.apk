import os
import sys
import json
import subprocess
import cv2

MODELS_DIR = "/opt/kycflow/models"
INSWAPPER_PATH = os.path.join(MODELS_DIR, "inswapper_128.onnx")


def run_ffmpeg_fallback(photo1: str, out_mp4: str):
    if os.path.exists(photo1):
        cmd = [
            "ffmpeg", "-y", "-loop", "1", "-i", photo1,
            "-vf", "scale=1280:720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2,format=yuv420p",
            "-t", "3", "-r", "30", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p",
            out_mp4
        ]
    else:
        cmd = [
            "ffmpeg", "-y", "-f", "lavfi", "-i", "color=c=#0f172a:s=1280x720:r=30:d=3",
            "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p",
            out_mp4
        ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def run_insightface_swap(photo1: str, photo2: str, out_mp4: str) -> bool:
    if not (os.path.exists(photo1) and os.path.exists(photo2) and os.path.exists(INSWAPPER_PATH)):
        return False
    try:
        import insightface
        app = insightface.app.FaceAnalysis(name="buffalo_l", root=MODELS_DIR, providers=["CPUExecutionProvider"])
        app.prepare(ctx_id=-1, det_size=(640, 640))
        swapper = insightface.model_zoo.get_model(INSWAPPER_PATH, providers=["CPUExecutionProvider"])

        source_img = cv2.imread(photo1)
        target_img = cv2.imread(photo2)
        if source_img is None or target_img is None:
            return False

        source_faces = app.get(source_img)
        target_faces = app.get(target_img)
        if not source_faces or not target_faces:
            return False

        swapped = swapper.get(target_img, target_faces[0], source_faces[0], paste_back=True)
        tmp_png = out_mp4 + ".png"
        cv2.imwrite(tmp_png, swapped)

        cmd = [
            "ffmpeg", "-y", "-loop", "1", "-i", tmp_png,
            "-vf", "scale=1280:720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2,zoompan=z='min(zoom+0.0015,1.12)':d=90:s=1280x720:fps=30,format=yuv420p",
            "-t", "3", "-r", "30", "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p",
            out_mp4
        ]
        subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if os.path.exists(tmp_png):
            os.remove(tmp_png)
        return os.path.exists(out_mp4)
    except Exception:
        return False


def main():
    job_dir = sys.argv[1]
    meta_path = os.path.join(job_dir, "meta.json")
    status_path = os.path.join(job_dir, "status.json")
    out_mp4 = os.path.join(job_dir, "result.mp4")

    if os.path.exists(meta_path):
        with open(meta_path, "r", encoding="utf-8") as f:
            json.load(f)

    photo1 = os.path.join(job_dir, "photo1.png")
    photo2 = os.path.join(job_dir, "photo2.png")

    ok = run_insightface_swap(photo1, photo2, out_mp4)
    if not ok:
        run_ffmpeg_fallback(photo1, out_mp4)

    with open(status_path, "w", encoding="utf-8") as f:
        json.dump({"status": "completed", "engine": "insightface+ffmpeg" if ok else "ffmpeg_fallback"}, f)


if __name__ == "__main__":
    main()
