# NEXOR Netlify ElevenLabs Proxy Deployment Guide

## 1. Environment Variable Setup (Netlify Dashboard)
Never commit `ELEVENLABS_API_KEY` to Git or place it in Android code.

In **Netlify Dashboard -> Site configuration -> Environment variables**, add:
- `ELEVENLABS_API_KEY` = `your_elevenlabs_api_key`
- Optional: `NEXOR_PROXY_TOKEN` = `optional_shared_secret_if_desired`

## 2. Deploy to Netlify
From the repository root:
```bash
npm install -g netlify-cli
netlify login
netlify init
netlify env:set ELEVENLABS_API_KEY "your_elevenlabs_api_key"
netlify deploy --prod
```

Or connect your GitHub repository in Netlify (it automatically detects `netlify.toml` and `netlify/functions/elevenlabs.mjs`).

## 3. Exact Proxy URLs
After deployment, if your Netlify site is `https://your-site.netlify.app`:
- **Health Check (GET)**:
  `https://your-site.netlify.app/.netlify/functions/elevenlabs`
- **Voice Test (GET)**:
  `https://your-site.netlify.app/.netlify/functions/elevenlabs?action=test&voice_id=P1bg08DkjqiVEzOn76yG`
- **Streaming TTS (POST)**:
  `https://your-site.netlify.app/.netlify/functions/elevenlabs`

## 4. Where to Enter in NEXOR Android App
Open **NEXOR -> Menu -> Settings -> Voice & Human Personality -> Secure Backend Proxy URL (HTTPS)** and paste:
`https://your-site.netlify.app/.netlify/functions/elevenlabs`
Then tap **Save Proxy URL** and **Test Voice**.
