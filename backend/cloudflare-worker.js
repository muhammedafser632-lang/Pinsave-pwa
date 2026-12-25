/**
 * PinSave Optional Free Authorized Video Resolver Backend (Cloudflare Worker)
 *
 * Endpoints:
 *   GET /api/resolve?url=<encoded pinterest.com or pin.it URL>
 *     Safely resolves pin.it redirects (allowlisted HTTPS hops only) and inspects
 *     unauthenticated public Open Graph video metadata (never bypasses login or DRM).
 *
 *   GET /api/download?url=<encoded v*.pinimg.com MP4 URL>&filename=<safe name>
 *     Streams verified public video bytes with Content-Disposition: attachment and
 *     CORS headers so Android Chrome/PWA saves directly into the Downloads folder.
 *
 * Security rules:
 * - Zero API keys or secrets required
 * - Strict HTTPS-only, host allowlist (pin.it, pinterest.*, *.pinimg.com)
 * - Blocks raw IP literals, localhost, private/link-local hosts, credentials in URLs
 * - Manual redirect validation (max 5 hops)
 * - Strict video MIME allowlist and 150 MB size limit
 */

const MAX_REDIRECTS = 5;
const MAX_HTML_BYTES = 2 * 1024 * 1024;
const MAX_VIDEO_BYTES = 150 * 1024 * 1024;

const PINTEREST_SHORT_HOSTS = new Set(["pin.it", "www.pin.it"]);
const PINTEREST_HOST_RE =
  /^(?:[a-z0-9-]+\.)?pinterest\.(?:com|co\.uk|ca|de|fr|in|jp|es|it|nl|se|dk|no|fi|pl|pt|at|ch|be|ie|nz|ru|cl|ph|co\.kr|com\.au|com\.br|com\.mx|com\.ar|com\.co|com\.pe|com\.tw|com\.hk)$/i;
const PINIMG_HOST_RE = /^(?:[a-z0-9-]+\.)?pinimg\.com$/i;
const ALLOWED_VIDEO_MIMES = new Set(["video/mp4", "video/webm", "video/quicktime"]);

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Range",
  "Access-Control-Expose-Headers": "Content-Length, Content-Type, Content-Disposition",
};

export default {
  async fetch(request) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    if (request.method !== "GET" && request.method !== "HEAD") {
      return jsonResponse({ error: "Method not allowed" }, 405);
    }

    const reqUrl = new URL(request.url);
    if (reqUrl.pathname === "/health") {
      return jsonResponse({ ok: true, service: "pinsave-video-resolver" }, 200);
    }

    if (reqUrl.pathname === "/api/resolve") {
      const target = reqUrl.searchParams.get("url") || "";
      return handleResolve(target, reqUrl.origin);
    }

    if (reqUrl.pathname === "/api/download") {
      const mediaUrl = reqUrl.searchParams.get("url") || "";
      const filename = reqUrl.searchParams.get("filename") || "PinSave_video.mp4";
      return handleDownload(mediaUrl, filename, request.method === "HEAD");
    }

    return jsonResponse({ error: "Not found" }, 404);
  },
};

function isUnsafeHost(hostname) {
  const h = hostname.toLowerCase().replace(/^\[|\]$|\.+$/g, "");
  if (
    h === "localhost" ||
    h === "localhost.localdomain" ||
    h === "metadata.google.internal" ||
    h.endsWith(".local") ||
    h.endsWith(".internal")
  ) {
    return true;
  }
  if (h.includes(":")) return true;
  if (/^\d{1,3}(?:\.\d{1,3}){3}$/.test(h)) return true;
  if (/^0x[0-9a-f]+$/i.test(h) || /^\d+$/.test(h)) return true;
  return false;
}

function parseSafeUrl(raw, mode) {
  let u;
  try {
    u = new URL((raw || "").trim());
  } catch {
    return null;
  }
  if (u.protocol !== "https:" && u.protocol !== "http:") return null;
  if (u.username || u.password) return null;
  if (u.port && u.port !== "443" && u.port !== "80") return null;

  const host = u.hostname.toLowerCase().replace(/\.+$/, "");
  if (!host || isUnsafeHost(host)) return null;
  u.protocol = "https:";

  if (mode === "pinterest") {
    if (PINTEREST_SHORT_HOSTS.has(host) || PINTEREST_HOST_RE.test(host)) return u;
    return null;
  }
  if (mode === "video") {
    if (PINIMG_HOST_RE.test(host)) return u;
    return null;
  }
  if (PINTEREST_SHORT_HOSTS.has(host) || PINTEREST_HOST_RE.test(host) || PINIMG_HOST_RE.test(host)) {
    return u;
  }
  return null;
}

function sanitizeFileName(raw) {
  const base = String(raw || "PinSave_video")
    .replace(/\.[^.]+$/, "")
    .replace(/[^A-Za-z0-9_-]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .slice(0, 48);
  const name = base || "video";
  return `${/^pinsave/i.test(name) ? name : `PinSave_${name}`}.mp4`;
}

function decodeHtml(str) {
  return str
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/\\u002F/g, "/")
    .replace(/\\\//g, "/");
}

async function followSafeRedirects(startUrl) {
  let current = startUrl;
  for (let i = 0; i < MAX_REDIRECTS; i++) {
    const resp = await fetch(current, {
      method: "GET",
      redirect: "manual",
      headers: {
        "User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 PinSaveResolver/1.0",
        Accept: "text/html,application/xhtml+xml",
      },
    });
    if (resp.status >= 300 && resp.status < 400) {
      const loc = resp.headers.get("Location");
      if (!loc) return { url: current, response: null };
      const next = new URL(loc, current).toString();
      const safe = parseSafeUrl(next, "pinterest");
      if (!safe) {
        if (loc.toLowerCase().includes("login")) {
          return { url: current, response: null, loginRequired: true };
        }
        throw new Error("Blocked unsafe redirect target.");
      }
      current = safe.toString();
      continue;
    }
    return { url: current, response: resp };
  }
  return { url: current, response: null };
}

async function readBoundedText(response, maxBytes) {
  const reader = response.body?.getReader();
  if (!reader) return "";
  const decoder = new TextDecoder("utf-8");
  let total = 0;
  let out = "";
  while (total < maxBytes) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    out += decoder.decode(value, { stream: true });
    if (total >= maxBytes) {
      await reader.cancel();
      break;
    }
  }
  return out;
}

function extractPublicVideoMetadata(html) {
  const ogVideoSecure = html.match(
    /<meta[^>]+(?:property|name)=["']og:video:secure_url["'][^>]+content=["']([^"']+)["']/i
  )?.[1];
  const ogVideo = html.match(
    /<meta[^>]+(?:property|name)=["']og:video(?::url)?["'][^>]+content=["']([^"']+)["']/i
  )?.[1];
  const jsonContentUrl = html.match(
    /["']contentUrl["']\s*:\s*["'](https:\\?\/\\?\/v\d*\.pinimg\.com\\?\/videos\\?\/[^"']+\.mp4[^"']*)["']/i
  )?.[1];
  const directMp4 = html.match(
    /https:\/\/v\d*\.pinimg\.com\/videos\/[^"'\\\s<>]+\.mp4(?:\?[^"'\\\s<>]*)?/i
  )?.[0];
  const ogImage = html.match(
    /<meta[^>]+(?:property|name)=["'](?:og:image:secure_url|og:image|twitter:image)["'][^>]+content=["']([^"']+)["']/i
  )?.[1];
  const ogTitle = html.match(
    /<meta[^>]+(?:property|name)=["'](?:og:title|twitter:title)["'][^>]+content=["']([^"']+)["']/i
  )?.[1];

  const candidateVideo = [ogVideoSecure, ogVideo, jsonContentUrl, directMp4]
    .filter(Boolean)
    .map((v) => decodeHtml(v.trim()))
    .find((v) => !v.toLowerCase().includes(".m3u8") && parseSafeUrl(v, "video"));

  const cleanImage = ogImage ? decodeHtml(ogImage.trim()) : null;
  const safeThumb = cleanImage && parseSafeUrl(cleanImage, "video") ? cleanImage : null;
  const title = ogTitle ? decodeHtml(ogTitle.trim()) : "Pinterest Video";
  const loginRequired =
    !candidateVideo &&
    (html.includes("login-required") || /log in to pinterest/i.test(html));

  return { videoUrl: candidateVideo || null, thumbnailUrl: safeThumb, title, loginRequired };
}

async function handleResolve(rawUrl, origin) {
  const safeInput = parseSafeUrl(rawUrl, "pinterest");
  if (!safeInput) {
    return jsonResponse(
      { ok: false, code: "INVALID_URL", message: "Provide a valid https://pin.it or pinterest.com URL." },
      400
    );
  }

  try {
    const hop = await followSafeRedirects(safeInput.toString());
    if (hop.loginRequired) {
      return jsonResponse(
        {
          ok: false,
          code: "LOGIN_REQUIRED",
          canonicalUrl: hop.url,
          message: "Pinterest requires sign-in for this Pin. PinSave never bypasses login walls.",
        },
        403
      );
    }

    const resp =
      hop.response ||
      (await fetch(hop.url, {
        headers: {
          "User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 PinSaveResolver/1.0",
          Accept: "text/html,application/xhtml+xml",
        },
      }));

    if (resp.status === 401 || resp.status === 403) {
      return jsonResponse(
        {
          ok: false,
          code: "ACCESS_DENIED",
          canonicalUrl: hop.url,
          message: `Pinterest denied public access (HTTP ${resp.status}).`,
        },
        403
      );
    }
    if (!resp.ok) {
      return jsonResponse(
        {
          ok: false,
          code: "UPSTREAM_ERROR",
          canonicalUrl: hop.url,
          message: `Pinterest returned HTTP ${resp.status}.`,
        },
        502
      );
    }

    const html = await readBoundedText(resp, MAX_HTML_BYTES);
    const meta = extractPublicVideoMetadata(html);
    if (!meta.videoUrl) {
      return jsonResponse(
        {
          ok: false,
          code: meta.loginRequired ? "LOGIN_REQUIRED" : "NO_PUBLIC_MP4",
          canonicalUrl: hop.url,
          message: meta.loginRequired
            ? "Pinterest requires sign-in to access this Pin's video."
            : "No public MP4 video stream was found on this Pin (it may be an image, private Pin, or HLS-only stream).",
        },
        404
      );
    }

    const headResp = await fetch(meta.videoUrl, { method: "HEAD" }).catch(() => null);
    const contentType = (headResp?.headers.get("Content-Type") || "video/mp4")
      .split(";")[0]
      .trim()
      .toLowerCase();
    const contentLength = Number(headResp?.headers.get("Content-Length") || 0) || null;
    const safeMime = ALLOWED_VIDEO_MIMES.has(contentType) ? contentType : "video/mp4";
    const fileName = sanitizeFileName(meta.title);

    return jsonResponse(
      {
        ok: true,
        canonicalUrl: hop.url,
        title: meta.title,
        fileName,
        videoUrl: meta.videoUrl,
        thumbnailUrl: meta.thumbnailUrl,
        mimeType: safeMime,
        fileSizeBytes: contentLength,
        qualityLabel: meta.videoUrl.includes("/720p/")
          ? "HD 720p MP4"
          : meta.videoUrl.includes("/1080p/")
            ? "Full HD 1080p MP4"
            : "Public MP4",
        streamUrl: `${origin}/api/download?url=${encodeURIComponent(meta.videoUrl)}&filename=${encodeURIComponent(fileName)}`,
      },
      200
    );
  } catch (err) {
    return jsonResponse(
      {
        ok: false,
        code: "RESOLVE_FAILED",
        message: err instanceof Error ? err.message : "Failed to resolve Pinterest URL.",
      },
      502
    );
  }
}

async function handleDownload(rawMediaUrl, rawFilename, isHead) {
  const safeVideo = parseSafeUrl(rawMediaUrl, "video");
  if (!safeVideo) {
    return jsonResponse({ ok: false, message: "Only verified public pinimg.com video URLs are allowed." }, 400);
  }

  const upstream = await fetch(safeVideo.toString(), {
    method: isHead ? "HEAD" : "GET",
    redirect: "error",
  });
  if (!upstream.ok) {
    return jsonResponse({ ok: false, message: `Video host returned HTTP ${upstream.status}.` }, upstream.status);
  }

  const rawMime = (upstream.headers.get("Content-Type") || "").split(";")[0].trim().toLowerCase();
  if (!ALLOWED_VIDEO_MIMES.has(rawMime)) {
    return jsonResponse({ ok: false, message: `Unsupported content type: ${rawMime || "unknown"}.` }, 415);
  }

  const length = Number(upstream.headers.get("Content-Length") || 0);
  if (length > MAX_VIDEO_BYTES) {
    return jsonResponse({ ok: false, message: "Video exceeds the 150 MB safety limit." }, 413);
  }

  const fileName = sanitizeFileName(rawFilename);
  const headers = new Headers(CORS_HEADERS);
  headers.set("Content-Type", rawMime);
  headers.set("Content-Disposition", `attachment; filename="${fileName}"`);
  headers.set("X-Content-Type-Options", "nosniff");
  if (length > 0) headers.set("Content-Length", String(length));

  return new Response(isHead ? null : upstream.body, { status: 200, headers });
}

function jsonResponse(body, status) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
    },
  });
}
