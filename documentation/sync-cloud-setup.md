# Cloud sync setup: OneDrive and Google Drive

Sync can go through OneDrive or Google Drive (see [3.6 Sync](03-data-model.md#36-sync-between-devices)). For that the
app must be registered once with Microsoft and with Google. This page is the step list.

The ids end up in the git-ignored file `sync.properties` in the repository root (copy `sync.properties.example`).
The build turns it into the generated `SyncCloudConfig`. **An empty value hides that cloud** on the platforms that
need it, so you can set up one cloud or one platform at a time. Never commit `sync.properties`.

Placeholders used below:

| Placeholder | Meaning | Example |
|---|---|---|
| `<WEB_ORIGIN>` | Where the website is served (scheme + host, no path) | `https://example.github.io` (add `/<repo>` in paths if the site lives under one) |
| `<PACKAGE>` | Android application id and iOS bundle id | `tech.hookin.challengor` |

## 1. Signing keys (needed for Android)

Both clouds check which key signed the Android app. Get the values for **debug** and **release**:

```shell
# Debug key (password "android")
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android
# Release key (the keystore from keystore.properties)
keytool -list -v -keystore <release.jks> -alias <alias>
```

Note the **SHA1** line of each. If the app is on Google Play with Play App Signing, also take the SHA-1 of the
**app signing key** (Play Console → Test and release → App integrity), because Play signs the installed app with it.

Microsoft wants the same SHA-1 as **base64** (the "signature hash"):

```shell
keytool -exportcert -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | openssl sha1 -binary | openssl base64
```

For a SHA-1 you only have as hex (e.g. the Play key): `echo <HEX_WITHOUT_COLONS> | xxd -r -p | openssl base64`.

## 2. Microsoft Entra (OneDrive)

1. Open <https://entra.microsoft.com> → **App registrations** → **New registration**.
   - Name: `Challengor`.
   - Supported account types: **Accounts in any organizational directory and personal Microsoft accounts**
     (personal and work or school accounts).
   - Redirect URI: leave empty for now. Click **Register**.
2. Copy **Application (client) ID** → `ms.clientId` in `sync.properties`. It is used on every platform.
3. **Authentication** → **Add a platform**, once per row:

   | Platform type | What to enter | Redirect the app uses |
   |---|---|---|
   | Single-page application | `<WEB_ORIGIN>/app/oauth-callback.html` and `http://localhost:8080/oauth-callback.html` | the `oauth-callback.html` next to the web app |
   | Android | package `<PACKAGE>` + the base64 signature hash; add it **twice** (debug and release; a third time for the Play signing key) | `msauth://<PACKAGE>/<hash>` |
   | iOS / macOS | bundle id `<PACKAGE>` | `msauth.<PACKAGE>://auth` |
   | Mobile and desktop applications | custom redirect `http://localhost` (any port is allowed) | `http://localhost:<free port>/` (desktop) |

   Leave **Allow public client flows** on "No". Don't create a client secret: every platform uses PKCE.
4. **API permissions** → **Add a permission** → Microsoft Graph → **Delegated**: `Files.ReadWrite.AppFolder`,
   `User.Read`, `offline_access`. No admin consent is needed for personal accounts; some work accounts need their
   admin to allow the app.
5. The app only sees its own folder **Apps/Challengor** in the user's OneDrive.

## 3. Google Cloud (Google Drive)

1. Open <https://console.cloud.google.com> → create a project `Challengor`.
2. **APIs & Services** → **Library** → **Google Drive API** → **Enable**.
3. **Google Auth Platform** (OAuth consent screen):
   - Audience: **External**. App name `Challengor`, support email, developer contact email.
   - Branding: app home page and privacy policy on `<WEB_ORIGIN>`; authorized domain = the host of `<WEB_ORIGIN>`.
   - Data access (scopes): `.../auth/drive.file`, `openid`, `.../auth/userinfo.email`, `.../auth/userinfo.profile`.
     `drive.file` only lets the app see files it made itself (the visible folder **Challengor** in My Drive).
   - Test users: add every Google account that tests while the app is in "Testing". Publish the app when it is ready
     (`drive.file` is not a restricted scope, so no security audit is needed).
4. **Clients** → **Create client**, once per row (all in this project):

   | Application type | What to enter | Goes to |
   |---|---|---|
   | Web application | Authorized JavaScript origins: `<WEB_ORIGIN>` and `http://localhost:8080`. No redirect URIs. | `google.webClientId` |
   | Android | package `<PACKAGE>` + SHA-1 of the **debug** key | – |
   | Android | package `<PACKAGE>` + SHA-1 of the **release** key (and one more for the Play signing key) | – |
   | iOS | bundle id `<PACKAGE>` | `google.iosClientId` |
   | Desktop app | name only | `google.desktopClientId` and `google.desktopClientSecret` |

   - Android needs no id in the app: Google matches the package name and the SHA-1. Set `google.androidEnabled=true`
     once the Android clients exist, so the button shows.
   - The desktop "client secret" isn't secret for installed apps (Google says so), but it still stays in the
     git-ignored file.
   - iOS uses the redirect `com.googleusercontent.apps.<id>:/oauth2redirect`, built from the iOS client id.
     `ASWebAuthenticationSession` catches it, so `Info.plist` needs no URL scheme.

## 4. Fill in and build

```properties
ms.clientId=00000000-0000-0000-0000-000000000000
google.webClientId=123-abc.apps.googleusercontent.com
google.iosClientId=123-def.apps.googleusercontent.com
google.desktopClientId=123-ghi.apps.googleusercontent.com
google.desktopClientSecret=GOCSPX-...
google.androidEnabled=true
```

Then build as usual. The ids are compiled in, so every platform needs a new build after a change. For the web,
rebuild and copy the release build to `docs/app/` as described in `CLAUDE.md`; `oauth-callback.html` is part of it.

## 5. Check it

| Platform | Connect OneDrive | Connect Google Drive |
|---|---|---|
| Android | Custom Tab, back to the app via `msauth://` | Google's account sheet (Play services) |
| iOS | login sheet (`ASWebAuthenticationSession`) | login sheet |
| Desktop | system browser, then "You are logged in" on `localhost` | system browser, then `127.0.0.1` |
| Web | popup → `oauth-callback.html` closes itself | Google's popup |

Common errors:

- `AADSTS50011` (redirect URI mismatch): the platform or hash from step 2.3 is missing. On Android the hash of the
  key that signed **this** build is needed.
- Google `redirect_uri_mismatch` / `origin_mismatch`: the web origin is missing in the web client, or the iOS/desktop
  id is in the wrong field.
- Google `access_denied` while testing: the account isn't a test user.
- On the web the button does nothing: the browser blocked the popup. It must open right from the tap.

On the web Google gives no refresh token, so after about an hour the status asks to tap **Sync now**, which opens
Google's popup again (it usually closes by itself). Logins are kept per device: Android Keystore, iOS Keychain,
desktop and web in the app settings (`secret_` keys). **Disconnect** deletes them.
