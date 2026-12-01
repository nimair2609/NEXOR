/**
 * Netlify Function v2: Secure ElevenLabs Streaming TTS Proxy for NEXOR
 *
 * Environment variables (configure in Netlify Dashboard -> Site configuration -> Environment variables):
 *   ELEVENLABS_API_KEY   (required)
 *   ELEVENLABS_ALLOWED_ORIGINS (optional, comma-separated)
 *   NEXOR_PROXY_TOKEN    (optional shared client header token if you restrict access)
 *
 * Supported routes:
 *   GET  /.netlify/functions/elevenlabs          -> Health check (no secrets exposed)
 *   GET  /.netlify/functions/elevenlabs?action=test&voice_id=... -> Verify voice metadata
 *   POST /.netlify/functions/elevenlabs          -> Stream MP3 TTS audio back to Android
 */

const ELEVENLABS_BASE_URL = 'https://api.elevenlabs.io/v1';
const DEFAULT_VOICE_ID = 'P1bg08DkjqiVEzOn76yG';
const MAX_BODY_BYTES = 32 * 1024;
const MAX_TEXT_LENGTH = 2500;
const UPSTREAM_TIMEOUT_MS = 25_000;

const ALLOWED_MODELS = new Set([
  'eleven_multilingual_v2',
  'eleven_flash_v2_5',
  'eleven_turbo_v2_5',
  'eleven_monolingual_v1'
]);

const ALLOWED_OUTPUT_FORMATS = new Set([
  'mp3_44100_128',
  'mp3_22050_32',
  'pcm_24000',
  'pcm_16000'
]);

const VOICE_ID_REGEX = /^[A-Za-z0-9]{10,40}$/;

// Best-effort per-instance sliding window rate limit (30 requests / 60s per client IP)
const RATE_WINDOW_MS = 60_000;
const RATE_MAX_REQUESTS = 30;
const rateBuckets = new Map();

function checkRateLimit(clientIp) {
  const now = Date.now();
  const key = clientIp || 'unknown';
  const timestamps = (rateBuckets.get(key) || []).filter((ts) => now - ts < RATE_WINDOW_MS);
  if (timestamps.length >= RATE_MAX_REQUESTS) {
    rateBuckets.set(key, timestamps);
    return false;
  }
  timestamps.push(now);
  rateBuckets.set(key, timestamps);
  if (rateBuckets.size > 500) {
    // Prune stale buckets periodically
    for (const [k, list] of rateBuckets.entries()) {
      if (!list.length || now - list[list.length - 1] >= RATE_WINDOW_MS) {
        rateBuckets.delete(k);
      }
    }
  }
  return true;
}

function jsonResponse(status, payload) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store'
    }
  });
}

function getApiKey() {
  return (process.env.ELEVENLABS_API_KEY || '').trim();
}

function sanitizeUpstreamError(status, rawBody, voiceId) {
  let detail = '';
  try {
    const parsed = JSON.parse(rawBody);
    detail = parsed?.detail?.message || parsed?.detail || parsed?.message || parsed?.error || '';
  } catch (_) {
    detail = (rawBody || '').slice(0, 200);
  }
  detail = String(detail).replace(/xi-[A-Za-z0-9_-]{8,}/gi, '[REDACTED]').trim();

  switch (status) {
    case 401:
      return 'ElevenLabs rejected server authentication (HTTP 401). Verify ELEVENLABS_API_KEY in Netlify.';
    case 403:
      return detail || 'ElevenLabs access denied for this voice or output format (HTTP 403).';
    case 404:
      return `Voice ID ${voiceId} was not found in the configured ElevenLabs account (HTTP 404).`;
    case 422:
      return detail || 'Invalid ElevenLabs synthesis payload (HTTP 422).';
    case 429:
      return detail || 'ElevenLabs quota or rate limit exceeded (HTTP 429).';
    default:
      return detail || `ElevenLabs returned HTTP ${status}.`;
  }
}

export default async (request) => {
  const method = request.method.toUpperCase();
  const url = new URL(request.url);
  const action = (url.searchParams.get('action') || '').trim().toLowerCase();
  const apiKey = getApiKey();

  if (method === 'OPTIONS') {
    return new Response(null, {
      status: 204,
      headers: {
        'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
        'Access-Control-Allow-Headers': 'Content-Type, X-Firebase-AppCheck, X-Nexor-Token',
        'Cache-Control': 'no-store'
      }
    });
  }

  // Health check route (never exposes secrets)
  if (method === 'GET' && action !== 'test') {
    return jsonResponse(200, {
      ok: true,
      service: 'nexor-elevenlabs-netlify-proxy',
      apiKeyConfigured: apiKey.length > 0,
      defaultVoiceId: DEFAULT_VOICE_ID,
      supportedModels: Array.from(ALLOWED_MODELS),
      supportedOutputFormats: Array.from(ALLOWED_OUTPUT_FORMATS)
    });
  }

  // Optional shared token gate if operator configures NEXOR_PROXY_TOKEN
  const requiredToken = (process.env.NEXOR_PROXY_TOKEN || '').trim();
  if (requiredToken) {
    const provided = (request.headers.get('x-nexor-token') || '').trim();
    if (provided !== requiredToken) {
      return jsonResponse(403, { ok: false, error: 'Unauthorized proxy client token.' });
    }
  }

  const clientIp =
    request.headers.get('x-nf-client-connection-ip') ||
    request.headers.get('x-forwarded-for')?.split(',')[0]?.trim() ||
    'unknown';
  if (!checkRateLimit(clientIp)) {
    return jsonResponse(429, { ok: false, error: 'Rate limit exceeded. Please wait a moment and retry.' });
  }

  if (!apiKey) {
    return jsonResponse(503, {
      ok: false,
      error: 'ELEVENLABS_API_KEY is not configured in Netlify environment variables.'
    });
  }

  // Voice verification test route
  if (method === 'GET' && action === 'test') {
    const voiceId = (url.searchParams.get('voice_id') || url.searchParams.get('voiceId') || DEFAULT_VOICE_ID).trim();
    if (!VOICE_ID_REGEX.test(voiceId)) {
      return jsonResponse(400, { ok: false, error: 'Invalid voice_id format.' });
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), UPSTREAM_TIMEOUT_MS);
    const startedAt = Date.now();

    try {
      const upstream = await fetch(`${ELEVENLABS_BASE_URL}/voices/${encodeURIComponent(voiceId)}`, {
        method: 'GET',
        headers: {
          'xi-api-key': apiKey,
          Accept: 'application/json'
        },
        signal: controller.signal
      });
      const bodyText = await upstream.text();
      const latencyMs = Date.now() - startedAt;

      if (!upstream.ok) {
        return jsonResponse(upstream.status, {
          ok: false,
          voiceId,
          latencyMs,
          error: sanitizeUpstreamError(upstream.status, bodyText, voiceId)
        });
      }

      const data = JSON.parse(bodyText);
      return jsonResponse(200, {
        ok: true,
        voiceId: data.voice_id || voiceId,
        voiceName: data.name || 'NEXOR Voice',
        category: data.category || 'custom',
        supportedModels: Array.from(ALLOWED_MODELS),
        latencyMs
      });
    } catch (err) {
      const status = err?.name === 'AbortError' ? 504 : 502;
      return jsonResponse(status, {
        ok: false,
        voiceId,
        error: err?.name === 'AbortError'
          ? 'Upstream ElevenLabs voice check timed out.'
          : 'Failed to reach ElevenLabs API.'
      });
    } finally {
      clearTimeout(timer);
    }
  }

  if (method !== 'POST') {
    return jsonResponse(405, { ok: false, error: 'Method not allowed. Use GET or POST.' });
  }

  // Validate request payload size before JSON parse
  const contentLength = Number(request.headers.get('content-length') || '0');
  if (Number.isFinite(contentLength) && contentLength > MAX_BODY_BYTES) {
    return jsonResponse(413, { ok: false, error: 'Request payload exceeds 32 KB limit.' });
  }

  let rawBodyText = '';
  try {
    rawBodyText = await request.text();
  } catch (_) {
    return jsonResponse(400, { ok: false, error: 'Unable to read request body.' });
  }

  if (Buffer.byteLength(rawBodyText, 'utf8') > MAX_BODY_BYTES) {
    return jsonResponse(413, { ok: false, error: 'Request payload exceeds 32 KB limit.' });
  }

  let body;
  try {
    body = JSON.parse(rawBodyText || '{}');
  } catch (_) {
    return jsonResponse(400, { ok: false, error: 'Invalid JSON request body.' });
  }

  const text = typeof body.text === 'string' ? body.text.trim() : '';
  if (!text) {
    return jsonResponse(400, { ok: false, error: 'text must be a non-empty string.' });
  }
  if (text.length > MAX_TEXT_LENGTH) {
    return jsonResponse(400, { ok: false, error: `text exceeds ${MAX_TEXT_LENGTH} character limit.` });
  }

  const voiceId = String(body.voiceId || body.voice_id || DEFAULT_VOICE_ID).trim();
  if (!VOICE_ID_REGEX.test(voiceId)) {
    return jsonResponse(400, { ok: false, error: 'Invalid voiceId format.' });
  }

  const requestedModel = String(body.modelId || body.model_id || 'eleven_multilingual_v2').trim();
  if (!ALLOWED_MODELS.has(requestedModel)) {
    return jsonResponse(400, {
      ok: false,
      error: `Unsupported modelId '${requestedModel}'. Supported: ${Array.from(ALLOWED_MODELS).join(', ')}`
    });
  }

  const outputFormat = ALLOWED_OUTPUT_FORMATS.has(body.output_format || body.outputFormat)
    ? (body.output_format || body.outputFormat)
    : 'mp3_44100_128';

  const rawLatency = Number(body.optimize_streaming_latency);
  const latencyParam = Number.isInteger(rawLatency) ? Math.min(Math.max(rawLatency, 0), 4) : 3;

  const rawSettings = body.voice_settings || body.voiceSettings;
  const voiceSettings = rawSettings && typeof rawSettings === 'object'
    ? {
        stability: Number.isFinite(rawSettings.stability) ? Math.min(Math.max(Number(rawSettings.stability), 0), 1) : 0.5,
        similarity_boost: Number.isFinite(rawSettings.similarity_boost) ? Math.min(Math.max(Number(rawSettings.similarity_boost), 0), 1) : 0.78,
        style: Number.isFinite(rawSettings.style) ? Math.min(Math.max(Number(rawSettings.style), 0), 1) : 0.2,
        use_speaker_boost: rawSettings.use_speaker_boost !== false
      }
    : {
        stability: 0.5,
        similarity_boost: 0.78,
        style: 0.2,
        use_speaker_boost: true
      };

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), UPSTREAM_TIMEOUT_MS);

  try {
    const upstreamUrl = `${ELEVENLABS_BASE_URL}/text-to-speech/${encodeURIComponent(voiceId)}/stream?output_format=${encodeURIComponent(outputFormat)}&optimize_streaming_latency=${latencyParam}`;
    const upstream = await fetch(upstreamUrl, {
      method: 'POST',
      headers: {
        'xi-api-key': apiKey,
        'Content-Type': 'application/json',
        Accept: outputFormat.startsWith('pcm_') ? 'audio/pcm' : 'audio/mpeg'
      },
      body: JSON.stringify({
        text,
        model_id: requestedModel,
        voice_settings: voiceSettings
      }),
      signal: controller.signal
    });

    if (!upstream.ok) {
      const errBody = await upstream.text();
      return jsonResponse(upstream.status, {
        ok: false,
        error: sanitizeUpstreamError(upstream.status, errBody, voiceId)
      });
    }

    if (!upstream.body) {
      return jsonResponse(502, { ok: false, error: 'ElevenLabs returned an empty audio stream.' });
    }

    const contentType = upstream.headers.get('content-type') || (outputFormat.startsWith('pcm_') ? 'audio/pcm' : 'audio/mpeg');
    return new Response(upstream.body, {
      status: 200,
      headers: {
        'Content-Type': contentType,
        'Cache-Control': 'no-store',
        'X-Nexor-Voice-Id': voiceId,
        'X-Nexor-Model-Id': requestedModel
      }
    });
  } catch (err) {
    const status = err?.name === 'AbortError' ? 504 : 502;
    return jsonResponse(status, {
      ok: false,
      error: err?.name === 'AbortError'
        ? 'ElevenLabs synthesis timed out.'
        : 'Upstream ElevenLabs streaming error.'
    });
  } finally {
    clearTimeout(timer);
  }
};
