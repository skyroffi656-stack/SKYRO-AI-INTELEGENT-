# SKYRO AI — Automatic Signed Release APK Build Setup

This project includes a complete **GitHub Actions** pipeline that automatically builds, signs, verifies, archives, and publishes **`SKYRO-AI.apk`** without exposing your keystore or passwords.

- **Workflow file:** `.github/workflows/build-release-apk.yml`
- **Verification script:** `scripts/verify-apk.sh`
- **Package ID (unchanged):** `com.aistudio.skyro.kvwzpt`
- **Current Version:** `1.0` (`versionCode 1`)
- **Required Key Alias:** `upload` (defined in `app/build.gradle.kts`)

---

## Step 1: Push This Project to GitHub

1. In AI Studio, open the **GitHub** panel and push this project to your own private (recommended) or public GitHub repository.
2. Confirm that these files are in your repository:
   - `.github/workflows/build-release-apk.yml`
   - `scripts/verify-apk.sh`
   - `gradlew`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`
   - `app/google-services.json` (needed for Firebase AI chat, Google Sign-In, and Firestore)

> **Never commit `*.jks` or `*.keystore` files.** `.gitignore` already blocks them.

---

## Step 2: Create Your Release Signing Keystore (One Time Only)

If you already have your `my-upload-key.jks` keystore with alias **`upload`**, skip to **Step 3**.

Otherwise, run this command once on your computer (requires Java JDK `keytool`):

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -storetype PKCS12 \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -alias upload
```

- Enter a strong **keystore password** (save it for `STORE_PASSWORD`).
- Enter a **key password** (you can press Enter to reuse the same password — save it for `KEY_PASSWORD`).
- Fill in your name/organization details when prompted.
- **IMPORTANT:** Back up `my-upload-key.jks` and both passwords safely (password manager + offline backup). If you lose this keystore, Android will block updates over previously installed copies of SKYRO AI.

*(Optional but recommended for Firebase & Google Sign-In)* — Print your release SHA-1 and SHA-256 fingerprints so you can add them in **Firebase Console → Project Settings → Your Android App (`com.aistudio.skyro.kvwzpt`)**:

```bash
keytool -list -v -keystore my-upload-key.jks -alias upload
```

---

## Step 3: Encode the Keystore as Base64

Run the command for your operating system to create a single-line base64 string:

- **macOS:**
  ```bash
  base64 -i my-upload-key.jks | tr -d '\n' | pbcopy
  ```
- **Linux:**
  ```bash
  base64 -w 0 my-upload-key.jks > my-upload-key.b64
  ```
- **Windows (PowerShell):**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks")) | Set-Clipboard
  ```

Delete `my-upload-key.b64` after adding it to GitHub Secrets.

---

## Step 4: Add GitHub Secrets (Where to Click)

1. Open your repository on **github.com**.
2. Click **Settings** (top tab bar of the repository).
3. In the left sidebar, expand **Secrets and variables** → click **Actions**.
4. Click **New repository secret** and add these **exact 3 secrets**:

| Secret Name | Value |
| :--- | :--- |
| `KEYSTORE_BASE64` | The single-line Base64 output from Step 3 |
| `STORE_PASSWORD` | Your keystore password from Step 2 |
| `KEY_PASSWORD` | Your key password from Step 2 |

> **Check Workflow Permissions:** In **Settings → Actions → General → Workflow permissions**, ensure **Read and write permissions** is selected if your organization restricts default token permissions (required to publish GitHub Releases).

---

## Step 5: Run Your One-Click Build

1. Click the **Actions** tab at the top of your GitHub repository.
2. In the left sidebar, click **Build Signed Release APK (SKYRO AI)**.
3. Click the **Run workflow** dropdown button on the right.
4. Keep the defaults checked:
   - **Run automated unit tests:** `true`
   - **Also publish a GitHub Release:** `true`
5. Click the green **Run workflow** button.

Every future push to the **`main`** branch will also trigger this workflow automatically!

---

## Step 6: Download `SKYRO-AI.apk` & View Details

After the workflow shows a green checkmark (✅):

1. Open the finished workflow run to view the **Summary** table:
   - **App Name:** SKYRO AI
   - **Package ID:** `com.aistudio.skyro.kvwzpt`
   - **Version:** `versionName (versionCode)`
   - **Build Date:** UTC timestamp
   - **File Size:** Exact size in MiB, MB, and bytes
   - **APK SHA-256 & Certificate SHA-256**
2. **Download options:**
   - **GitHub Actions Artifact:** Scroll to **Artifacts** at the bottom of the run and click `SKYRO-AI-v<version>-build-<number>` (kept 90 days; older builds are preserved).
   - **Direct APK Link (Releases):** Click the **Releases** link in the summary or on your repo's **Releases** page to download **`SKYRO-AI.apk`** directly (no zip extraction needed). Each build uses a unique tag (`v1.0-build.<number>`), preserving all previous releases.

If the build fails (❌), no APK or download link is published. Open the red step and check the **Failure Summary** for troubleshooting details.

---

## Local Verification (Optional)

You can verify any built APK locally with:

```bash
bash scripts/verify-apk.sh path/to/SKYRO-AI.apk \
  --expected-package com.aistudio.skyro.kvwzpt \
  --require-release-cert
```
