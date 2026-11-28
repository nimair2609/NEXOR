# NEXOR Secure ElevenLabs Backend Proxy

This service keeps `ELEVENLABS_API_KEY` exclusively on the server and never exposes credentials inside the Android APK or Kotlin source code.

## Configuration

1. Set environment variables on your host (Cloud Run, Firebase App Hosting, or local server):
   - `ELEVENLABS_API_KEY=<your-elevenlabs-api-key>`
   - `REQUIRE_APP_CHECK=true` (recommended in production)
   - `FIREBASE_PROJECT_ID=gen-lang-client-0858517832`

2. Locked Voice & Multilingual Models:
   - Voice ID: `P1bg08DkjqiVEzOn76yG`
   - Supported models: `eleven_multilingual_v2` (default English/Hinglish quality), `eleven_flash_v2_5` (low latency streaming)

## Local Run

```bash
cd backend
npm install
ELEVENLABS_API_KEY="your_key_here" npm start
```

## Endpoints

- `GET /health` — Backend liveness check
- `GET /api/tts/test` — Verifies ElevenLabs API key & locked voice `P1bg08DkjqiVEzOn76yG`
- `POST /api/tts/stream` — Streams audio chunks directly from `POST /v1/text-to-speech/P1bg08DkjqiVEzOn76yG/stream`

In the NEXOR Android app, open **Settings → Voice & Human Personality → ElevenLabs Backend Proxy URL** and enter your HTTPS service URL (or private LAN IP during local testing), then tap **Test ElevenLabs Voice Connection**.
