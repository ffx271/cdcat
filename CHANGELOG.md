# Changelog

## 1.0.0 (2026-12-24)

First complete version: scan your CDs and add them to your Spotify library.

### Scanning
- Scan barcodes one at a time: tap **Scan barcode**, hold up the CD, then **Next CD**. **Finish** returns home at any time.
- Beep (media volume) and vibration the moment a barcode is read; a different tone for CDs already scanned. The beep can be turned off.
- Barcodes can also be typed in. UPC-A and EAN-13 are both handled.

### Identifying CDs
- Background lookups on MusicBrainz, with Discogs as an optional fallback.
- **Confirm CDs**: one swipeable card per CD to confirm or reject the identification, with alternatives when a barcode matches several releases.

### Spotify
- Login with PKCE through a loopback redirect (`http://127.0.0.1:43821/callback`). Only `user-library-read` and `user-library-modify` are requested.
- Matching by verified barcode (UPC), then by scored title, artist, track count and year searches, preferring the edition closest to the CD.
- Only near-certain matches are added automatically. **Choose matches** shows the rest as swipeable cards with Spotify's covers.
- Albums are saved to your library, skipping any album (or another edition of it) that's already there.
- Follows Spotify's guidance for Personal apps: spec-only endpoints, clear 401/403/404 messages, quota and rate-limit pauses, encrypted tokens excluded from backups, official logo and "OPEN SPOTIFY" links.

### Keeping track
- **Follow-up list** for CDs that couldn't be identified or found on Spotify: retry, retry all, ignore (with undo), or delete.
- **All CDs** list with status, and Spotify diagnostics in Settings.

### Look
- Forest green and gold design in the style of the Italian Cards app, in light and dark.
- Winking-cat launcher icon with a CD for an eye, with themed-icon support.

### Delivery
- Every build of `main` is published at `releases/latest/download/cdcat.apk`, signed with a stable key.
