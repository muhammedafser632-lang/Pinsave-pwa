(() => {
  "use strict";

  // -----------------------------
  // Constants & Theme Storage
  // -----------------------------
  const THEME_KEY = "pinsave_theme_mode";
  const RESOLVER_API_KEY = "pinsave_resolver_api_url";
  const DB_NAME = "pinsave_local_db";
  const DB_VERSION = 1;
  const STORE_NAME = "download_history";

  const DIRECT_IMAGE_EXT = new Set(["jpg", "jpeg", "png", "webp", "gif"]);
  const DIRECT_VIDEO_EXT = new Set(["mp4", "mov", "webm"]);
  const ALLOWED_VIDEO_MIMES = new Set(["video/mp4", "video/webm", "video/quicktime"]);
  const MAX_VIDEO_BYTES = 150 * 1024 * 1024;
  const PINTEREST_SHORT_HOSTS = new Set(["pin.it", "www.pin.it"]);
  const PINTEREST_HOST_RE =
    /^(?:[a-z0-9-]+\.)?pinterest\.(?:com|co\.uk|ca|de|fr|in|jp|es|it|nl|se|dk|no|fi|pl|pt|at|ch|be|ie|nz|ru|cl|ph|co\.kr|com\.au|com\.br|com\.mx|com\.ar|com\.co|com\.pe|com\.tw|com\.hk)$/i;
  const PINIMG_HOST_RE = /^(?:[a-z0-9-]+\.)?pinimg\.com$/i;
  const UNSAFE_HOSTS = new Set(["localhost", "localhost.localdomain", "metadata.google.internal"]);
  const URL_EXTRACT_RE = /https?:\/\/[^\s<>"')\]},;]+/gi;

  // -----------------------------
  // App State
  // -----------------------------
  const state = {
    route: "home",
    urlInput: "",
    sharedQueue: [],
    detectedFromShare: false,
    isResolving: false,
    resolutionResult: null,
    history: [],
    filter: "ALL",
    themeMode: readThemePreference(),
    resolverApiUrl: readResolverApiUrl(),
    downloadState: { status: "idle" },
    downloadAbortController: null,
    deferredInstallPrompt: null,
    waitingWorker: null,
  };

  let snackbarTimer = null;
  let dialogConfirmAction = null;

  // -----------------------------
  // Safe DOM Helpers (no innerHTML with untrusted data)
  // -----------------------------
  function el(tag, attrs = {}, children = []) {
    const node = document.createElement(tag);
    for (const [key, val] of Object.entries(attrs)) {
      if (val === undefined || val === null) continue;
      if (key === "className") {
        node.className = val;
      } else if (key === "text") {
        node.textContent = String(val);
      } else if (key.startsWith("on") && typeof val === "function") {
        node.addEventListener(key.slice(2).toLowerCase(), val);
      } else if (key === "href" || key === "src") {
        if (isSafeRenderUrl(String(val))) {
          node.setAttribute(key, String(val));
        }
      } else {
        node.setAttribute(key, String(val));
      }
    }
    for (const child of children) {
      if (child === null || child === undefined) continue;
      node.appendChild(typeof child === "string" ? document.createTextNode(child) : child);
    }
    return node;
  }

  function isSafeRenderUrl(raw) {
    try {
      const u = new URL(raw, window.location.href);
      return u.protocol === "https:" || u.protocol === "http:";
    } catch {
      return false;
    }
  }

  function $(id) {
    return document.getElementById(id);
  }

  // -----------------------------
  // URL Validation (mirrors Android UrlValidator.kt)
  // -----------------------------
  function extractUrls(rawText) {
    if (!rawText) return [];
    const matches = rawText.match(URL_EXTRACT_RE) || [];
    const seen = new Set();
    const out = [];
    for (const m of matches) {
      const cleaned = m.trim().replace(/[.,;:!?)\]]+$/, "");
      if (cleaned && !seen.has(cleaned)) {
        seen.add(cleaned);
        out.push(cleaned);
      }
    }
    return out;
  }

  function isRawIpLiteral(host) {
    if (host.includes(":")) return true;
    if (/^\d{1,3}(?:\.\d{1,3}){3}$/.test(host)) return true;
    if (/^0x[0-9a-f]+$/i.test(host)) return true;
    if (/^\d+$/.test(host)) return true;
    return false;
  }

  function isUnsafeHost(host) {
    const lower = host.toLowerCase().replace(/^\[|\]$|\.+$/g, "");
    return (
      UNSAFE_HOSTS.has(lower) ||
      lower.endsWith(".local") ||
      lower.endsWith(".internal") ||
      isRawIpLiteral(lower)
    );
  }

  function extractExtension(pathname) {
    const last = (pathname || "").split("/").pop() || "";
    const idx = last.lastIndexOf(".");
    if (idx < 0 || idx === last.length - 1) return "";
    return last.slice(idx + 1).toLowerCase();
  }

  function validateUrl(rawUrl) {
    const trimmed = (rawUrl || "").trim();
    if (!trimmed) {
      return { kind: "invalid", reason: "Please enter or share a Pinterest URL." };
    }

    let u;
    try {
      u = new URL(trimmed);
    } catch {
      return { kind: "invalid", reason: "This link format is not valid." };
    }

    if (u.protocol !== "https:" && u.protocol !== "http:") {
      return { kind: "invalid", reason: "Only secure HTTP/HTTPS links are supported." };
    }
    if (u.username || u.password) {
      return { kind: "invalid", reason: "Links containing credentials are not allowed." };
    }

    const host = u.hostname.toLowerCase().replace(/\.+$/, "");
    if (!host || isUnsafeHost(host)) {
      return { kind: "invalid", reason: "Local, private, and internal addresses are blocked." };
    }

    u.protocol = "https:";
    const normalizedUrl = u.toString();

    if (PINTEREST_SHORT_HOSTS.has(host)) {
      if (!u.pathname || u.pathname === "/") {
        return { kind: "invalid", reason: "This pin.it link is incomplete." };
      }
      return { kind: "pinterest", normalizedUrl, isShortLink: true };
    }

    if (PINTEREST_HOST_RE.test(host)) {
      return { kind: "pinterest", normalizedUrl, isShortLink: false };
    }

    if (PINIMG_HOST_RE.test(host)) {
      const ext = extractExtension(u.pathname);
      return {
        kind: "direct",
        normalizedUrl,
        mediaType: DIRECT_VIDEO_EXT.has(ext) ? "VIDEO" : "IMAGE",
      };
    }

    const ext = extractExtension(u.pathname);
    if (DIRECT_IMAGE_EXT.has(ext) || DIRECT_VIDEO_EXT.has(ext)) {
      if (u.port && u.port !== "443" && u.port !== "80") {
        return { kind: "invalid", reason: "Non-standard ports are not allowed for media links." };
      }
      return {
        kind: "direct",
        normalizedUrl,
        mediaType: DIRECT_VIDEO_EXT.has(ext) ? "VIDEO" : "IMAGE",
      };
    }

    return {
      kind: "invalid",
      reason:
        "Unsupported domain. Paste a pinterest.com link, a pin.it short link, or a direct public image/video URL.",
    };
  }

  function sanitizeFileName(rawTitle, ext) {
    const safeExt = (ext || "mp4").toLowerCase().replace(/[^a-z0-9]/g, "") || "mp4";
    const cleaned = (rawTitle || "")
      .replace(/[\\/:*?"<>|\r\n\t]+/g, " ")
      .replace(/\.\./g, "")
      .trim()
      .replace(/\s+/g, "_")
      .replace(/[^A-Za-z0-9_-]/g, "")
      .replace(/^[_-]+|[_-]+$/g, "")
      .slice(0, 48);
    const base = cleaned || `video_${Math.floor(Date.now() / 1000)}`;
    return /^pinsave/i.test(base) ? `${base}.${safeExt}` : `PinSave_${base}.${safeExt}`;
  }

  function inferCategory(url) {
    const lower = (url || "").toLowerCase();
    if (
      lower.includes(".mp4") ||
      lower.includes(".webm") ||
      lower.includes(".mov") ||
      lower.includes("v.pinimg.com") ||
      lower.includes("v1.pinimg.com")
    ) {
      return "VIDEO";
    }
    if (
      lower.includes(".jpg") ||
      lower.includes(".jpeg") ||
      lower.includes(".png") ||
      lower.includes(".webp") ||
      lower.includes(".gif") ||
      lower.includes("i.pinimg.com")
    ) {
      return "IMAGE";
    }
    return null;
  }

  // -----------------------------
  // IndexedDB Local History (mirrors Android Room DB)
  // -----------------------------
  function openDb() {
    return new Promise((resolve, reject) => {
      if (!("indexedDB" in window)) {
        reject(new Error("IndexedDB unavailable"));
        return;
      }
      const req = indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(STORE_NAME)) {
          const store = db.createObjectStore(STORE_NAME, { keyPath: "id", autoIncrement: true });
          store.createIndex("mediaUrl", "mediaUrl", { unique: false });
          store.createIndex("sourceUrl", "sourceUrl", { unique: false });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  async function dbGetAll() {
    try {
      const db = await openDb();
      return await new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, "readonly");
        const req = tx.objectStore(STORE_NAME).getAll();
        req.onsuccess = () => {
          const rows = req.result || [];
          rows.sort((a, b) => (b.downloadedAtMillis || 0) - (a.downloadedAtMillis || 0));
          resolve(rows);
        };
        req.onerror = () => reject(req.error);
      });
    } catch {
      return [];
    }
  }

  async function dbFindDuplicate(mediaUrl, sourceUrl) {
    const all = await dbGetAll();
    return all.find((r) => r.mediaUrl === mediaUrl || r.sourceUrl === sourceUrl) || null;
  }

  async function dbInsert(record) {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, "readwrite");
      const req = tx.objectStore(STORE_NAME).add(record);
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }

  async function dbDelete(id) {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, "readwrite");
      const req = tx.objectStore(STORE_NAME).delete(id);
      req.onsuccess = () => resolve();
      req.onerror = () => reject(req.error);
    });
  }

  async function dbClear() {
    const db = await openDb();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, "readwrite");
      const req = tx.objectStore(STORE_NAME).clear();
      req.onsuccess = () => resolve();
      req.onerror = () => reject(req.error);
    });
  }

  // -----------------------------
  // Theme Persistence
  // -----------------------------
  function readThemePreference() {
    try {
      const saved = localStorage.getItem(THEME_KEY);
      if (saved === "LIGHT" || saved === "DARK" || saved === "SYSTEM") return saved;
    } catch {
      // Ignore storage restriction
    }
    return "SYSTEM";
  }

  function applyTheme(mode) {
    state.themeMode = mode;
    try {
      localStorage.setItem(THEME_KEY, mode);
    } catch {
      // Ignore
    }
    const prefersDark = window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
    const isDark = mode === "DARK" || (mode === "SYSTEM" && prefersDark);
    document.documentElement.dataset.theme = isDark ? "dark" : "light";

    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) metaTheme.setAttribute("content", isDark ? "#0B1320" : "#10243F");

    document.querySelectorAll("[data-theme-choice]").forEach((btn) => {
      btn.classList.toggle("selected", btn.dataset.themeChoice === mode);
    });
  }

  // -----------------------------
  // Optional Authorized Video Resolver Endpoint Config
  // -----------------------------
  function validateResolverApiUrl(raw) {
    const trimmed = (raw || "").trim();
    if (!trimmed) return { ok: true, url: "" };
    let u;
    try {
      u = new URL(trimmed);
    } catch {
      return { ok: false, error: "Enter a valid HTTPS URL (for example https://your-worker.workers.dev)." };
    }
    if (u.protocol !== "https:") {
      return { ok: false, error: "Only HTTPS resolver endpoints are allowed." };
    }
    if (u.username || u.password) {
      return { ok: false, error: "Resolver URL must not include embedded credentials." };
    }
    const host = u.hostname.toLowerCase().replace(/\.+$/, "");
    if (!host || isUnsafeHost(host)) {
      return { ok: false, error: "Local, private, and IP-literal resolver endpoints are blocked." };
    }
    if (u.port && u.port !== "443") {
      return { ok: false, error: "Non-standard ports are not allowed for resolver endpoints." };
    }
    const normalizedPath = u.pathname.replace(/\/+$/, "");
    return { ok: true, url: `${u.origin}${normalizedPath}` };
  }

  function readResolverApiUrl() {
    try {
      const saved = localStorage.getItem(RESOLVER_API_KEY) || "";
      const check = validateResolverApiUrl(saved);
      return check.ok ? check.url : "";
    } catch {
      return "";
    }
  }

  function renderSettingsResolver(feedback = null) {
    const input = $("resolver-api-input");
    const status = $("resolver-api-status");
    if (input && document.activeElement !== input) {
      input.value = state.resolverApiUrl;
    }
    if (!status) return;
    if (feedback) {
      status.textContent = feedback.message;
      status.style.color =
        feedback.kind === "error"
          ? "var(--error)"
          : feedback.kind === "success"
            ? "var(--success)"
            : "var(--text-secondary)";
      status.classList.remove("hidden");
    } else if (state.resolverApiUrl) {
      status.textContent = `Active resolver endpoint: ${state.resolverApiUrl}`;
      status.style.color = "var(--success)";
      status.classList.remove("hidden");
    } else {
      status.textContent = "No backend resolver configured. Direct public MP4 URLs still work.";
      status.style.color = "var(--text-secondary)";
      status.classList.remove("hidden");
    }
  }

  function saveResolverApiUrl(raw) {
    const check = validateResolverApiUrl(raw);
    if (!check.ok) {
      renderSettingsResolver({ kind: "error", message: check.error });
      return;
    }
    state.resolverApiUrl = check.url;
    try {
      if (check.url) localStorage.setItem(RESOLVER_API_KEY, check.url);
      else localStorage.removeItem(RESOLVER_API_KEY);
    } catch {
      // Ignore storage restriction
    }
    renderSettingsResolver(
      check.url
        ? { kind: "success", message: "Video Resolver endpoint saved locally." }
        : { kind: "info", message: "Video Resolver endpoint cleared." }
    );
    showSnackbar(check.url ? "Resolver endpoint saved." : "Resolver endpoint reset.");
  }

  function isAllowedResolvedVideoUrl(raw) {
    try {
      const u = new URL(String(raw || "").trim());
      if (u.protocol !== "https:") return false;
      if (u.username || u.password) return false;
      const host = u.hostname.toLowerCase().replace(/\.+$/, "");
      if (!host || isUnsafeHost(host)) return false;
      if (u.port && u.port !== "443") return false;
      const ext = extractExtension(u.pathname);
      if (u.pathname.toLowerCase().includes(".m3u8")) return false;
      return PINIMG_HOST_RE.test(host) || DIRECT_VIDEO_EXT.has(ext);
    } catch {
      return false;
    }
  }

  function isTrustedStreamUrl(raw, resolverBase) {
    if (!raw || !resolverBase) return false;
    try {
      const stream = new URL(String(raw).trim());
      const base = new URL(resolverBase);
      return stream.protocol === "https:" && stream.origin === base.origin;
    } catch {
      return false;
    }
  }

  function videoMimeForExt(ext) {
    if (ext === "webm") return "video/webm";
    if (ext === "mov") return "video/quicktime";
    return "video/mp4";
  }

  function cancelActiveDownload() {
    if (state.downloadAbortController) {
      state.downloadAbortController.abort();
      state.downloadAbortController = null;
    }
  }

  // -----------------------------
  // Media Resolution & Video-Only Download (Honest Browser-Safe Implementation)
  // -----------------------------
  async function resolveUrl(rawUrl) {
    const validation = validateUrl(rawUrl);
    if (validation.kind === "invalid") {
      return {
        type: "error",
        title: "Invalid Link",
        message: validation.reason,
        url: rawUrl,
        canOpen: false,
      };
    }

    if (!navigator.onLine) {
      return {
        type: "unavailable",
        title: "Internet Required",
        message:
          "You are currently offline. Detecting public MP4 videos and downloading requires an active internet connection.",
        url: validation.normalizedUrl,
        canOpen: true,
        needsProvider: false,
      };
    }

    if (validation.kind === "direct") {
      if (validation.mediaType !== "VIDEO") {
        return {
          type: "unavailable",
          title: "Video Only",
          message:
            "This link points to an image, not a video. PinSave PWA is configured to download public MP4 videos only.",
          url: validation.normalizedUrl,
          canOpen: true,
          needsProvider: false,
        };
      }

      const u = new URL(validation.normalizedUrl);
      const ext = extractExtension(u.pathname) || "mp4";
      const safeExt = DIRECT_VIDEO_EXT.has(ext) ? ext : "mp4";
      const rawName = (u.pathname.split("/").pop() || "video").replace(/\.[^.]+$/, "");
      return {
        type: "success",
        media: {
          sourceUrl: rawUrl.trim(),
          canonicalUrl: validation.normalizedUrl,
          mediaUrl: validation.normalizedUrl,
          streamUrl: null,
          previewUrl: null,
          title: rawName || "Public Video",
          fileName: sanitizeFileName(rawName, safeExt),
          mediaType: "VIDEO",
          mimeType: videoMimeForExt(safeExt),
          fileSizeBytes: null,
          qualityLabel: validation.normalizedUrl.includes("/1080p/")
            ? "Full HD 1080p MP4"
            : validation.normalizedUrl.includes("/720p/")
              ? "HD 720p MP4"
              : "Public Video",
          note: "Direct public video URL detected. Ready to stream to your Downloads folder.",
        },
      };
    }

    // Pinterest short link (pin.it) or Pin page: use optional authorized HTTPS resolver backend
    if (state.resolverApiUrl) {
      try {
        const endpoint = `${state.resolverApiUrl}/api/resolve?url=${encodeURIComponent(
          validation.normalizedUrl
        )}`;
        const resp = await fetch(endpoint, {
          headers: { Accept: "application/json" },
          mode: "cors",
        });
        const data = await resp.json().catch(() => null);

        if (!resp.ok || !data || !data.ok) {
          const code = data?.code || "";
          const isAccessIssue =
            resp.status === 403 ||
            resp.status === 404 ||
            code === "LOGIN_REQUIRED" ||
            code === "ACCESS_DENIED" ||
            code === "NO_PUBLIC_MP4";
          return {
            type: isAccessIssue ? "unavailable" : "error",
            title:
              code === "LOGIN_REQUIRED"
                ? "Sign-In Required on Pinterest"
                : code === "NO_PUBLIC_MP4"
                  ? "No Public MP4 Found"
                  : code === "ACCESS_DENIED"
                    ? "Access Restricted"
                    : "Video Resolution Failed",
            message:
              data?.message ||
              `Resolver returned HTTP ${resp.status}. No downloadable public MP4 video could be verified.`,
            url: data?.canonicalUrl || validation.normalizedUrl,
            canOpen: true,
            needsProvider: isAccessIssue,
          };
        }

        if (!isAllowedResolvedVideoUrl(data.videoUrl)) {
          return {
            type: "error",
            title: "Unsafe or Unsupported Stream",
            message:
              "The resolver did not return a verified public MP4 video URL (HLS/m3u8 and unsafe hosts are blocked).",
            url: data.canonicalUrl || validation.normalizedUrl,
            canOpen: true,
            needsProvider: false,
          };
        }

        const rawMime = String(data.mimeType || "video/mp4")
          .split(";")[0]
          .trim()
          .toLowerCase();
        if (!ALLOWED_VIDEO_MIMES.has(rawMime)) {
          return {
            type: "unavailable",
            title: "Unsupported Media Format",
            message: `This Pin returned "${rawMime || "unknown"}" instead of a downloadable MP4/WebM/MOV video.`,
            url: data.canonicalUrl || validation.normalizedUrl,
            canOpen: true,
            needsProvider: false,
          };
        }

        const safeExt =
          rawMime === "video/webm" ? "webm" : rawMime === "video/quicktime" ? "mov" : "mp4";
        const title = String(data.title || "Pinterest Video").trim() || "Pinterest Video";
        const fileName = sanitizeFileName(data.fileName || title, safeExt);
        const safeStreamUrl = isTrustedStreamUrl(data.streamUrl, state.resolverApiUrl)
          ? String(data.streamUrl)
          : null;
        const safeThumb =
          data.thumbnailUrl &&
          isSafeRenderUrl(data.thumbnailUrl) &&
          String(data.thumbnailUrl).startsWith("https://")
            ? String(data.thumbnailUrl)
            : null;
        const parsedSize = Number(data.fileSizeBytes || 0);

        return {
          type: "success",
          media: {
            sourceUrl: rawUrl.trim(),
            canonicalUrl:
              data.canonicalUrl && isSafeRenderUrl(data.canonicalUrl)
                ? String(data.canonicalUrl)
                : validation.normalizedUrl,
            mediaUrl: String(data.videoUrl),
            streamUrl: safeStreamUrl,
            previewUrl: safeThumb,
            title,
            fileName,
            mediaType: "VIDEO",
            mimeType: rawMime,
            fileSizeBytes: parsedSize > 0 ? parsedSize : null,
            qualityLabel: String(data.qualityLabel || "Public MP4"),
            note: "Verified public MP4 stream resolved via your configured Video Resolver API.",
          },
        };
      } catch {
        return {
          type: "error",
          title: "Resolver Endpoint Unreachable",
          message:
            "Could not reach your configured Video Resolver API endpoint. Verify the HTTPS URL, worker deployment, and CORS headers in Settings.",
          url: validation.normalizedUrl,
          canOpen: true,
          needsProvider: true,
        };
      }
    }

    return {
      type: "unavailable",
      title: validation.isShortLink
        ? "Short Link Needs Video Resolver"
        : "Browser Access Restricted (CORS)",
      message: validation.isShortLink
        ? "Browsers block expanding pin.it short links and reading Pinterest video HTML due to CORS, so the real MP4 URL cannot be extracted directly on GitHub Pages. Add your optional free Video Resolver API (backend/cloudflare-worker.js) in Settings, or paste a direct public v.pinimg.com .mp4 URL."
        : "Pinterest blocks web browsers from reading Pin pages and MP4 streams directly (CORS / sign-in). Add your optional free Video Resolver API (backend/cloudflare-worker.js) in Settings, or paste a direct public v.pinimg.com .mp4 URL.",
      url: validation.normalizedUrl,
      canOpen: true,
      needsProvider: true,
    };
  }

  async function downloadMedia(media) {
    if (!media || media.mediaType !== "VIDEO") {
      state.downloadState = {
        status: "error",
        message: "Video only: PinSave PWA does not download image files.",
      };
      renderHome();
      return;
    }

    if (state.downloadState.status === "downloading") {
      return;
    }

    if (!navigator.onLine) {
      state.downloadState = {
        status: "error",
        message: "You are offline. Connect to the internet to download this video.",
        openUrl: media.mediaUrl,
      };
      renderHome();
      showSnackbar("Connect to the internet to download new videos.");
      return;
    }

    const dup = await dbFindDuplicate(media.mediaUrl, media.sourceUrl);
    if (dup) {
      state.downloadState = {
        status: "duplicate",
        fileName: dup.fileName,
        message: `Duplicate prevented: "${dup.fileName}" is already recorded in History.`,
      };
      renderHome();
      showSnackbar(`Already in History: ${dup.fileName}`);
      return;
    }

    const fetchUrl =
      media.streamUrl && isTrustedStreamUrl(media.streamUrl, state.resolverApiUrl)
        ? media.streamUrl
        : media.mediaUrl;

    if (!isSafeRenderUrl(fetchUrl) || !fetchUrl.startsWith("https://")) {
      state.downloadState = {
        status: "error",
        message: "Blocked unsafe non-HTTPS video URL. No file was downloaded.",
      };
      renderHome();
      return;
    }

    const controller = new AbortController();
    state.downloadAbortController = controller;
    state.downloadState = {
      status: "downloading",
      fileName: media.fileName,
      progress: 0,
      downloadedBytes: 0,
      totalBytes: media.fileSizeBytes || 0,
      message: "Connecting to video stream…",
      openUrl: media.mediaUrl,
    };
    renderHome();

    try {
      const resp = await fetch(fetchUrl, {
        mode: "cors",
        signal: controller.signal,
      });

      if (!resp.ok) {
        let serverMessage = "";
        const errCt = (resp.headers.get("Content-Type") || "").toLowerCase();
        if (errCt.includes("application/json")) {
          const errJson = await resp.json().catch(() => null);
          serverMessage = errJson?.message || errJson?.error || "";
        }
        throw new Error(
          serverMessage || `Video host returned HTTP ${resp.status}. No file was saved.`
        );
      }

      const rawHeaderMime = (resp.headers.get("Content-Type") || "")
        .split(";")[0]
        .trim()
        .toLowerCase();
      const mediaPathExt = (() => {
        try {
          return extractExtension(new URL(media.mediaUrl).pathname);
        } catch {
          return "";
        }
      })();
      const isOctetVideo =
        rawHeaderMime === "application/octet-stream" && DIRECT_VIDEO_EXT.has(mediaPathExt);
      const resolvedMime = ALLOWED_VIDEO_MIMES.has(rawHeaderMime)
        ? rawHeaderMime
        : isOctetVideo
          ? videoMimeForExt(mediaPathExt)
          : "";

      if (!resolvedMime) {
        throw new Error(
          `Expected a video file (MP4/WebM/MOV), but received "${rawHeaderMime || "unknown"}". No file was saved.`
        );
      }

      const headerLength = Number(resp.headers.get("Content-Length") || 0);
      const expectedTotal =
        headerLength > 0 ? headerLength : Number(media.fileSizeBytes || 0) || 0;
      if (expectedTotal > MAX_VIDEO_BYTES) {
        throw new Error("Video exceeds the 150 MB browser safety limit. No file was saved.");
      }

      let chunks = [];
      let totalWritten = 0;

      if (resp.body && typeof resp.body.getReader === "function") {
        const reader = resp.body.getReader();
        let lastPaint = 0;
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          if (!value || value.byteLength === 0) continue;
          totalWritten += value.byteLength;
          if (totalWritten > MAX_VIDEO_BYTES) {
            await reader.cancel();
            throw new Error("Video exceeded the 150 MB safety limit. Download aborted.");
          }
          chunks.push(value);

          const now = Date.now();
          if (now - lastPaint >= 100) {
            lastPaint = now;
            const pct =
              expectedTotal > 0 ? Math.min(99, Math.round((totalWritten / expectedTotal) * 100)) : 0;
            state.downloadState = {
              status: "downloading",
              fileName: media.fileName,
              progress: pct,
              downloadedBytes: totalWritten,
              totalBytes: expectedTotal,
              message:
                expectedTotal > 0
                  ? `Downloading… ${pct}% (${formatBytes(totalWritten)} / ${formatBytes(expectedTotal)})`
                  : `Downloading… ${formatBytes(totalWritten)}`,
              openUrl: media.mediaUrl,
            };
            renderResultCard();
          }
        }
      } else {
        const fallbackBlob = await resp.blob();
        if (!fallbackBlob || fallbackBlob.size === 0) {
          throw new Error("Received an empty video file. No file was saved.");
        }
        if (fallbackBlob.size > MAX_VIDEO_BYTES) {
          throw new Error("Video exceeds the 150 MB browser safety limit. No file was saved.");
        }
        totalWritten = fallbackBlob.size;
        chunks = [fallbackBlob];
      }

      if (totalWritten === 0) {
        throw new Error("Received an empty video response (0 bytes). No file was saved.");
      }

      const blob = new Blob(chunks, { type: resolvedMime });
      const finalExt =
        resolvedMime === "video/webm" ? "webm" : resolvedMime === "video/quicktime" ? "mov" : "mp4";
      const finalFileName = sanitizeFileName(media.fileName.replace(/\.[^.]+$/, ""), finalExt);

      const objectUrl = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = objectUrl;
      link.download = finalFileName;
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(objectUrl), 15000);

      await dbInsert({
        sourceUrl: media.sourceUrl,
        mediaUrl: media.mediaUrl,
        fileName: finalFileName,
        title: media.title,
        mediaType: "VIDEO",
        mimeType: resolvedMime,
        qualityLabel: media.qualityLabel,
        fileSizeBytes: blob.size,
        downloadedAtMillis: Date.now(),
      });
      await refreshHistory();

      state.downloadState = {
        status: "success",
        fileName: finalFileName,
        downloadedBytes: blob.size,
        totalBytes: blob.size,
        message: `Saved "${finalFileName}" (${formatBytes(blob.size)}) to your browser Downloads folder.`,
      };
      showSnackbar(`Saved ${finalFileName}`);
    } catch (err) {
      if (err && err.name === "AbortError") {
        state.downloadState = {
          status: "warning",
          message: "Download cancelled before completion. No file was saved.",
          openUrl: media.mediaUrl,
        };
        showSnackbar("Download cancelled.");
      } else if (err instanceof TypeError) {
        state.downloadState = {
          status: "error",
          message:
            "Download blocked by host CORS or network restrictions. No file was saved. Configure your optional Video Resolver API in Settings or open the source video directly.",
          openUrl: media.mediaUrl,
        };
        showSnackbar("Download blocked by CORS. No file saved.");
      } else {
        state.downloadState = {
          status: "error",
          message:
            (err && err.message) || "Video download failed. No file was saved to Downloads.",
          openUrl: media.mediaUrl,
        };
        showSnackbar("Video download failed.");
      }
    } finally {
      state.downloadAbortController = null;
      renderHome();
    }
  }

  // -----------------------------
  // Rendering Functions
  // -----------------------------
  function navigate(route) {
    state.route = route;
    document.querySelectorAll(".page").forEach((sec) => {
      sec.classList.toggle("active", sec.id === `page-${route}`);
    });
    document.querySelectorAll("[data-route]").forEach((btn) => {
      const active = btn.dataset.route === route;
      btn.classList.toggle("active", active);
      if (active) btn.setAttribute("aria-current", "page");
      else btn.removeAttribute("aria-current");
    });
    window.location.hash = route;
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  function renderHome() {
    const input = $("url-input");
    if (input.value !== state.urlInput) input.value = state.urlInput;

    $("clear-icon-btn").classList.toggle("hidden", state.urlInput.length === 0);
    $("clear-btn").disabled = state.urlInput.length === 0 && !state.resolutionResult;
    $("preview-btn").disabled = !state.urlInput.trim() || state.isResolving;

    const cat = inferCategory(state.urlInput) || (state.resolutionResult?.media?.mediaType ?? null);
    $("cat-image").classList.toggle("active-image", cat === "IMAGE");
    $("cat-video").classList.toggle("active-video", cat === "VIDEO");

    $("shared-link-banner").classList.toggle("hidden", !state.detectedFromShare);

    const queueWrap = $("shared-queue-wrap");
    const queueEl = $("shared-queue");
    queueEl.textContent = "";
    if (state.sharedQueue.length > 1) {
      queueWrap.classList.remove("hidden");
      $("shared-queue-label").textContent = `Shared links (${state.sharedQueue.length})`;
      state.sharedQueue.forEach((url) => {
        const shortLabel = url.replace(/^https?:\/\/(www\.)?/, "").slice(0, 26);
        const chip = el("div", {
          className: `queue-chip${url === state.urlInput ? " selected" : ""}`,
        });
        chip.appendChild(
          el("button", {
            type: "button",
            text: shortLabel,
            onClick: () => {
              state.urlInput = url;
              state.detectedFromShare = true;
              handleResolve(false);
            },
          })
        );
        chip.appendChild(
          el("button", {
            type: "button",
            "aria-label": "Remove shared link",
            text: "✕",
            onClick: () => {
              state.sharedQueue = state.sharedQueue.filter((u) => u !== url);
              if (state.sharedQueue.length === 0) state.detectedFromShare = false;
              renderHome();
            },
          })
        );
        queueEl.appendChild(chip);
      });
    } else {
      queueWrap.classList.add("hidden");
    }

    const isDownloading = state.downloadState.status === "downloading";
    const actionBtn = $("primary-action-btn");
    actionBtn.disabled = state.isResolving || isDownloading;
    $("primary-action-label").textContent = state.isResolving
      ? "Resolving Link…"
      : isDownloading
        ? state.downloadState.totalBytes > 0
          ? `Downloading ${state.downloadState.progress || 0}%…`
          : "Downloading Video…"
        : state.resolutionResult?.type === "success"
          ? "Download Video"
          : "Download";

    renderResultCard();
  }

  function renderResultCard() {
    const container = $("result-container");
    container.textContent = "";
    const res = state.resolutionResult;
    if (!res) return;

    if (res.type === "success") {
      const m = res.media;
      const ds = state.downloadState || { status: "idle" };
      const isDownloading = ds.status === "downloading";

      const mediaBox = el("div", { className: "preview-media-box" });
      if (m.previewUrl) {
        mediaBox.appendChild(el("img", { src: m.previewUrl, alt: m.title, loading: "lazy" }));
      } else {
        mediaBox.appendChild(
          el("span", {
            className: "body-small",
            text: "Public MP4 video ready",
          })
        );
      }
      mediaBox.appendChild(el("span", { className: "preview-badge-tl", text: "VIDEO" }));
      mediaBox.appendChild(el("span", { className: "preview-badge-tr", text: m.qualityLabel }));

      const sizeLine = m.fileSizeBytes ? ` · ${formatBytes(m.fileSizeBytes)}` : "";
      let statusBlock = null;

      if (isDownloading) {
        const hasTotal = ds.totalBytes > 0;
        const pct = hasTotal ? Math.min(100, Math.max(0, ds.progress || 0)) : 0;
        statusBlock = el("div", { className: "progress-wrap", role: "status" }, [
          el("div", { className: "progress-meta" }, [
            el("span", {
              text: hasTotal
                ? `${formatBytes(ds.downloadedBytes || 0)} / ${formatBytes(ds.totalBytes)}`
                : formatBytes(ds.downloadedBytes || 0),
            }),
            el("span", { text: hasTotal ? `${pct}%` : "Streaming…" }),
          ]),
          el("div", { className: "progress-track" }, [
            el("div", {
              className: `progress-fill${hasTotal ? "" : " indeterminate"}`,
              style: hasTotal ? `width:${pct}%;` : undefined,
            }),
          ]),
        ]);
      } else if (ds.status === "success") {
        statusBlock = el("div", { className: "status-box success", role: "status" }, [
          el("strong", { text: "Download Complete" }),
          el("span", { text: ds.message }),
        ]);
      } else if (ds.status === "duplicate" || ds.status === "warning") {
        statusBlock = el("div", { className: "status-box warning", role: "status" }, [
          el("strong", {
            text: ds.status === "duplicate" ? "Already Saved" : "Download Cancelled",
          }),
          el("span", { text: ds.message }),
        ]);
      } else if (ds.status === "error") {
        statusBlock = el("div", { className: "status-box error", role: "alert" }, [
          el("strong", { text: "Download Failed" }),
          el("span", { text: ds.message }),
          ds.openUrl && isSafeRenderUrl(ds.openUrl)
            ? el("div", { className: "btn-row", style: "margin-top:4px;" }, [
                el("a", {
                  className: "btn btn-outlined flex-1",
                  href: ds.openUrl,
                  target: "_blank",
                  rel: "noopener noreferrer",
                  text: "Open Video URL",
                }),
                el("button", {
                  type: "button",
                  className: "btn btn-outlined",
                  text: "Settings",
                  onClick: () => navigate("settings"),
                }),
              ])
            : null,
        ]);
      }

      const body = el("div", { className: "preview-body" }, [
        el("h3", { className: "card-title", text: m.title }),
        el("div", {
          className: "mono",
          style: "color:var(--text-secondary);",
          text: `${m.fileName}${sizeLine}`,
        }),
        m.note ? el("div", { className: "preview-note", text: m.note }) : null,
        statusBlock,
        el("div", { className: "btn-row" }, [
          isDownloading
            ? el("button", {
                type: "button",
                className: "btn btn-outlined btn-danger flex-1",
                text: "Cancel Download",
                onClick: cancelActiveDownload,
              })
            : el("button", {
                type: "button",
                className: "btn btn-primary flex-1",
                text: ds.status === "error" ? "Retry Video Download" : "Save Video MP4",
                onClick: () => downloadMedia(m),
              }),
          el("a", {
            className: "btn btn-outlined",
            href: m.canonicalUrl,
            target: "_blank",
            rel: "noopener noreferrer",
            text: "Open",
          }),
        ]),
      ]);

      container.appendChild(el("div", { className: "card preview-card" }, [mediaBox, body]));
      return;
    }

    const isWarning = res.type === "unavailable";
    const card = el(
      "div",
      {
        className: "card",
        style: isWarning
          ? "background:var(--warning-bg);border-color:rgba(158,90,7,0.35);"
          : "background:var(--error-bg);border-color:rgba(180,35,24,0.35);",
      },
      [
        el("h3", {
          className: "card-title",
          style: isWarning ? "color:var(--warning);" : "color:var(--error);",
          text: res.title,
        }),
        el("p", { className: "body-text", style: "color:var(--text-primary);", text: res.message }),
        el("div", { className: "btn-row", style: "flex-wrap:wrap;" }, [
          res.canOpen && res.url && isSafeRenderUrl(res.url)
            ? el("a", {
                className: "btn btn-primary flex-1",
                href: res.url,
                target: "_blank",
                rel: "noopener noreferrer",
                text: "Open Pinterest",
              })
            : null,
          res.url
            ? el("button", {
                type: "button",
                className: "btn btn-outlined",
                text: "Copy",
                onClick: () => copyText(res.url),
              })
            : null,
          res.needsProvider
            ? el("button", {
                type: "button",
                className: "btn btn-outlined",
                text: "Resolver Setup",
                onClick: () => navigate("settings"),
              })
            : null,
          el("button", {
            type: "button",
            className: "btn btn-outlined",
            text: "Retry",
            onClick: () => handleResolve(false),
          }),
        ]),
      ]
    );
    container.appendChild(card);
  }

  function renderHistory() {
    const all = state.history;
    const imgCount = all.filter((r) => r.mediaType === "IMAGE").length;
    const vidCount = all.filter((r) => r.mediaType === "VIDEO").length;

    $("filter-all").textContent = `All (${all.length})`;
    $("filter-images").textContent = `Images (${imgCount})`;
    $("filter-videos").textContent = `Videos (${vidCount})`;

    document.querySelectorAll(".filter-chip").forEach((chip) => {
      chip.classList.toggle("selected", chip.dataset.filter === state.filter);
    });

    const summaryCard = $("saved-summary-card");
    if (all.length > 0) {
      summaryCard.classList.remove("hidden");
      $("saved-summary-text").textContent = `${imgCount} images · ${vidCount} videos saved locally`;
    } else {
      summaryCard.classList.add("hidden");
    }

    $("settings-history-count").textContent =
      all.length === 0
        ? "Your local download history is empty."
        : `${all.length} saved entries stored locally on this device.`;
    $("clear-history-btn").disabled = all.length === 0;

    const list = $("history-list");
    list.textContent = "";
    const filtered =
      state.filter === "ALL" ? all : all.filter((r) => r.mediaType === state.filter);

    if (filtered.length === 0) {
      const msg =
        state.filter === "IMAGE"
          ? "No saved images yet"
          : state.filter === "VIDEO"
            ? "No saved videos yet"
            : "No downloads yet";
      list.appendChild(
        el("div", { className: "card empty-state" }, [
          el("div", { className: "empty-icon", text: "↺" }),
          el("h3", { className: "card-title", text: msg }),
          el("p", {
            className: "body-text",
            text: "Share a Pinterest link to PinSave or paste a public media URL on Home to save it here.",
          }),
        ])
      );
      return;
    }

    filtered.forEach((rec) => {
      const isVideo = rec.mediaType === "VIDEO";
      const thumb = el("div", { className: `history-thumb${isVideo ? " video" : ""}` });
      if (!isVideo && isSafeRenderUrl(rec.mediaUrl)) {
        thumb.appendChild(el("img", { src: rec.mediaUrl, alt: rec.fileName, loading: "lazy" }));
      } else {
        thumb.appendChild(el("span", { text: isVideo ? "▶" : "IMG" }));
      }

      const card = el("div", { className: "card history-card" }, [
        el("div", { className: "history-top" }, [
          thumb,
          el("div", { className: "history-meta" }, [
            el("div", { style: "display:flex;align-items:center;gap:6px;" }, [
              el("span", {
                className: `history-tag${isVideo ? " video" : ""}`,
                text: isVideo ? "VIDEO" : "IMAGE",
              }),
              el("span", { className: "mono", text: formatBytes(rec.fileSizeBytes || 0) }),
            ]),
            el("p", { className: "history-name", text: rec.fileName }),
            el("span", { className: "body-small", text: formatDate(rec.downloadedAtMillis) }),
          ]),
        ]),
        el("div", { className: "history-actions" }, [
          el("a", {
            className: "btn btn-text",
            href: rec.mediaUrl,
            target: "_blank",
            rel: "noopener noreferrer",
            text: "Open",
          }),
          el("button", {
            type: "button",
            className: "btn btn-text",
            text: "Share",
            onClick: () => shareRecord(rec),
          }),
          el("button", {
            type: "button",
            className: "btn btn-text btn-danger",
            text: "Delete",
            onClick: () =>
              openDialog(
                "Remove from history?",
                `"${rec.fileName}" will be removed from PinSave history. Any downloaded file in your Downloads folder stays on your device.`,
                async () => {
                  await dbDelete(rec.id);
                  await refreshHistory();
                  showSnackbar("Removed from history.");
                }
              ),
          }),
        ]),
      ]);
      list.appendChild(card);
    });
  }

  // -----------------------------
  // Actions & Helpers
  // -----------------------------
  async function handleResolve(downloadAfter) {
    const raw = state.urlInput.trim();
    cancelActiveDownload();
    state.downloadState = { status: "idle" };
    if (!raw) {
      state.resolutionResult = {
        type: "error",
        title: "URL Required",
        message: "Paste a Pinterest video link or share directly from the Pinterest app.",
        url: "",
        canOpen: false,
      };
      renderHome();
      return;
    }

    state.isResolving = true;
    renderHome();
    const res = await resolveUrl(raw);
    state.isResolving = false;
    state.resolutionResult = res;
    renderHome();

    if (downloadAfter && res.type === "success") {
      await downloadMedia(res.media);
    }
  }

  async function refreshHistory() {
    state.history = await dbGetAll();
    renderHistory();
  }

  async function copyText(text) {
    try {
      await navigator.clipboard.writeText(text);
      showSnackbar("Link copied to clipboard.");
    } catch {
      showSnackbar("Could not access clipboard.");
    }
  }

  async function shareRecord(rec) {
    if (navigator.share) {
      try {
        await navigator.share({ title: rec.title, url: rec.sourceUrl || rec.mediaUrl });
        return;
      } catch {
        // User cancelled or unsupported
      }
    }
    copyText(rec.sourceUrl || rec.mediaUrl);
  }

  function showSnackbar(message) {
    const bar = $("snackbar");
    bar.textContent = message;
    bar.classList.remove("hidden");
    clearTimeout(snackbarTimer);
    snackbarTimer = setTimeout(() => bar.classList.add("hidden"), 3200);
  }

  function openDialog(title, message, onConfirm) {
    $("dialog-title").textContent = title;
    $("dialog-message").textContent = message;
    dialogConfirmAction = onConfirm;
    $("confirm-dialog").classList.remove("hidden");
  }

  function closeDialog() {
    $("confirm-dialog").classList.add("hidden");
    dialogConfirmAction = null;
  }

  function formatBytes(bytes) {
    if (bytes >= 1048576) return `${(bytes / 1048576).toFixed(1)} MB`;
    if (bytes >= 1024) return `${Math.round(bytes / 1024)} KB`;
    return `${bytes} B`;
  }

  function formatDate(ms) {
    if (!ms) return "";
    return new Date(ms).toLocaleString(undefined, {
      month: "short",
      day: "numeric",
      year: "numeric",
      hour: "numeric",
      minute: "2-digit",
    });
  }

  function updateOnlineBanner() {
    $("offline-banner").classList.toggle("hidden", navigator.onLine);
  }

  function ingestShareTargetParams() {
    const params = new URLSearchParams(window.location.search);
    const combined = [params.get("url"), params.get("text"), params.get("title")]
      .filter(Boolean)
      .join("\n");
    const urls = extractUrls(combined);
    if (urls.length > 0) {
      state.urlInput = urls[0];
      state.sharedQueue = urls.slice(0, 12);
      state.detectedFromShare = true;
      navigate("home");
      handleResolve(false);
    }
  }

  // -----------------------------
  // Service Worker & Install Flow
  // -----------------------------
  function initServiceWorker() {
    if (!("serviceWorker" in navigator)) return;
    const hadController = Boolean(navigator.serviceWorker.controller);
    let refreshing = false;

    window.addEventListener("load", () => {
      navigator.serviceWorker
        .register("./sw.js", { scope: "./" })
        .then((reg) => {
          reg.addEventListener("updatefound", () => {
            const newWorker = reg.installing;
            if (!newWorker) return;
            newWorker.addEventListener("statechange", () => {
              if (newWorker.state === "installed" && navigator.serviceWorker.controller) {
                state.waitingWorker = newWorker;
                $("update-banner").classList.remove("hidden");
              }
            });
          });
        })
        .catch(() => {
          // Ignore registration errors on file:// previews
        });
    });

    navigator.serviceWorker.addEventListener("controllerchange", () => {
      if (!hadController || refreshing) return;
      refreshing = true;
      window.location.reload();
    });
  }

  function initInstallPrompt() {
    const isStandalone =
      window.matchMedia("(display-mode: standalone)").matches || window.navigator.standalone === true;
    if (isStandalone) return;

    window.addEventListener("beforeinstallprompt", (event) => {
      event.preventDefault();
      state.deferredInstallPrompt = event;
      $("install-banner").classList.remove("hidden");
    });

    window.addEventListener("appinstalled", () => {
      state.deferredInstallPrompt = null;
      $("install-banner").classList.add("hidden");
      showSnackbar("PinSave installed successfully.");
    });
  }

  // -----------------------------
  // Event Wiring
  // -----------------------------
  function bindEvents() {
    document.querySelectorAll("[data-route]").forEach((btn) => {
      btn.addEventListener("click", () => navigate(btn.dataset.route));
    });

    $("saved-summary-card").addEventListener("click", () => navigate("history"));
    $("saved-summary-card").addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") navigate("history");
    });

    $("url-input").addEventListener("input", (e) => {
      cancelActiveDownload();
      state.urlInput = e.target.value;
      state.detectedFromShare = false;
      state.resolutionResult = null;
      state.downloadState = { status: "idle" };
      renderHome();
    });

    $("url-input").addEventListener("keydown", (e) => {
      if (e.key === "Enter") {
        e.preventDefault();
        handleResolve(false);
      }
    });

    const clearAll = () => {
      cancelActiveDownload();
      state.urlInput = "";
      state.detectedFromShare = false;
      state.resolutionResult = null;
      state.downloadState = { status: "idle" };
      renderHome();
    };
    $("clear-icon-btn").addEventListener("click", clearAll);
    $("clear-btn").addEventListener("click", clearAll);

    $("paste-btn").addEventListener("click", async () => {
      try {
        const text = await navigator.clipboard.readText();
        const urls = extractUrls(text);
        const chosen = urls[0] || (text || "").trim();
        if (!chosen) {
          showSnackbar("Clipboard is empty.");
          return;
        }
        state.urlInput = chosen;
        if (urls.length > 1) state.sharedQueue = urls.slice(0, 12);
        state.detectedFromShare = false;
        handleResolve(false);
      } catch {
        showSnackbar("Paste directly into the link field above.");
        $("url-input").focus();
      }
    });

    $("preview-btn").addEventListener("click", () => handleResolve(false));
    $("primary-action-btn").addEventListener("click", () => {
      if (state.resolutionResult?.type === "success") {
        downloadMedia(state.resolutionResult.media);
      } else {
        handleResolve(true);
      }
    });

    document.querySelectorAll(".filter-chip").forEach((chip) => {
      chip.addEventListener("click", () => {
        state.filter = chip.dataset.filter;
        renderHistory();
      });
    });

    document.querySelectorAll("[data-theme-choice]").forEach((btn) => {
      btn.addEventListener("click", () => applyTheme(btn.dataset.themeChoice));
    });

    const saveResolverBtn = $("save-resolver-btn");
    const clearResolverBtn = $("clear-resolver-btn");
    const resolverInput = $("resolver-api-input");
    if (saveResolverBtn && resolverInput) {
      saveResolverBtn.addEventListener("click", () => saveResolverApiUrl(resolverInput.value));
      resolverInput.addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
          e.preventDefault();
          saveResolverApiUrl(resolverInput.value);
        }
      });
    }
    if (clearResolverBtn && resolverInput) {
      clearResolverBtn.addEventListener("click", () => {
        resolverInput.value = "";
        saveResolverApiUrl("");
      });
    }

    $("clear-history-btn").addEventListener("click", () => {
      openDialog(
        "Clear download history?",
        `All ${state.history.length} history entries will be cleared from PinSave. Your downloaded files will not be deleted.`,
        async () => {
          await dbClear();
          await refreshHistory();
          showSnackbar("Download history cleared.");
        }
      );
    });

    $("dialog-cancel").addEventListener("click", closeDialog);
    $("dialog-confirm").addEventListener("click", async () => {
      const action = dialogConfirmAction;
      closeDialog();
      if (action) await action();
    });

    $("install-app-btn").addEventListener("click", async () => {
      if (!state.deferredInstallPrompt) return;
      state.deferredInstallPrompt.prompt();
      const choice = await state.deferredInstallPrompt.userChoice;
      if (choice.outcome === "accepted") {
        $("install-banner").classList.add("hidden");
      }
      state.deferredInstallPrompt = null;
    });

    $("dismiss-install-btn").addEventListener("click", () => {
      $("install-banner").classList.add("hidden");
    });

    $("reload-update-btn").addEventListener("click", () => {
      if (state.waitingWorker) {
        state.waitingWorker.postMessage({ type: "SKIP_WAITING" });
      } else {
        window.location.reload();
      }
    });

    window.addEventListener("online", updateOnlineBanner);
    window.addEventListener("offline", updateOnlineBanner);

    if (window.matchMedia) {
      window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => {
        if (state.themeMode === "SYSTEM") applyTheme("SYSTEM");
      });
    }
  }

  // -----------------------------
  // Boot
  // -----------------------------
  applyTheme(state.themeMode);
  bindEvents();
  renderSettingsResolver();
  updateOnlineBanner();
  initServiceWorker();
  initInstallPrompt();
  refreshHistory();

  const initialHash = window.location.hash.replace("#", "");
  if (initialHash === "history" || initialHash === "settings") {
    navigate(initialHash);
  }
  ingestShareTargetParams();
  renderHome();
})();
