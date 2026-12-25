# PinSave Optional Authorized Video Resolver Backend (Free Tier)

Because web browsers block JavaScript from reading `pin.it` redirects, Pinterest HTML pages, and cross-origin MP4 streams (**CORS**), a static GitHub Pages PWA cannot directly extract MP4 URLs from `pin.it/...` links on its own.

This optional **Cloudflare Worker** (free tier: 100,000 requests/day) enables legitimate public video resolution and MP4 downloads for the PinSave PWA without any API keys, database, or paid server.

## Deploy in 2 Minutes (Free)

1. Sign in to [Cloudflare Workers](https://workers.cloudflare.com/) (free plan).
2. Click **Create Worker**.
3. Replace the starter code with the contents of `backend/cloudflare-worker.js`.
4. Click **Deploy** and copy your worker URL (e.g., `https://pinsave-resolver.<your-name>.workers.dev`).
5. Open **PinSave PWA → Settings → Video Resolver API**, paste your Worker URL, and tap **Save**.

## Security Guarantees

- Only allows HTTPS `pin.it`, `pinterest.*`, and `*.pinimg.com` domains.
- Rejects localhost, raw IP addresses, non-standard ports, and credentials in URLs.
- Validates every redirect hop manually (max 5 hops).
- Never bypasses login walls, private boards, or DRM.
- Streams only verified `video/mp4`, `video/webm`, or `video/quicktime` responses up to 150 MB with `Content-Disposition: attachment` so Android Chrome saves straight into **Downloads**.
