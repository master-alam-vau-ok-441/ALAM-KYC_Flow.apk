let vcamDeviceId = "SIM_DEV_" + Math.floor(100000 + Math.random() * 900000);
let vcamVideoEl = null;
let vcamVideoFileBlob = null;
let vcamVideoExt = "webm";
let vcamVideoMime = "video/webm";
let vcamSelectedPkg = "";

function setVcamBadge(text, color) {
  const badge = document.getElementById("vcamStateBadge");
  if (!badge) return;
  badge.textContent = text;
  badge.style.color = color || "#94a3b8";
}

function appendVcamLog(line) {
  const log = document.getElementById("vcamLog");
  if (!log) return;
  log.textContent = `${log.textContent}\n${line}`;
  log.scrollTop = log.scrollHeight;
}

function refreshDeviceId(forceNew) {
  if (forceNew || !vcamDeviceId) {
    vcamDeviceId = "SIM_DEV_" + Math.floor(100000 + Math.random() * 900000);
  }
  const el = document.getElementById("vcamDeviceIdText");
  if (el) el.textContent = "Device ID: " + vcamDeviceId;
}
refreshDeviceId(false);

async function saveToKycGallery({ base64, blob, url, fileName, mimeType, isImage }) {
  const mediaPlugin =
    window.Capacitor?.Plugins?.MediaStorePlugin ||
    window.Capacitor?.Plugins?.KycFlowBridge;

  let finalBlob = blob || null;
  if (!base64 && !finalBlob && url) {
    const resp = await fetch(url);
    finalBlob = await resp.blob();
  }

  let finalBase64 = base64 || "";
  if (!finalBase64 && finalBlob) {
    finalBase64 = await new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result).split(",")[1] || "");
      reader.onerror = reject;
      reader.readAsDataURL(finalBlob);
    });
  }

  if (finalBase64 && mediaPlugin) {
    const payload = {
      base64: finalBase64,
      fileName,
      album: "KYC_Flow",
      mimeType: mimeType || (isImage ? "image/png" : "video/webm")
    };
    if (isImage && typeof mediaPlugin.saveImage === "function") {
      await mediaPlugin.saveImage(payload);
      return `Saved to Gallery (Pictures/KYC_Flow): ${fileName}`;
    }
    if (!isImage && typeof mediaPlugin.saveVideo === "function") {
      await mediaPlugin.saveVideo(payload);
      return `Saved to Gallery (Movies/KYC_Flow): ${fileName}`;
    }
    if (typeof mediaPlugin.saveMedia === "function") {
      await mediaPlugin.saveMedia(payload);
      return `Saved to Gallery (KYC_Flow): ${fileName}`;
    }
  }

  const dlBlob =
    finalBlob ||
    new Blob(
      [Uint8Array.from(atob(finalBase64), (c) => c.charCodeAt(0))],
      { type: mimeType || (isImage ? "image/png" : "video/webm") }
    );
  const dlUrl = URL.createObjectURL(dlBlob);
  const a = document.createElement("a");
  a.href = dlUrl;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(dlUrl), 4000);
  return `Saved via download fallback: ${fileName}`;
}

document.getElementById("vcamRemoveDetection").addEventListener("change", (e) => {
  appendVcamLog(`[OPT] Remove Detection: ${e.target.checked ? "ON" : "OFF"}`);
});
document.getElementById("vcamRemoveBiometric").addEventListener("change", (e) => {
  appendVcamLog(`[OPT] Remove Biometric: ${e.target.checked ? "ON" : "OFF"}`);
});
document.getElementById("vcamRandomDeviceToggle").addEventListener("change", (e) => {
  if (e.target.checked) refreshDeviceId(true);
  appendVcamLog(`[DEV_ID] Random Device ID ${e.target.checked ? "ENABLED" : "OFF"} -> ${vcamDeviceId}`);
});

async function loadInstalledTargetApps() {
  const select = document.getElementById("vcamTargetAppSelect");
  if (!select) return;

  const fallbackApps = [
    { packageName: "com.whatsapp", label: "WhatsApp" },
    { packageName: "org.telegram.messenger", label: "Telegram" },
    { packageName: "com.instagram.android", label: "Instagram" },
    { packageName: "com.facebook.katana", label: "Facebook" },
    { packageName: "com.zhiliaoapp.musically", label: "TikTok" },
    { packageName: "com.google.android.gm", label: "Gmail" }
  ];

  let apps = [];
  try {
    const plugin = window.Capacitor?.Plugins?.InstalledAppsPlugin;
    if (plugin && typeof plugin.listApps === "function") {
      const res = await plugin.listApps();
      if (Array.isArray(res?.apps)) apps = res.apps;
    }
  } catch (_) {}

  if (!apps.length) apps = fallbackApps;

  select.innerHTML = `<option value="">Select a target application to hook</option>`;
  apps
    .sort((a, b) => String(a.label || a.packageName).localeCompare(String(b.label || b.packageName)))
    .forEach((app) => {
      const opt = document.createElement("option");
      opt.value = app.packageName;
      opt.textContent = `${app.label || app.packageName} (${app.packageName})`;
      select.appendChild(opt);
    });
  appendVcamLog(`[APPS] Loaded ${apps.length} applications.`);
}

document.getElementById("vcamRefreshAppsBtn").addEventListener("click", async () => {
  appendVcamLog("[APPS] Refreshing installed applications...");
  await loadInstalledTargetApps();
});
document.getElementById("vcamTargetAppSelect").addEventListener("change", (e) => {
  vcamSelectedPkg = e.target.value;
  appendVcamLog(`[TARGET] Selected: ${vcamSelectedPkg || "None"}`);
});

document.getElementById("vcamPhotoInput").addEventListener("change", (e) => {
  const f = e.target.files && e.target.files[0];
  if (!f) return;
  const r = new FileReader();
  r.onload = (ev) => {
    const img = new Image();
    img.onload = () => {
      vcamImg = img;
      vcamVideoEl = null;
      vcamVideoFileBlob = null;
      document.getElementById("vcamPhotoPreview").innerHTML = `<img src="${ev.target.result}" alt="Photo" />`;
      drawVcam();
      appendVcamLog(`[MEDIA] Loaded photo: ${f.name}`);
    };
    img.src = ev.target.result;
  };
  r.readAsDataURL(f);
});

document.getElementById("vcamVideoInput").addEventListener("change", (e) => {
  const f = e.target.files && e.target.files[0];
  if (!f) return;
  vcamVideoFileBlob = f;
  vcamVideoMime = f.type || "video/mp4";
  vcamVideoExt = (f.name.split(".").pop() || "mp4").toLowerCase();
  const url = URL.createObjectURL(f);
  const vid = document.createElement("video");
  vid.src = url;
  vid.muted = true;
  vid.loop = true;
  vid.playsInline = true;
  vid.play().catch(() => {});
  vcamVideoEl = vid;
  document.getElementById("vcamVideoPreview").innerHTML = `<video src="${url}" muted autoplay loop playsinline></video>`;
  appendVcamLog(`[MEDIA] Loaded video: ${f.name}`);
});

function drawVcam() {
  const c = document.getElementById("vcamCanvas");
  const ctx = c.getContext("2d");
  ctx.fillStyle = "#020617";
  ctx.fillRect(0, 0, c.width, c.height);

  if (vcamVideoEl && vcamVideoEl.readyState >= 2) {
    ctx.drawImage(vcamVideoEl, 0, 0, c.width, c.height);
  } else if (vcamImg) {
    ctx.drawImage(vcamImg, 0, 0, c.width, c.height);
  }

  ctx.fillStyle = "rgba(5, 7, 15, 0.72)";
  ctx.fillRect(20, 20, 620, 44);
  ctx.fillStyle = "#4ade80";
  ctx.font = "bold 20px monospace";
  ctx.fillText(`VCAM #${frame} | ${vcamSelectedPkg || "NO_TARGET"}`, 32, 49);
}

document.getElementById("startLoopBtn").addEventListener("click", async () => {
  const remDet = document.getElementById("vcamRemoveDetection").checked;
  const remBio = document.getElementById("vcamRemoveBiometric").checked;
  const randDev = document.getElementById("vcamRandomDeviceToggle").checked;

  setVcamBadge("STREAMING", "#4ade80");
  appendVcamLog(`[INJECT] Target=${vcamSelectedPkg || "NONE"} det=${remDet} bio=${remBio} devId=${randDev ? vcamDeviceId : "DEFAULT"}`);

  try {
    await fetch(`${DEEPFAKE_ENDPOINT}/api/vcam/session`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        targetApp: vcamSelectedPkg,
        removeDetection: remDet,
        removeBiometric: remBio,
        randomDeviceId: randDev ? vcamDeviceId : null
      })
    });
  } catch (_) {}

  cancelAnimationFrame(rafId);
  const tick = () => {
    frame++;
    drawVcam();
    rafId = requestAnimationFrame(tick);
  };
  tick();
});

document.getElementById("vcamStopBtn").addEventListener("click", () => {
  cancelAnimationFrame(rafId);
  setVcamBadge("STANDBY", "#94a3b8");
  appendVcamLog("[STREAM] Stopped.");
});

document.getElementById("vcamCaptureFrameBtn").addEventListener("click", async () => {
  drawVcam();
  const c = document.getElementById("vcamCanvas");
  const base64 = c.toDataURL("image/png").split(",")[1];
  const fileName = `VCAM_${Date.now()}.png`;
  try {
    const msg = await saveToKycGallery({ base64, fileName, mimeType: "image/png", isImage: true });
    appendVcamLog(`[GALLERY] ${msg}`);
  } catch (err) {
    appendVcamLog(`[ERR] Frame save failed: ${err.message || err}`);
  }
});

document.getElementById("vcamSaveVideoBtn").addEventListener("click", async () => {
  const sourceBlob = vcamVideoFileBlob || (lastGeneratedMedia && !lastGeneratedMedia.isImage ? lastGeneratedMedia.blob : null);
  const sourceUrl = !sourceBlob && lastGeneratedMedia && !lastGeneratedMedia.isImage ? lastGeneratedMedia.url : null;
  if (!sourceBlob && !sourceUrl) {
    appendVcamLog("[ERR] No video loaded or generated to save.");
    return;
  }
  const fileName = `VCAM_VIDEO_${Date.now()}.${vcamVideoExt || "webm"}`;
  try {
    const msg = await saveToKycGallery({
      blob: sourceBlob,
      url: sourceUrl,
      fileName,
      mimeType: vcamVideoMime || "video/webm",
      isImage: false
    });
    appendVcamLog(`[GALLERY] ${msg}`);
  } catch (err) {
    appendVcamLog(`[ERR] Video save failed: ${err.message || err}`);
  }
});

loadInstalledTargetApps();
