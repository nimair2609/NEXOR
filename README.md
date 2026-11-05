# NEXOR — Personal Voice-Controlled Android Assistant
**Developed by NR Group**  
*Tagline: Your Voice. Your Phone. Your Assistant.*

NEXOR is a native Android voice-first personal AI assistant engineered for executive hands-free smartphone control, offline wake-phrase detection, owner voice biometrics, permission-based WhatsApp integration, and intelligent conversation powered by Google Gemini.

---

## 1. Key Capabilities

- **Always-Available Wake Phrase**: Offline acoustic detection for **"Hey NR"** (and optional short **"NR"**).
- **Owner Voice Biometrics**: Local acoustic pitch ($F_0$), spectral centroid, and energy feature verification. Rejects unauthorized voices from issuing sensitive phone commands.
- **Multilingual Conversation (English, Hindi, Hinglish)**: Natural two-way conversation with Google's Gemini 2.5 Flash. Remembers session context.
- **WhatsApp Integration**:
  - Reads unread WhatsApp notifications aloud.
  - Composes WhatsApp messages verbally to contacts or groups (e.g. *JCS Group*).
  - Explicit audio confirmation guard (*"Confirm sending to JCS Group?"*) before launching transfer.
  - Safe & transparent: uses official Android `NotificationListenerService` and Intent actions. Zero private database scraping.
- **Phone Control Center**:
  - Direct app launching (WhatsApp, YouTube, Camera, Settings, Contacts, VYBE, etc.).
  - Battery percentage and charging status queries.
  - Internet and Wi-Fi connectivity diagnostics.
  - Direct phone calling and contact resolution.
  - Alarms and countdown timers.
  - Media volume adjustment.
- **Personal Memory Hub**:
  - Encrypted on-device Room storage for owner profiles, favorite projects (e.g., *Project VYBE*), communication preferences, and custom instructions.
  - View, edit, add, delete, export, or clear memory at any time.
- **Privacy First**:
  - Local-first architecture.
  - Automatic OTP and banking SMS filter.
  - Instant One-Tap Emergency Microphone Shutdown switch.

---

## 2. Hardware Profile: OPPO CPH2639 & ColorOS Setup

NEXOR includes a dedicated **Device Diagnostics** screen configured to detect **OPPO CPH2639** hardware and ColorOS background restrictions.

To ensure "Hey NR" wake-word detection runs smoothly in the background and with screen off:

1. **Battery Optimization**:
   - Open **Settings** > **Battery** > **More battery settings** > **App battery management** > **NEXOR**.
   - Select **Allow background activity** and **Allow auto-launch**.
2. **Lock in Recent Apps**:
   - Swipe up to open Recent Apps.
   - Tap the three dots (⋮) above NEXOR and select **Lock**.
3. **Notification Access**:
   - In NEXOR, open the **WhatsApp** or **OPPO Diagnostics** tab and tap **Enable Notification Access**.
   - Toggle **NEXOR** to Allowed.

---

## 3. Gemini API Key Configuration (Zero-Cost Free Tier)

NEXOR works offline for all device commands (battery, time, date, volume, apps, alarms, WhatsApp reading). For deep conversational AI:

1. Get a free API key at [Google AI Studio](https://aistudio.google.com/).
2. In NEXOR:
   - Go to the **Settings** tab.
   - Paste your key into the **Gemini API Key** field and tap **Save Key**.
   - Alternatively, inject it via AI Studio's **Secrets panel** as `GEMINI_API_KEY`.

---

## 4. Automatic APK Build & GitHub Actions (`.github/workflows/android-apk.yml`)

Whenever you push updated code or create a version tag on GitHub, GitHub Actions will automatically build your installable APK!

### How the Workflow Operates:
1. **Push to `main` or `master` branch**: Runs unit & Robolectric tests, builds the **Debug APK**, verifies its integrity, and uploads it to GitHub Actions Artifacts.
2. **Pushing a Version Tag (e.g. `v1.0.0`)**: Automatically builds the APK, verifies it, uploads the artifact, and creates a **GitHub Release** with the APK attached.
3. **Manual Trigger (`workflow_dispatch`)**: Go to the **Actions** tab in GitHub > **NEXOR Android APK Build & Release** > **Run workflow** > Select `debug` or `release`.

### How to Download & Install the APK on your OPPO CPH2639:
1. In your GitHub repository, tap on the **Actions** tab at the top.
2. Select the latest workflow run (e.g., *NEXOR Android APK Build & Release*).
3. Scroll down to the **Artifacts** section at the bottom of the page.
4. Click on **`NEXOR-APK-debug`** (or `NEXOR-APK-release`).
5. A `.zip` file will download to your phone or computer. Extract it to get `app-debug.apk`.
6. Open the APK on your OPPO CPH2639:
   - When prompted with *"Install unknown apps"*, tap **Settings** and enable **Allow from this source**.
   - Tap **Install**.
7. Launch **NEXOR** and complete the 3-step voice setup!

### Optional: Production Release Signing via GitHub Secrets
If you wish to sign release builds with a persistent production keystore, add the following secrets in **Settings > Secrets and variables > Actions**:
- `KEYSTORE_BASE64`: Base64 string of your `.jks` keystore file (`base64 -w 0 my-release-key.jks`).
- `STORE_PASSWORD`: Keystore password.
- `KEY_ALIAS`: Key alias (defaults to `upload`).
- `KEY_PASSWORD`: Key password.
- `GEMINI_API_KEY`: (Optional) Your Google Gemini API key to bake into the build.

*Note: If signing secrets are not added, the workflow gracefully produces a fully working installable Debug APK without failing!*

---

## 5. Security & Privacy Model

| Data Type | Storage | Cloud Transfer |
| :--- | :--- | :--- |
| **Voice Biometrics (Pitch, Centroid)** | Local Room DB (Encrypted) | **Never uploaded** |
| **Personal Memories** | Local Room DB (Encrypted) | Injected into Gemini prompt context only for user queries |
| **WhatsApp Notifications** | Local memory cache | **Never uploaded** |
| **SMS OTP Codes** | **Automatically filtered and discarded** | **Never stored or read** |

---

*NEXOR is engineered by NR Group.*
