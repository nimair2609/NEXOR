require('dotenv').config();

const express = require('express');
const { Readable } = require('stream');

const app = express();
app.use(express.json({ limit: '64kb' }));

const PORT = Number(process.env.PORT || 8080);
const ELEVENLABS_BASE_URL = 'https://api.elevenlabs.io/v1';

// Required fixed voice ID for NEXOR — never substitute another voice
const LOCKED_VOICE_ID = 'P1bg08DkjqiVEzOn76yG';

// Official ElevenLabs multilingual models supporting English and Hindi/Hinglish
const ALLOWED_MODELS = new Set([
  'eleven_multilingual_v2',
  'eleven_flash_v2_5',
  'eleven_turbo_v2_5'
]);

const ALLOWED_OUTPUT_FORMATS = new Set([
  'mp3_44100_128',
  'mp3_22050_32',
  'pcm_24000',
  'pcm_16000'
]);

let appCheckVerifier = null;
if (process.env.REQUIRE_APP_CHECK === 'true') {
  try {
    const admin = require('firebase-admin');
    if (admin.apps.length === 0) {
      admin.initializeApp({
        projectId: process.env.FIREBASE_PROJECT_ID || undefined
      });
    }
    appCheckVerifier = admin.appCheck();
  } catch (err) {
    console.error('[NEXOR-TTS] Failed to initialize firebase-admin App Check verifier:', err.message);
  }
}

async function verifyAppCheckIfRequired(req, res, next) {
  if (process.env.REQUIRE_APP_CHECK !== 'true') {
    return next();
  }
  const token = req.header('X-Firebase-AppCheck');
  if (!token) {
    return res.status(401).json({
      ok: false,
      error: 'Missing X-Firebase-AppCheck header.'
    });
  }
  if (!appCheckVerifier) {
    return res.status(503).json({
      ok: false,
      error: 'Firebase App Check verifier is not initialized on backend.'
    });
  }
  try {
    await appCheckVerifier.verifyToken(token);
    return next();
  } catch (err) {
    return res.status(403).json({
      ok: false,
      error: 'Firebase App Check verification failed.'
    });
  }
}

function getApiKey() {
  return (process.env.ELEVENLABS_API_KEY || '').trim();
}

function sanitizeUpstreamError(status, rawBody) {
  let detail = '';
  try {
    const parsed = JSON.parse(rawBody);
    detail = parsed?.detail?.message || parsed?.detail || parsed?.message || parsed?.error || '';
  } catch (_) {
    detail = (rawBody || '').slice(0, 240);
  }
  switch (status) {
    case 401:
      return 'ElevenLabs rejected the server API key (HTTP 401). Verify ELEVENLABS_API_KEY on backend.';
    case 403:
      return detail || 'ElevenLabs access denied for this voice/format (HTTP 403).';
    case 404:
      return `Voice ID ${LOCKED_VOICE_ID} was not found in this ElevenLabs account (HTTP 404).`;
    case 422:
      return detail || 'Invalid ElevenLabs TTS request payload (HTTP 422).';
    case 429:
      return detail || 'ElevenLabs quota or rate limit exceeded (HTTP 429).';
    default:
      return detail || `ElevenLabs returned HTTP ${status}.`;
  }
}

app.get('/health', (_req, res) => {
  res.json({
    ok: true,
    service: 'nexor-elevenlabs-proxy',
    voiceId: LOCKED_VOICE_ID,
    apiKeyConfigured: getApiKey().length > 0
  });
});

async function handleVoiceTest(req, res) {
  const apiKey = getApiKey();
  if (!apiKey) {
    return res.status(503).json({
      ok: false,
      voiceId: LOCKED_VOICE_ID,
      error: 'ELEVENLABS_API_KEY is not configured in backend environment variables.'
    });
  }

  const requestedVoice = (req.query?.voice_id || req.body?.voice_id || LOCKED_VOICE_ID).toString().trim();
  if (requestedVoice !== LOCKED_VOICE_ID) {
    return res.status(403).json({
      ok: false,
      voiceId: LOCKED_VOICE_ID,
      error: `Voice ID mismatch. Only locked NEXOR voice ${LOCKED_VOICE_ID} is permitted.`
    });
  }

  const startedAt = Date.now();
  try {
    const upstream = await fetch(`${ELEVENLABS_BASE_URL}/voices/${LOCKED_VOICE_ID}`, {
      method: 'GET',
      headers: {
        'xi-api-key': apiKey,
        Accept: 'application/json'
      }
    });

    const bodyText = await upstream.text();
    const latencyMs = Date.now() - startedAt;

    if (!upstream.ok) {
      return res.status(upstream.status).json({
        ok: false,
        voiceId: LOCKED_VOICE_ID,
        latencyMs,
        error: sanitizeUpstreamError(upstream.status, bodyText)
      });
    }

    const voiceData = JSON.parse(bodyText);
    return res.json({
      ok: true,
      voiceId: voiceData.voice_id || LOCKED_VOICE_ID,
      voiceName: voiceData.name || 'NEXOR Voice',
      category: voiceData.category || 'custom',
      supportedModels: Array.from(ALLOWED_MODELS),
      latencyMs
    });
  } catch (err) {
    return res.status(502).json({
      ok: false,
      voiceId: LOCKED_VOICE_ID,
      latencyMs: Date.now() - startedAt,
      error: `Failed to reach ElevenLabs API: ${err.message}`
    });
  }
}

app.get('/api/tts/test', verifyAppCheckIfRequired, handleVoiceTest);
app.post('/api/tts/test', verifyAppCheckIfRequired, handleVoiceTest);

app.post('/api/tts/stream', verifyAppCheckIfRequired, async (req, res) => {
  const apiKey = getApiKey();
  if (!apiKey) {
    return res.status(503).json({
      ok: false,
      error: 'ELEVENLABS_API_KEY is not configured in backend environment variables.'
    });
  }

  const body = req.body || {};
  const requestedVoice = (body.voice_id || LOCKED_VOICE_ID).toString().trim();
  if (requestedVoice !== LOCKED_VOICE_ID) {
    return res.status(403).json({
      ok: false,
      error: `Voice substitution blocked. Only ${LOCKED_VOICE_ID} is allowed.`
    });
  }

  const text = typeof body.text === 'string' ? body.text.trim() : '';
  if (!text) {
    return res.status(400).json({ ok: false, error: 'Text must not be empty.' });
  }
  if (text.length > 2500) {
    return res.status(400).json({ ok: false, error: 'Text chunk exceeds 2500 character limit.' });
  }

  const modelId = ALLOWED_MODELS.has(body.model_id) ? body.model_id : 'eleven_multilingual_v2';
  const outputFormat = ALLOWED_OUTPUT_FORMATS.has(body.output_format) ? body.output_format : 'mp3_44100_128';
  const latencyParam = Number.isInteger(body.optimize_streaming_latency)
    ? Math.min(Math.max(body.optimize_streaming_latency, 0), 4)
    : 3;

  const voiceSettings = body.voice_settings && typeof body.voice_settings === 'object'
    ? {
        stability: Number.isFinite(body.voice_settings.stability) ? Math.min(Math.max(body.voice_settings.stability, 0), 1) : 0.5,
        similarity_boost: Number.isFinite(body.voice_settings.similarity_boost) ? Math.min(Math.max(body.voice_settings.similarity_boost, 0), 1) : 0.78,
        style: Number.isFinite(body.voice_settings.style) ? Math.min(Math.max(body.voice_settings.style, 0), 1) : 0.2,
        use_speaker_boost: body.voice_settings.use_speaker_boost !== false
      }
    : {
        stability: 0.5,
        similarity_boost: 0.78,
        style: 0.2,
        use_speaker_boost: true
      };

  const controller = new AbortController();
  req.on('close', () => {
    if (!res.writableEnded) {
      controller.abort();
    }
  });

  try {
    const upstreamUrl = `${ELEVENLABS_BASE_URL}/text-to-speech/${LOCKED_VOICE_ID}/stream?output_format=${encodeURIComponent(outputFormat)}&optimize_streaming_latency=${latencyParam}`;
    const upstream = await fetch(upstreamUrl, {
      method: 'POST',
      headers: {
        'xi-api-key': apiKey,
        'Content-Type': 'application/json',
        Accept: outputFormat.startsWith('pcm_') ? 'audio/pcm' : 'audio/mpeg'
      },
      body: JSON.stringify({
        text,
        model_id: modelId,
        voice_settings: voiceSettings
      }),
      signal: controller.signal
    });

    if (!upstream.ok) {
      const errBody = await upstream.text();
      return res.status(upstream.status).json({
        ok: false,
        error: sanitizeUpstreamError(upstream.status, errBody)
      });
    }

    const contentType = upstream.headers.get('content-type') || (outputFormat.startsWith('pcm_') ? 'audio/pcm' : 'audio/mpeg');
    res.status(200);
    res.setHeader('Content-Type', contentType);
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Nexor-Voice-Id', LOCKED_VOICE_ID);
    res.setHeader('X-Nexor-Model-Id', modelId);

    if (!upstream.body) {
      return res.status(502).json({ ok: false, error: 'ElevenLabs returned an empty audio stream.' });
    }

    const nodeStream = Readable.fromWeb(upstream.body);
    nodeStream.on('error', (streamErr) => {
      console.error('[NEXOR-TTS] Stream pipe error:', streamErr.message);
      if (!res.headersSent) {
        res.status(502).json({ ok: false, error: 'Audio stream interrupted.' });
      } else {
        res.end();
      }
    });
    nodeStream.pipe(res);
  } catch (err) {
    if (err.name === 'AbortError') {
      return;
    }
    return res.status(502).json({
      ok: false,
      error: `Upstream ElevenLabs streaming error: ${err.message}`
    });
  }
});

app.listen(PORT, () => {
  console.log(`[NEXOR-TTS] Secure ElevenLabs proxy listening on port ${PORT} (Voice: ${LOCKED_VOICE_ID})`);
});
