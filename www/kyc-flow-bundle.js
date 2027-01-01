(() => {
  const STORE_KEY = "kyc_flow_models_single_v1";

  const defaults = {
    vcam: {
      vcamRemoveDetection: false,
      vcamLivenessDetection: false,
      vcamFaceMatching: false,
      vcamRemoveBiometric: false,
      vcamRandomDeviceIdEnabled: false,
      vcamRandomDeviceId: "SIM_DEV_000000",
      vcamAppHijackEnabled: false,
      vcamSelectedApp: "",
      resolution: "1080p FHD",
      fps: 30,
      photoDataUrl: null
    },
    deepfake: {
      deepfakeModel: "Avatar Alpha (CEO)",
      deepfakePhoto1: null,
      deepfakePhoto2: null,
      deepfakePrompt: "",
      deepfakeResultVideo: null,
      outputMode: "video",
      preset: ""
    },
    id: {
      topPhoto: null,
      country: "United States",
      documentType: "Passport",
      firstName: "",
      lastName: "",
      dob: "",
      gender: "Female",
      documentNumber: "",
      nationality: "American",
      doc_result: null,
      doc_result_back: null
    },
    obs: {
      obsIp: "127.0.0.1",
      obsPort: 4455,
      obsSecret: "",
      obsScene: "Virtual Stage"
    }
  };

  function getStore() {
    if (!window.KYC_FLOW_STORE) {
      window.KYC_FLOW_STORE = {
        models: JSON.parse(JSON.stringify(defaults)),
        engines: { vcam: null, deepfake: null, id: null, obs: null },
        save() {
          try {
            const safe = JSON.parse(JSON.stringify(this.models, (_, v) =>
              typeof v === "string" && v.startsWith("blob:") ? null : v
            ));
            localStorage.setItem(STORE_KEY, JSON.stringify(safe));
          } catch (_) {}
        },
        load() {
          try {
            const raw = localStorage.getItem(STORE_KEY);
            if (!raw) return;
            const parsed = JSON.parse(raw);
            Object.keys(defaults).forEach((k) => {
              this.models[k] = { ...defaults[k], ...(parsed[k] || {}) };
            });
          } catch (_) {}
        }
      };
      window.KYC_FLOW_STORE.load();
    }
    return window.KYC_FLOW_STORE;
  }

  async function sha256Base64(input) {
    const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(input));
    return btoa(String.fromCharCode(...new Uint8Array(hash)));
  }

  const modules = {
    vcam: {
      genDeviceId() {
        const s = getStore();
        const code = Math.floor(100000 + Math.random() * 900000);
        s.models.vcam.vcamRandomDeviceId = `SIM_DEV_${code}`;
        s.save();
        return s.models.vcam.vcamRandomDeviceId;
      },
      async getInstalledApps() {
        const bridge = window.Capacitor?.Plugins?.InstalledApps || window.Capacitor?.Plugins?.KycFlowBridge;
        if (!bridge?.getInstalledApps) return [];
        const res = await bridge.getInstalledApps();
        return Array.isArray(res) ? res : (res?.apps || []);
      }
    },
    deepfake: {
      async generate(payload = {}) {
        const s = getStore();
        const cfg = { ...s.models.deepfake, ...payload };
        if (payload.endpoint && !payload.endpoint.startsWith("/api/")) {
          const res = await fetch(payload.endpoint, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(cfg)
          });
          if (res.ok) return await res.json();
        }
        return { status: "local_fallback", model: cfg.deepfakeModel };
      }
    },
    id: {
      documentTypes: [
        "Passport",
        "Passport Card",
        "Driver’s License (REAL ID)",
        "State ID Card",
        "Green Card (Form I-551)",
        "EAD Card (Form I-766)",
        "Social Security Card (SSN)",
        "Health Insurance Card",
        "Military / Federal ID",
        "Global Entry / NEXUS",
        "Voter Registration Card"
      ],
      saveRecord(data = {}) {
        const s = getStore();
        Object.assign(s.models.id, data);
        s.save();
        return s.models.id;
      }
    },
    obs: {
      socket: null,
      connect(overrides = {}, onStatus = () => {}) {
        const s = getStore();
        const cfg = { ...s.models.obs, ...overrides };
        const url = `ws://${cfg.obsIp}:${cfg.obsPort}`;
        if (this.socket) {
          try { this.socket.close(); } catch (_) {}
        }
        const ws = new WebSocket(url);
        this.socket = ws;
        ws.onmessage = async (ev) => {
          let msg;
          try { msg = JSON.parse(ev.data); } catch (_) { return; }
          if (msg.op === 0) {
            const auth = msg.d?.authentication;
            const idData = { rpcVersion: 1, eventSubscriptions: 0 };
            if (auth && cfg.obsSecret) {
              const h1 = await sha256Base64(cfg.obsSecret + auth.salt);
              idData.authentication = await sha256Base64(h1 + auth.challenge);
            }
            ws.send(JSON.stringify({ op: 1, d: idData }));
          } else if (msg.op === 2) {
            onStatus("IDENTIFIED");
            ws.send(JSON.stringify({
              op: 6,
              d: {
                requestType: "SetCurrentProgramScene",
                requestId: String(Date.now()),
                requestData: { sceneName: cfg.obsScene || "Virtual Stage" }
              }
            }));
          }
        };
        ws.onerror = () => onStatus("SOCKET_ERROR");
        ws.onclose = () => onStatus("DISCONNECTED");
      }
    }
  };

  window.addEventListener("message", (ev) => {
    const msg = ev && ev.data;
    if (!msg || msg.type !== "KYC_FLOW_SYNC" || !msg.module || !msg.data) return;
    const s = getStore();
    if (msg.module in s.models) {
      Object.assign(s.models[msg.module], msg.data);
      s.save();
    }
  });

  getStore();
  window.KYC_FLOW_MODULES = modules;
})();
