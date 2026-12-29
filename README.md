# YouTube Withheld Patch

A Morphe patch bundle for YouTube with a single patch:
**Bypass country withheld restrictions**.

Channels and videos withheld in your country are decided by the country your
API requests come from. This patch routes YouTube's Innertube API requests
(`youtubei.googleapis.com`) through a relay **you** deploy yourself, so the
API answers from the relay's country and withheld channels and videos open.
Video streaming and images stay direct — no video traffic passes through the
relay, and no VPN is involved.

<!-- PATCHES_START -->
> **[v1.0.0-dev.1](https://github.com/richomeless/youtube-withheld-patch/releases/tag/v1.0.0-dev.1)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`dev`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**1 patch** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**YouTube**](PATCHES.md#youtube-comgoogleandroidyoutube) | 1 | `experimental 21.50.524`, `21.35.448` | [`com.google.android.youtube`](https://play.google.com/store/apps/details?id=com.google.android.youtube) |
<!-- PATCHES_END -->

## Privacy

No relay URL is bundled, and the option is empty by default. Routing your
traffic through someone else's server would hand them your requests, so every
user creates their own relay and keeps its URL private. Note the relay itself
can see the API traffic it forwards, including your signed-in session headers,
so only ever use a relay you control.

## Setup

1. Create your relay. A free Cloudflare Worker is enough:
   - Sign up at [cloudflare.com](https://www.cloudflare.com), open
     **Workers & Pages**, and create a Worker.
   - Replace its code with the Worker code below and deploy it.
   - Copy your `https://….workers.dev` URL and keep it private.
2. Add this repository as a patch source in Morphe Manager.
3. Patch YouTube with the official Morphe patches **plus** this bundle,
   select **Bypass country withheld restrictions**, and paste your relay URL
   into its **Serverless API relay URL** option.
4. Install and open the withheld channel or video.

Use a separate Worker for YouTube; do not reuse a relay you already use for
another app, so its host allowlist stays exactly as below.

## Worker code

```js
const ALLOWED_HOSTS = new Set([
  "youtubei.googleapis.com",
  "youtube.googleapis.com",
  "www.youtube.com",
  "m.youtube.com",
]);

export default {
  async fetch(request) {
    const url = new URL(request.url);
    const match = url.pathname.match(/^\/__yt_relay__\/([^/]+)(\/.*)?$/);
    if (!match || !ALLOWED_HOSTS.has(match[1])) {
      return new Response("not found", { status: 404 });
    }

    const target = `https://${match[1]}${match[2] || "/"}${url.search}`;

    const headers = new Headers(request.headers);
    for (const name of [...headers.keys()]) {
      if (
        name === "host" ||
        name.startsWith("cf-") ||
        name.startsWith("x-forwarded-") ||
        name === "x-real-ip"
      ) {
        headers.delete(name);
      }
    }

    return fetch(target, {
      method: request.method,
      headers,
      body: ["GET", "HEAD"].includes(request.method) ? undefined : request.body,
      redirect: "manual",
    });
  },
};
```

## Notes

- Patch YouTube from the clean stock APK, together with the official Morphe
  patches from the same YouTube version.
- If the relay URL is left empty, the patch does nothing.
- Experimental builds are published as pre-releases on the `dev` branch;
  stable releases come from `main`.

## License

GPLv3. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
