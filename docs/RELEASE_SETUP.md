# Release setup (once, about 20 minutes)

Do this on your laptop. The key, its password and the token go only into GitHub's secrets page.
**Never paste them into Claude Code, a chat or a file in a repository.**

## 1. Create the signing key

This key proves that an update really comes from you. If it is lost, nobody can update without uninstalling.

1. Install Java 21 from https://adoptium.net (free; keep the default options).
2. Open a **new** terminal window: PowerShell on Windows, Terminal on a Mac.
3. Go to your home folder:

   ```bash
   cd ~
   ```

4. Create the key. It asks you to invent a password (at least 6 characters; long is better). Nothing appears while you type.

   ```bash
   keytool -genkeypair -keystore ultron-release.p12 -storetype PKCS12 -alias ultron -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Ultron"
   ```

You now have `ultron-release.p12` in your home folder.

## 2. Back it up

1. Save the password in a password manager.
2. Copy `ultron-release.p12` to two places, for example a USB stick and your private Google Drive.
3. Check that a copy opens: run this in the folder of the copy, type the password, and look for `ultron`.

   ```bash
   keytool -list -keystore ultron-release.p12
   ```

## 3. Create the public repo

1. Open https://github.com/new
2. Repository name: `ultron-releases`. Owner: `eladsprung-cell`.
3. Choose **Public**, turn on **Add README**, and create it.

It will hold only APKs, release notes and the install guide.

## 4. Create the token

1. Open https://github.com/settings/personal-access-tokens/new
2. Name: `ultron-releases publisher`. Choose the longest expiration you are comfortable with, and put a reminder in your calendar.
3. Repository access: **Only select repositories**, then only `ultron-releases`.
4. Permissions, Repository permissions: **Contents** = **Read and write**. Leave the rest as is.
5. Generate it and copy it. GitHub shows it only once.

When it expires, make a new one the same way and replace the secret. The app itself is not affected.

## 5. Add three secrets to the private repo

Open https://github.com/eladsprung-cell/ultron/settings/secrets/actions and use **New repository secret** for each:

| Name | Value |
|---|---|
| `ULTRON_KEYSTORE_BASE64` | the key file as text (see below) |
| `ULTRON_KEYSTORE_PASSWORD` | the password from part 1 |
| `RELEASES_TOKEN` | the token from part 4 |

To copy the key file as text, run the line for your laptop in your home folder, then paste into GitHub.

Windows (PowerShell):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\ultron-release.p12")) | Set-Clipboard
```

Mac:

```bash
base64 -i ~/ultron-release.p12 | pbcopy
```

Afterwards, copy something else so the key does not stay in the clipboard.

## 6. Publish

Tell Claude the secrets are ready, or start it yourself: https://github.com/eladsprung-cell/ultron/actions/workflows/android.yml > **Run workflow** > branch `main`.

Every later version publishes itself when a stage reaches `main` with a higher version number.
