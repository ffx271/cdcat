# cdcat

Scan the barcode on a CD, and have the album show up in your Spotify library.

A small personal Android app. Scan a stack of CDs in one go. The app identifies each barcode in the
background, you confirm the identifications, and it finds and saves the matching albums on Spotify.

## How it works

1. **Scan.** Scan barcodes back to back. Each new code beeps, and codes you've already scanned are flagged and skipped.
2. **Identify.** In the background, each barcode is looked up on [MusicBrainz](https://musicbrainz.org).
   If MusicBrainz doesn't have it, the app tries [Discogs](https://www.discogs.com), if you've added a token.
3. **Confirm.** One screen lists every identified CD with its cover, title, artist, label and track count.
   Confirm it, or mark it "Not this".
4. **Match on Spotify.** For each confirmed CD, the app first searches Spotify by barcode and checks the album's
   own UPC. If that fails, it searches by title and artist and scores each result by title, artist, track count, year
   and edition (it prefers the edition closest to the CD). Only near-certain matches are accepted
   automatically. Everything else goes to **Choose Spotify matches**, which shows your CD next to up to
   three Spotify albums with their covers.
5. **Save.** The album is added to your Spotify library, unless that album, or another edition of it,
   is already there.

CDs that can't be identified, or can't be found on Spotify, go to the **Follow-up list**. From there
you can try again, delete the CD (so it can be re-scanned), or **ignore** it to take it off the list.

## Installing

Every push builds an APK with GitHub Actions and publishes it as a GitHub release:

- `main` → release **build-main** (marked *Latest*)
- other branches → pre-release **build-&lt;branch&gt;**

On your phone, open the repository's **Releases** page, download `cdcat-main.apk`, and open it.
You'll need to allow installs from your browser the first time.

### Stable signing key (do this once, before the first install)

Android only installs an update over an existing app if both APKs were signed with the same key.
Without a stable key, each CI build is signed with a throwaway key, and you'd have to uninstall
(losing your scan list) before every update. To set up a stable key:

1. Create a keystore on any computer with Java installed (the key alias must be `cdcat`):
   ```
   keytool -genkeypair -v -keystore cdcat.jks -alias cdcat -keyalg RSA -keysize 2048 -validity 36500
   ```
   Use the same password for the store and the key.
2. In the GitHub repository, go to **Settings → Secrets and variables → Actions** and add:
   - `SIGNING_KEYSTORE_B64`: the output of `base64 -w0 cdcat.jks` (macOS: `base64 -i cdcat.jks`)
   - `SIGNING_PASSWORD`: the password
3. Keep `cdcat.jks` somewhere safe. Never commit it.

## One-time setup in the app

### Spotify (required)

Spotify's Development Mode is free for personal apps, but the app owner needs Spotify Premium.

1. Go to <https://developer.spotify.com/dashboard> and click **Create app**.
2. Give it any name and description. Under **Redirect URIs**, add exactly:
   ```
   http://127.0.0.1:43821/callback
   ```
   Under **Which API/SDKs are you planning to use?**, tick **Web API**. Save.
3. Copy the app's **Client ID**.
4. In cdcat, open **Settings**, paste the Client ID, and tap **Connect Spotify**. Log in and approve.
   Then return to cdcat (the page has a link back).

The login uses PKCE, so the app has no client secret. During login, the app briefly listens on
`127.0.0.1:43821` on your phone to receive Spotify's reply.

### Discogs (optional, recommended)

Discogs knows many UK pressings and classical labels that MusicBrainz is missing. Create a personal access
token at <https://www.discogs.com/settings/developers> and paste it into **Settings**.

## Building locally

Requires JDK 17 and the Android SDK (API 35).

```
./gradlew testDebugUnitTest assembleDebug
```

## Project layout

| Path | What |
|---|---|
| `logic/` | Barcode normalisation, fuzzy title/artist matching, Spotify match scoring (unit-tested) |
| `net/` | MusicBrainz, Discogs and Spotify clients; Spotify PKCE login |
| `work/` | Background pipeline (`Processor`) run by WorkManager |
| `data/` | Item model and on-device JSON storage |
| `ui/` | Jetpack Compose screens |

## License

GPL-3.0. See [LICENSE](LICENSE).
