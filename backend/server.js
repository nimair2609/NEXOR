require('dotenv').config();

const express = require('express');
const { Readable } = require('stream');
const { SarvamAIClient } = require('sarvamai');

const app = express();
app.use(express.json({ limit: '128kb' }));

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

// Official Sarvam AI models for NEXOR (default: sarvam-105b-conversations for Hinglish/Hindi/English)
const SARVAM_DEFAULT_MODEL = 'sarvam-105b-conversations';
const ALLOWED_SARVAM_MODELS = new Set([
  'sarvam-105b-conversations',
  'sarvam-105b'
]);
const ALLOWED_CHAT_ROLES = new Set(['system', 'user', 'assistant']);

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
    console.error('[NEXOR-BACKEND] Failed to initialize firebase-admin App Check verifier:', err.message);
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

function getSarvamApiKey() {
  return (process.env.SARVAM_API_KEY || '').trim();
}

function sanitizeSarvamError(err) {
  const status = Number(err?.statusCode || err?.status || 0);
  const rawMsg = (err?.body?.error?.message || err?.body?.message || err?.message || 'Sarvam AI request failed')
    .toString()
    .replace(/sk[-_][0-9A-Za-z_-]{12,}/g, '[REDACTED]')
    .slice(0, 240);
  if (status === 401) {
    return { status: 401, message: 'Sarvam AI rejected SARVAM_API_KEY (HTTP 401). Verify backend/.env.' };
  }
  if (status === 403) {
    return { status: 403, message: rawMsg || 'Sarvam AI access denied (HTTP 403).' };
  }
  if (status === 429) {
    return { status: 429, message: rawMsg || 'Sarvam AI rate limit or quota exceeded (HTTP 429).' };
  }
  if (status >= 400 && status < 600) {
    return { status, message: rawMsg };
  }
  return { status: 502, message: `Failed to reach Sarvam AI: ${rawMsg}` };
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
    service: 'nexor-secure-backend',
    voiceId: LOCKED_VOICE_ID,
    apiKeyConfigured: getApiKey().length > 0,
    sarvamConfigured: getSarvamApiKey().length > 0,
    sarvamDefaultModel: SARVAM_DEFAULT_MODEL
  });
});

const VOICE_ID_REGEX = /^[A-Za-z0-9]{10,40}$/;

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
  if (!VOICE_ID_REGEX.test(requestedVoice)) {
    return res.status(400).json({
      ok: false,
      voiceId: LOCKED_VOICE_ID,
      error: 'Invalid voice_id format.'
    });
  }

  const startedAt = Date.now();
  try {
    const upstream = await fetch(`${ELEVENLABS_BASE_URL}/voices/${encodeURIComponent(requestedVoice)}`, {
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
        voiceId: requestedVoice,
        latencyMs,
        error: sanitizeUpstreamError(upstream.status, bodyText)
      });
    }

    const voiceData = JSON.parse(bodyText);
    return res.json({
      ok: true,
      voiceId: voiceData.voice_id || requestedVoice,
      voiceName: voiceData.name || 'NEXOR Voice',
      category: voiceData.category || 'custom',
      supportedModels: Array.from(ALLOWED_MODELS),
      latencyMs
    });
  } catch (err) {
    return res.status(502).json({
      ok: false,
      voiceId: requestedVoice,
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
  const requestedVoice = (body.voice_id || body.voiceId || LOCKED_VOICE_ID).toString().trim();
  if (!VOICE_ID_REGEX.test(requestedVoice)) {
    return res.status(400).json({
      ok: false,
      error: 'Invalid voice_id format.'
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
    const upstreamUrl = `${ELEVENLABS_BASE_URL}/text-to-speech/${encodeURIComponent(requestedVoice)}/stream?output_format=${encodeURIComponent(outputFormat)}&optimize_streaming_latency=${latencyParam}`;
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
    res.setHeader('X-Nexor-Voice-Id', requestedVoice);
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

// =============================================================================
// Sarvam AI Chat Completions & Connection Test Proxy (server-side SARVAM_API_KEY)
// =============================================================================

async function handleSarvamTest(req, res) {
  const apiKey = getSarvamApiKey();
  if (!apiKey) {
    return res.status(503).json({
      ok: false,
      provider: 'SARVAM',
      error: 'SARVAM_API_KEY is not configured in backend environment variables.'
    });
  }

  const requestedModel = (req.query?.model || req.body?.model || SARVAM_DEFAULT_MODEL).toString().trim();
  const model = ALLOWED_SARVAM_MODELS.has(requestedModel) ? requestedModel : SARVAM_DEFAULT_MODEL;
  const startedAt = Date.now();

  try {
    const client = new SarvamAIClient({ apiSubscriptionKey: apiKey });
    const response = await client.chat.completions({
      model,
      messages: [{ role: 'user', content: 'Say OK in one word.' }],
      max_tokens: 16
    });
    const latencyMs = Date.now() - startedAt;
    const reply = response?.choices?.[0]?.message?.content?.trim() || 'OK';
    return res.json({
      ok: true,
      provider: 'SARVAM',
      model,
      latencyMs,
      reply
    });
  } catch (err) {
    const latencyMs = Date.now() - startedAt;
    const sanitized = sanitizeSarvamError(err);
    return res.status(sanitized.status).json({
      ok: false,
      provider: 'SARVAM',
      model,
      latencyMs,
      error: sanitized.message
    });
  }
}

app.get('/api/ai/test', verifyAppCheckIfRequired, handleSarvamTest);
app.post('/api/ai/test', verifyAppCheckIfRequired, handleSarvamTest);

app.post('/api/ai/chat', verifyAppCheckIfRequired, async (req, res) => {
  const apiKey = getSarvamApiKey();
  if (!apiKey) {
    return res.status(503).json({
      ok: false,
      provider: 'SARVAM',
      error: 'SARVAM_API_KEY is not configured in backend environment variables.'
    });
  }

  const body = req.body || {};
  const requestedModel = typeof body.model === 'string' ? body.model.trim() : SARVAM_DEFAULT_MODEL;
  const model = ALLOWED_SARVAM_MODELS.has(requestedModel) ? requestedModel : SARVAM_DEFAULT_MODEL;

  const rawMessages = Array.isArray(body.messages) ? body.messages : [];
  if (rawMessages.length === 0 || rawMessages.length > 24) {
    return res.status(400).json({
      ok: false,
      error: 'messages must be a non-empty array with at most 24 turns.'
    });
  }

  const sanitizedMessages = [];
  for (const item of rawMessages) {
    const role = typeof item?.role === 'string' ? item.role.trim().toLowerCase() : '';
    const content = typeof item?.content === 'string' ? item.content.trim() : '';
    if (!ALLOWED_CHAT_ROLES.has(role) || !content) {
      return res.status(400).json({
        ok: false,
        error: 'Each message must include a valid role (system, user, assistant) and non-empty content.'
      });
    }
    sanitizedMessages.push({
      role,
      content: content.slice(0, 8000)
    });
  }

  const temperature = Number.isFinite(body.temperature)
    ? Math.min(Math.max(Number(body.temperature), 0), 1.5)
    : 0.7;
  const maxTokens = Number.isInteger(body.max_tokens)
    ? Math.min(Math.max(body.max_tokens, 16), 2048)
    : 450;

  const startedAt = Date.now();
  try {
    const client = new SarvamAIClient({ apiSubscriptionKey: apiKey });
    const response = await client.chat.completions({
      model,
      messages: sanitizedMessages,
      temperature,
      max_tokens: maxTokens
    });
    const reply = response?.choices?.[0]?.message?.content?.trim() || '';
    if (!reply) {
      return res.status(502).json({
        ok: false,
        provider: 'SARVAM',
        model,
        error: 'Sarvam AI returned an empty response.'
      });
    }
    return res.json({
      ok: true,
      provider: 'SARVAM',
      model,
      latencyMs: Date.now() - startedAt,
      reply,
      usage: response?.usage || null
    });
  } catch (err) {
    const sanitized = sanitizeSarvamError(err);
    return res.status(sanitized.status).json({
      ok: false,
      provider: 'SARVAM',
      model,
      latencyMs: Date.now() - startedAt,
      error: sanitized.message
    });
  }
});

// =============================================================================
// Sarvam AI Bulbul TTS Proxy (server-side SARVAM_API_KEY, English / Hindi / Bengali)
// =============================================================================

const ALLOWED_SARVAM_TTS_LANGS = new Set(['en-IN', 'hi-IN', 'bn-IN']);
const ALLOWED_SARVAM_TTS_SPEAKERS = new Set([
  'anushka', 'abhilash', 'manisha', 'vidya', 'arya', 'karun', 'hitesh',
  'meera', 'pavithra', 'maitreyi', 'arvind', 'amol', 'amartya'
]);

app.post('/api/tts/sarvam', verifyAppCheckIfRequired, async (req, res) => {
  const apiKey = getSarvamApiKey();
  if (!apiKey) {
    return res.status(503).json({
      ok: false,
      provider: 'SARVAM_TTS',
      error: 'SARVAM_API_KEY is not configured in backend environment variables.'
    });
  }

  const body = req.body || {};
  const text = typeof body.text === 'string' ? body.text.trim() : '';
  if (!text) {
    return res.status(400).json({ ok: false, error: 'text must be a non-empty string.' });
  }
  if (text.length > 1500) {
    return res.status(400).json({ ok: false, error: 'text exceeds 1500 characters limit for Sarvam TTS.' });
  }

  const rawLang = typeof body.language === 'string' ? body.language.trim() : 'en-IN';
  const targetLang = ALLOWED_SARVAM_TTS_LANGS.has(rawLang) ? rawLang : 'en-IN';

  const rawSpeaker = typeof body.speaker === 'string' ? body.speaker.trim().toLowerCase() : 'anushka';
  const speaker = ALLOWED_SARVAM_TTS_SPEAKERS.has(rawSpeaker) ? rawSpeaker : 'anushka';

  const pace = Number.isFinite(body.pace)
    ? Math.min(Math.max(Number(body.pace), 0.5), 1.8)
    : 1.0;

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 20000);
  req.on('close', () => {
    clearTimeout(timeout);
    if (!res.writableEnded) controller.abort();
  });

  try {
    const upstream = await fetch('https://api.sarvam.ai/text-to-speech', {
      method: 'POST',
      headers: {
        'api-subscription-key': apiKey,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        inputs: [text],
        target_language_code: targetLang,
        speaker,
        model: 'bulbul:v2',
        pace,
        enable_preprocessing: true
      }),
      signal: controller.signal
    });
    clearTimeout(timeout);

    if (!upstream.ok) {
      const errText = await upstream.text();
      return res.status(upstream.status).json({
        ok: false,
        provider: 'SARVAM_TTS',
        error: sanitizeUpstreamError(upstream.status, errText)
      });
    }

    const data = await upstream.json();
    const b64Audio = Array.isArray(data?.audios) ? data.audios[0] : null;
    if (!b64Audio || typeof b64Audio !== 'string') {
      return res.status(502).json({
        ok: false,
        provider: 'SARVAM_TTS',
        error: 'Sarvam TTS returned no audio payload.'
      });
    }

    const audioBuffer = Buffer.from(b64Audio, 'base64');
    res.status(200);
    res.setHeader('Content-Type', 'audio/wav');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Nexor-Tts-Provider', 'SARVAM_BULBUL_V2');
    res.setHeader('X-Nexor-Language', targetLang);
    return res.send(audioBuffer);
  } catch (err) {
    clearTimeout(timeout);
    if (err.name === 'AbortError') return;
    return res.status(502).json({
      ok: false,
      provider: 'SARVAM_TTS',
      error: `Sarvam TTS proxy error: ${err.message}`
    });
  }
});

app.listen(PORT, () => {
  console.log(`[NEXOR-BACKEND] Secure AI & ElevenLabs proxy listening on port ${PORT} (Default Voice: ${LOCKED_VOICE_ID}, Default AI: ${SARVAM_DEFAULT_MODEL})`);
});
