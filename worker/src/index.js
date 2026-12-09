const ALLOWED_ORIGINS = [
  'https://tejasv2005.github.io',
  'http://localhost:8765',
  'http://127.0.0.1:8765',
];

const MAX_ENTRIES = 400;
const MAX_VALUE_BYTES = 256 * 1024;

function corsHeaders(request) {
  const origin = request.headers.get('Origin') || '';
  const allowed = ALLOWED_ORIGINS.includes(origin);
  return {
    'Access-Control-Allow-Origin': allowed ? origin : ALLOWED_ORIGINS[0],
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    'Access-Control-Max-Age': '86400',
    'Vary': 'Origin',
  };
}

function json(body, status, headers) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...headers, 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });
}

function isAuthorized(request, env) {
  const header = request.headers.get('Authorization') || '';
  const token = header.startsWith('Bearer ') ? header.slice(7) : '';
  return Boolean(env.SYNC_TOKEN) && token.length > 0 && token === env.SYNC_TOKEN;
}

function safeKey(key) {
  return typeof key === 'string'
    && key.length > 0
    && key.length <= 120
    && (key.startsWith('jaipur-') || key.startsWith('chk-'));
}

export default {
  async fetch(request, env) {
    const cors = corsHeaders(request);
    const url = new URL(request.url);

    if (request.method === 'OPTIONS') {
      return new Response(null, { status: 204, headers: cors });
    }

    if (!isAuthorized(request, env)) {
      return json({ error: 'unauthorized' }, 401, cors);
    }

    if (url.pathname === '/api/ping' && request.method === 'GET') {
      return json({ ok: true, time: Date.now() }, 200, cors);
    }

    if (url.pathname === '/api/state' && request.method === 'GET') {
      const rows = await env.DB.prepare('SELECT key, value, updated_at FROM kv').all();
      return json({
        entries: rows.results.map((r) => ({ key: r.key, value: r.value, updatedAt: r.updated_at })),
      }, 200, cors);
    }

    if (url.pathname === '/api/sync' && request.method === 'POST') {
      let body;
      try {
        body = await request.json();
      } catch (e) {
        return json({ error: 'bad json' }, 400, cors);
      }

      const incoming = Array.isArray(body && body.entries) ? body.entries.slice(0, MAX_ENTRIES) : [];
      const upsert = env.DB.prepare(
        `INSERT INTO kv (key, value, updated_at) VALUES (?, ?, ?)
         ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at
         WHERE excluded.updated_at > kv.updated_at`
      );

      const statements = [];
      for (const entry of incoming) {
        if (!entry || !safeKey(entry.key)) continue;
        const updatedAt = Number(entry.updatedAt);
        if (!Number.isFinite(updatedAt) || updatedAt <= 0) continue;

        if (entry.deleted === true) {
          statements.push(upsert.bind(entry.key, null, updatedAt));
          continue;
        }
        if (typeof entry.value !== 'string') continue;
        if (entry.value.length > MAX_VALUE_BYTES) continue;
        statements.push(upsert.bind(entry.key, entry.value, updatedAt));
      }

      if (statements.length) {
        for (let i = 0; i < statements.length; i += 50) {
          await env.DB.batch(statements.slice(i, i + 50));
        }
      }

      const rows = await env.DB.prepare('SELECT key, value, updated_at FROM kv').all();
      return json({
        entries: rows.results.map((r) => ({ key: r.key, value: r.value, updatedAt: r.updated_at })),
      }, 200, cors);
    }

    return json({ error: 'not found' }, 404, cors);
  },
};
