# AGENTS.md

- Release commits are always `fix(YouTube):`, even for new features, so Morphe
  flags the update on the YouTube card.
- Small and experimental changes go to the `dev` branch as pre-releases first.
  Stable releases come from `main` only after the change is confirmed on a
  real device, and the stable version number must always be higher than the
  latest dev version.
- The relay URL option stays empty by default. Never bundle a ready-made
  relay or VPN endpoint: routing users' traffic through someone else's server
  violates their privacy. Every user supplies their own relay.
- No VPN-based solution in this bundle.
- Before any change or upload, explain exactly what will be done and wait for
  the owner's explicit go-ahead.
