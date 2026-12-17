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

Open this link on your phone, then open the downloaded file. Allow installs from your browser if asked.

**[Download the latest version](https://github.com/ffx271/cdcat/releases/latest/download/cdcat.apk)**

Every build of `main` is posted there, and installs over the previous one (once the signing key below is set).
Other branches are published as pre-releases named **build-&lt;branch&gt;**.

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

cdcat is a **Personal** Spotify app (non-commercial, for you alone). Spotify's rules for Personal apps:

- The **app owner must have Spotify Premium**, or every request fails with 403.
- Only the app owner and up to 5 users added on the app's **User Management** page can use it. Anyone else gets
  a 403, even after signing in successfully.
- Requests count against a quota shared across your developer account.

Setup:

1. Open <https://developer.spotify.com/dashboard> and click **Create app** (or select your existing app).
2. Give it any name and description. Under **Redirect URIs**, add exactly:
   ```
   http://127.0.0.1:43821/callback
   ```
   (Spotify only allows `http://` for loopback addresses like this one; never use `localhost`.)
   Under **Which API/SDKs are you planning to use?**, tick **Web API**. Save.
3. Copy the app's **Client ID**. There's no Client Secret to handle: cdcat uses Authorization Code with PKCE.
4. In cdcat, open **Settings**, paste the Client ID, and tap **Connect Spotify**. Approve, then return to cdcat.

**Permissions requested:** only `user-library-read` and `user-library-modify`, enough to check and save albums.

**Spotify endpoints used** (all in Spotify's published OpenAPI spec): `GET /search`, `GET /albums/{id}`,
`GET /me/albums`, `GET /me/library/contains`, `PUT /me/library`.

**Errors and limits:**
- A 403 is explained in the app (not on the allowlist, owner not Premium, or a missing permission).
- A 429 with `QUOTA_EXCEEDED` pauses all Spotify calls until you tap **Try again now** on Home. There's no automatic retry.
- Other 429s honour `Retry-After`. Short waits happen inline; long ones pause processing and resume automatically.
- Each CD stops searching as soon as there's a near-certain match, which keeps requests down.
- The last Spotify error, and the permissions actually granted, are shown under **Settings → Spotify diagnostics**.

**Tokens** are encrypted with a key in the Android Keystore and are excluded from Android cloud backups. If a token
refresh fails, the app asks you to connect again.

**Spotify content and branding.** cdcat keeps only what it needs to show your choices and link back:
album id, name, artists and cover URL. Candidate lists are discarded once an album is saved. Spotify artwork is
shown uncropped, next to the official Spotify logo, with an **OPEN SPOTIFY** (or **GET SPOTIFY FREE**) link, as the
[Design Guidelines](https://developer.spotify.com/documentation/design) require. The logo isn't stored in this repository:
the CI build downloads Spotify's official logo package. Spotify content is never used to train or feed AI/ML models
([Developer Terms](https://developer.spotify.com/terms)).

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

Icons are [Material Symbols](https://github.com/google/material-design-icons) by Google, used under the
Apache License 2.0 (see [third_party/material-symbols-LICENSE.txt](third_party/material-symbols-LICENSE.txt)).
