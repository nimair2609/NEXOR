# NEXOR Secure AI & ElevenLabs Backend Proxy

This service keeps `SARVAM_API_KEY` and `ELEVENLABS_API_KEY` exclusively on the server and never exposes credentials inside the Android APK or Kotlin source code.

## Configuration

1. Set environment variables on your host (Cloud Run, Firebase App Hosting, or `backend/.env` locally):
   - `SARVAM_API_KEY=<your-sarvam-api-key>`
   - `ELEVENLABS_API_KEY=<your-elevenlabs-api-key>`
   - `REQUIRE_APP_CHECK=true` (recommended in production)
   - `FIREBASE_PROJECT_ID=gen-lang-client-0858517832`

2. Default Models & Locked Voice:
   - Sarvam AI Default: `sarvam-105b-conversations` (Hinglish, Hindi & English) and `sarvam-105b` (Reasoning)
   - ElevenLabs Voice ID: `P1bg08DkjqiVEzOn76yG`
   - ElevenLabs Models: `eleven_multilingual_v2` (default English/Hinglish quality), `eleven_flash_v2_5` (low latency streaming)

## Local Run

```bash
cd backend
npm install
npm start
```

## Endpoints

- `GET /health` — Backend liveness & key configuration check
- `GET / POST /api/ai/test` — Verifies `SARVAM_API_KEY` connectivity against `sarvam-105b-conversations`
- `POST /api/ai/chat` — Proxies Sarvam AI chat completions securely with optional App Check verification
- `GET / POST /api/tts/test` — Verifies ElevenLabs API key & locked voice `P1bg08DkjqiVEzOn76yG`
- `POST /api/tts/stream` — Streams audio chunks directly from `POST /v1/text-to-speech/P1bg08DkjqiVEzOn76yG/stream`

In the NEXOR Android app, open the top-right **Menu (⋮) → Settings** and enter your HTTPS backend URL (or private LAN IP during local testing) under **Sarvam AI** or **ElevenLabs Voice**.
