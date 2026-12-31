# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Sign in by scanning a QR code (asked 2026-12-31)

A new device (Mac, Windows, Linux, Android tablet, watch) shows a QR code. A phone that is already signed in scans it, picks the number the new device shows
and presses Sign in. No password is typed. Signing in with the password keeps working.

**Waiting for the owner's OK on the boards:** https://claude.ai/artifact/KNzRkBtBFZHsg1E44F8xu8 (direction A recommended). Protocol, threats and open questions:
`docs/superpowers/specs/2026-12-31-qr-sign-in-design.md` in the hub. Order: after Personal Wiki.

- First a list of devices in Account & sync. The server has `GET` / `DELETE /v1/devices`, but no app uses them, and "Sign out" only forgets the token.
- Server: calls under `/v1/auth/qr`, waiting requests in memory, `made_by` / `approved_by` on `devices`, limits per source, `/link`, `assetlinks.json`.
- Android phone: "Sign in a device" with Google's code scanner, App Links, fingerprint, and a notice when a new device is let in.
- Deploy the server first, then release the apps.
