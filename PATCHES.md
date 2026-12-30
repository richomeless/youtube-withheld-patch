# Patches

> Generated from `patches-list.json` — **v1.0.1-dev.1** (`dev`) · **1 patch** across **1 app** · back to [README](README.md)

---

## YouTube (com.google.android.youtube)

| Patch | Details |
|---|---|
| **Bypass country withheld restrictions** | Routes YouTube Innertube API requests through your own relay (for example a Cloudflare Worker you deploy yourself) so channels and videos withheld in your country open. Adds a settings entry inside YouTube Settings to toggle the relay, change the URL, keep offline downloads direct, and restart YouTube. Streaming and images stay direct. Leave the relay URL empty to disable; no relay is bundled, for your privacy.<br><sub>Options: Serverless API relay URL (no VPN)</sub> |

---
