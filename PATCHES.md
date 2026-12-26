# Patches

> Generated from `patches-list.json` — **v1.0.0-dev.1** (`dev`) · **1 patch** across **1 app** · back to [README](README.md)

---

## YouTube (com.google.android.youtube)

**Supported versions:** `experimental 21.50.524` `21.35.448`

| Patch | Details |
|---|---|
| **Bypass country withheld restrictions** | Routes YouTube Innertube API requests through your own relay (for example a Cloudflare Worker you deploy yourself) so channels and videos withheld in your country open. Streaming and images stay direct. Leave the relay URL empty to disable; no relay is bundled, for your privacy.<br><sub>Options: Serverless API relay URL (no VPN)</sub> |

---
