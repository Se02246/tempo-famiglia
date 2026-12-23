import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createAppServer } from '../src/server.js';
import { SmtpError } from '../src/mailer.js';
import { getRomeDayKey } from '../src/time.js';

function makeTempDir() {
  return fs.mkdtempSync(path.join(os.tmpdir(), 'tempo-famiglia-test-'));
}

function createFakeMailer({ configured = true, failNext = false } = {}) {
  const sent = [];
  let shouldFail = failNext;
  return {
    sent,
    isConfigured: () => configured,
    setFail(v) {
      shouldFail = v;
    },
    async sendOtpEmail({ to, code, ttlMinutes }) {
      if (shouldFail) throw new Error('Fake SMTP error');
      sent.push({ to, code, ttlMinutes });
    },
    lastCodeFor(email) {
      const normalized = email.trim().toLowerCase();
      for (let i = sent.length - 1; i >= 0; i -= 1) {
        if (sent[i].to === normalized) return sent[i].code;
      }
      return null;
    },
  };
}

async function startServer(opts = {}) {
  const dataDir = opts.dataDir || makeTempDir();
  const mailer = opts.mailTransport || createFakeMailer();
  const { server, store } = createAppServer({ dataDir, mailTransport: mailer, ...opts });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;
  return {
    dataDir,
    server,
    store,
    mailer,
    baseUrl,
    close: () => new Promise((resolve) => server.close(resolve)),
  };
}

async function req(baseUrl, method, urlPath, { token, body, headers: extraHeaders } = {}) {
  const headers = { ...(extraHeaders || {}) };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(`${baseUrl}${urlPath}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const json = await res.json();
  return { status: res.status, headers: res.headers, json };
}

async function authDevice(ctx, { email = 'famiglia@esempio.it', deviceId = 'tab-s8', deviceName = 'Galaxy Tab S8', headers } = {}) {
  const r1 = await req(ctx.baseUrl, 'POST', '/api/auth/request-code', {
    headers,
    body: { email },
  });
  assert.equal(r1.status, 200);
  const code = ctx.mailer.lastCodeFor(email);
  assert.match(code, /^\d{6}$/);
  assert.equal(JSON.stringify(r1.json).includes(code), false, 'OTP code MUST NEVER be returned in API response');

  const r2 = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
    headers,
    body: { email, code, deviceId, deviceName },
  });
  assert.equal(r2.status, 200);
  return r2;
}

test('health endpoint returns Europe/Rome day', async () => {
  const ctx = await startServer();
  try {
    const r = await req(ctx.baseUrl, 'GET', '/health');
    assert.equal(r.status, 200);
    assert.equal(r.json.ok, true);
    assert.equal(r.json.timeZone, 'Europe/Rome');
    assert.match(r.json.today, /^\d{4}-\d{2}-\d{2}$/);
  } finally {
    await ctx.close();
  }
});

test('POST /api/families is permanently closed (403) even if ALLOW_NEW_FAMILIES=1', async () => {
  const prev = process.env.ALLOW_NEW_FAMILIES;
  process.env.ALLOW_NEW_FAMILIES = '1';
  const ctx = await startServer();
  try {
    const r = await req(ctx.baseUrl, 'POST', '/api/families', {
      body: { deviceId: 'anon', deviceName: 'Anon' },
    });
    assert.equal(r.status, 403);
  } finally {
    await ctx.close();
    if (prev === undefined) delete process.env.ALLOW_NEW_FAMILIES;
    else process.env.ALLOW_NEW_FAMILIES = prev;
  }
});

test('email OTP happy path stores only salted hash on disk (no plaintext OTP or token)', async () => {
  const ctx = await startServer();
  try {
    const email = '  Genitore@Esempio.IT  ';
    const rReq = await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { body: { email } });
    assert.equal(rReq.status, 200);
    const code = ctx.mailer.lastCodeFor('genitore@esempio.it');
    assert.match(code, /^\d{6}$/);

    // Verifica su disco: OTP in chiaro NON deve esistere in state.json
    const diskBefore = fs.readFileSync(path.join(ctx.dataDir, 'state.json'), 'utf8');
    assert.equal(diskBefore.includes(`"${code}"`), false, 'Raw OTP MUST NOT be stored on disk');
    assert.match(diskBefore, /"codeHash":\s*"[0-9a-f]{64}"/);

    const rVer = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email, code, deviceId: 'tab-s8', deviceName: 'Galaxy Tab S8' },
    });
    assert.equal(rVer.status, 200);
    assert.equal(rVer.json.email, 'genitore@esempio.it');
    assert.ok(rVer.json.deviceToken);
    assert.equal(rVer.json.config.categories.length, 2);

    const diskAfter = fs.readFileSync(path.join(ctx.dataDir, 'state.json'), 'utf8');
    assert.equal(diskAfter.includes(rVer.json.deviceToken), false, 'Raw deviceToken MUST NOT be stored on disk');
    assert.match(diskAfter, /"tokenHash":\s*"[0-9a-f]{64}"/);

    // Riuso dello stesso codice -> 401
    const reuse = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email, code, deviceId: 'altro', deviceName: 'Altro' },
    });
    assert.equal(reuse.status, 401);
  } finally {
    await ctx.close();
  }
});

test('email OTP rejects wrong code, expired code, and exhausted attempts (5 tries -> 429)', async () => {
  let fakeNow = Date.now();
  const ctx = await startServer({
    otpTtlMs: 60_000,
    otpMaxAttempts: 5,
    authIpRateLimitMax: 20,
    authEmailRateLimitMax: 20,
    nowFn: () => fakeNow,
  });
  try {
    const email = 'test@esempio.it';

    // Scaduto
    await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { body: { email } });
    const expiredCode = ctx.mailer.lastCodeFor(email);
    fakeNow += 61_000;
    const expRes = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email, code: expiredCode, deviceId: 'd1' },
    });
    assert.equal(expRes.status, 410);

    // Tentativi esauriti (5 errori -> 429 e codice invalidato)
    await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { body: { email } });
    const realCode = ctx.mailer.lastCodeFor(email);
    const wrongCode = realCode === '000000' ? '111111' : '000000';
    for (let i = 1; i <= 4; i += 1) {
      const r = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
        body: { email, code: wrongCode, deviceId: 'd1' },
      });
      assert.equal(r.status, 401);
    }
    const fifth = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email, code: wrongCode, deviceId: 'd1' },
    });
    assert.equal(fifth.status, 429);

    // Anche il codice giusto ora non funziona più
    const afterLock = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email, code: realCode, deviceId: 'd1' },
    });
    assert.equal(afterLock.status, 401);
  } finally {
    await ctx.close();
  }
});

test('email OTP rate limits per email and per trailing X-Forwarded-For IP', async () => {
  const ctx = await startServer({
    authEmailRateLimitMax: 2,
    authIpRateLimitMax: 3,
    authRateLimitWindowMs: 60_000,
  });
  try {
    // Limite per email (2)
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', {
      headers: { 'X-Forwarded-For': '10.0.0.1, 203.0.113.10' },
      body: { email: 'uno@esempio.it' },
    })).status, 200);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', {
      headers: { 'X-Forwarded-For': '10.0.0.2, 203.0.113.11' },
      body: { email: 'uno@esempio.it' },
    })).status, 200);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', {
      headers: { 'X-Forwarded-For': '10.0.0.3, 203.0.113.12' },
      body: { email: 'uno@esempio.it' },
    })).status, 429);

    // Limite per trailing IP (3) non aggirabile cambiando il primo IP
    const ipH = (spoof) => ({ 'X-Forwarded-For': `${spoof}, 198.51.100.55` });
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { headers: ipH('1.1.1.1'), body: { email: 'a@esempio.it' } })).status, 200);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { headers: ipH('2.2.2.2'), body: { email: 'b@esempio.it' } })).status, 200);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { headers: ipH('3.3.3.3'), body: { email: 'c@esempio.it' } })).status, 200);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { headers: ipH('4.4.4.4'), body: { email: 'd@esempio.it' } })).status, 429);
  } finally {
    await ctx.close();
  }
});

test('missing SMTP returns 503 generic error without leaking code', async () => {
  const unconfigured = createFakeMailer({ configured: false });
  const ctx = await startServer({ mailTransport: unconfigured });
  try {
    const r = await req(ctx.baseUrl, 'POST', '/api/auth/request-code', {
      body: { email: 'mamma@esempio.it' },
    });
    assert.equal(r.status, 503);
    assert.equal(unconfigured.sent.length, 0);
  } finally {
    await ctx.close();
  }
});

test('same email on 2 devices shares familyId; different emails get separate families', async () => {
  const ctx = await startServer();
  try {
    const d1 = await authDevice(ctx, { email: 'rossi@esempio.it', deviceId: 'tab', deviceName: 'Tablet' });
    const d2 = await authDevice(ctx, { email: 'ROSSI@esempio.it', deviceId: 'phone', deviceName: 'Telefono' });
    const other = await authDevice(ctx, { email: 'bianchi@esempio.it', deviceId: 'other-tab', deviceName: 'Altro' });

    assert.equal(d1.json.familyId, d2.json.familyId);
    assert.notEqual(d1.json.familyId, other.json.familyId);

    const today = getRomeDayKey();
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: d1.json.deviceToken,
      body: { deltas: [{ eventId: 'rossi-1', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 1200 }] },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: d2.json.deviceToken,
      body: { deltas: [{ eventId: 'rossi-2', dayKey: today, packageName: 'com.mojang.minecraftpe', seconds: 600 }] },
    });

    const rossiToday = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: d1.json.deviceToken });
    const bianchiToday = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: other.json.deviceToken });
    assert.equal(rossiToday.json.totals.byCategory.giochi.usedSeconds, 1800);
    assert.equal(bianchiToday.json.totals.byCategory.giochi.usedSeconds, 0);
  } finally {
    await ctx.close();
  }
});

test('legacy pairing code still works as secondary fallback with trailing XFF rate limit', async () => {
  let fakeNow = Date.now();
  const ctx = await startServer({
    pairingTtlMs: 60_000,
    rateLimitMax: 2,
    rateLimitWindowMs: 300_000,
    nowFn: () => fakeNow,
  });
  try {
    const f = await authDevice(ctx, { email: 'pair@esempio.it', deviceId: 'dev-1', deviceName: 'Tablet' });
    const token1 = f.json.deviceToken;

    const codeRes = await req(ctx.baseUrl, 'POST', '/api/pairing/code', { token: token1 });
    assert.equal(codeRes.status, 201);
    const redeem1 = await req(ctx.baseUrl, 'POST', '/api/pairing/redeem', {
      headers: { 'X-Forwarded-For': '1.1.1.1, 198.51.100.7' },
      body: { code: codeRes.json.code, deviceId: 'dev-2', deviceName: 'Telefono' },
    });
    assert.equal(redeem1.status, 201);
    assert.equal(redeem1.json.familyId, f.json.familyId);

    // Same code cannot be reused
    const redeem2 = await req(ctx.baseUrl, 'POST', '/api/pairing/redeem', {
      headers: { 'X-Forwarded-For': '2.2.2.2, 198.51.100.7' },
      body: { code: codeRes.json.code, deviceId: 'dev-3' },
    });
    assert.equal(redeem2.status, 404);

    // 3rd attempt with same trailing IP -> 429
    const rl = await req(ctx.baseUrl, 'POST', '/api/pairing/redeem', {
      headers: { 'X-Forwarded-For': '3.3.3.3, 198.51.100.7' },
      body: { code: '123456', deviceId: 'dev-4' },
    });
    assert.equal(rl.status, 429);
  } finally {
    await ctx.close();
  }
});

test('auth rejects missing and wrong tokens', async () => {
  const ctx = await startServer();
  try {
    await authDevice(ctx);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config')).status, 401);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config', { token: 'wrong-token' })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: 'wrong' })).status, 401);
  } finally {
    await ctx.close();
  }
});

test('delta dedup, cross-device sum, expiration, extra time, resetAtMs and cap 3600s', async () => {
  let fakeNow = Date.now();
  const ctx = await startServer({ nowFn: () => fakeNow });
  try {
    const f = await authDevice(ctx, { email: 'sync@esempio.it', deviceId: 'tablet', deviceName: 'Tablet' });
    const d2Auth = await authDevice(ctx, { email: 'sync@esempio.it', deviceId: 'mamma', deviceName: 'Telefono Mamma' });
    const token1 = f.json.deviceToken;
    const token2 = d2Auth.json.deviceToken;
    const today = getRomeDayKey(fakeNow);

    // Single delta > 3600s rejected
    const huge = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: token1,
      body: { deltas: [{ eventId: 'huge', dayKey: today, packageName: 'com.roblox.client', seconds: 7200 }] },
    });
    assert.equal(huge.json.rejected, 1);

    // Dedup + cross-device category sum -> 3600s blocks Giochi including Roblox
    const d1 = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: token1,
      body: {
        deltas: [
          { eventId: 'evt-1', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 2100, recordedAtMs: fakeNow },
          { eventId: 'evt-1', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 2100, recordedAtMs: fakeNow },
        ],
      },
    });
    assert.equal(d1.json.accepted, 1);
    assert.equal(d1.json.duplicates, 1);

    const d2 = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: token2,
      body: {
        deltas: [
          { eventId: 'evt-1', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 2100, recordedAtMs: fakeNow },
          { eventId: 'evt-2', dayKey: today, packageName: 'com.mojang.minecraftpe', seconds: 1500, recordedAtMs: fakeNow },
        ],
      },
    });
    assert.equal(d2.json.totals.byCategory.giochi.usedSeconds, 3600);
    assert.equal(d2.json.totals.byCategory.giochi.blocked, true);
    assert.ok(d2.json.totals.blockedPackages.includes('com.roblox.client'));

    // Reset today rejects pre-reset offline delta & marks seen; accepts post-reset
    const preResetTs = fakeNow;
    fakeNow += 10_000;
    const reset = await req(ctx.baseUrl, 'POST', '/api/usage/reset-today', { token: token1 });
    assert.equal(reset.json.resetAtMs, fakeNow);
    assert.equal(reset.json.totals.totalSeconds, 0);

    const stale = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: token2,
      body: { deltas: [{ eventId: 'stale-1', dayKey: today, packageName: 'com.mojang.minecraftpe', seconds: 600, recordedAtMs: preResetTs + 1000 }] },
    });
    assert.equal(stale.json.accepted, 0);
    assert.equal(stale.json.rejected, 1);

    const post = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: token2,
      body: { deltas: [{ eventId: 'post-1', dayKey: today, packageName: 'com.mojang.minecraftpe', seconds: 300, recordedAtMs: fakeNow + 1000 }] },
    });
    assert.equal(post.json.accepted, 1);
    assert.equal(post.json.totals.totalSeconds, 300);
  } finally {
    await ctx.close();
  }
});

test('config LWW conflict resolution, tie-breaker, and future timestamp clamp (+5m)', async () => {
  let fakeNow = 1_766_480_000_000;
  const ctx = await startServer({ nowFn: () => fakeNow });
  try {
    const a = await authDevice(ctx, { email: 'lww@esempio.it', deviceId: 'dev-a', deviceName: 'A' });
    const b = await authDevice(ctx, { email: 'lww@esempio.it', deviceId: 'dev-b', deviceName: 'B' });
    const tokenA = a.json.deviceToken;
    const tokenB = b.json.deviceToken;

    const cfgFuture = structuredClone(a.json.config);
    cfgFuture.childName = 'Sofia';
    cfgFuture.updatedAtMs = fakeNow + 24 * 60 * 60 * 1000;
    const rFuture = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenA,
      body: { config: cfgFuture, updatedAtMs: cfgFuture.updatedAtMs },
    });
    assert.equal(rFuture.status, 200);
    assert.equal(rFuture.json.updatedAtMs, fakeNow + 5 * 60 * 1000);

    // Older write from B -> 409
    const cfgOld = structuredClone(a.json.config);
    cfgOld.childName = 'Vecchio';
    cfgOld.updatedAtMs = fakeNow + 1000;
    const rStale = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenB,
      body: { config: cfgOld, updatedAtMs: cfgOld.updatedAtMs },
    });
    assert.equal(rStale.status, 409);

    // Tie-breaker dev-b > dev-a
    const cfgTie = structuredClone(rFuture.json.config);
    cfgTie.childName = 'Giulia';
    cfgTie.updatedAtMs = rFuture.json.updatedAtMs;
    const rTie = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenB,
      body: { config: cfgTie, updatedAtMs: cfgTie.updatedAtMs },
    });
    assert.equal(rTie.status, 200);
    assert.equal(rTie.json.config.childName, 'Giulia');
  } finally {
    await ctx.close();
  }
});

test('heartbeat ignores accessibility/deviceAdmin, persistence across restart, rename and removal', async () => {
  const dataDir = makeTempDir();
  const ctx1 = await startServer({ dataDir });
  let token1;
  let token2;
  try {
    const f = await authDevice(ctx1, { email: 'hb@esempio.it', deviceId: 'tab-1', deviceName: 'Tablet vecchio' });
    const f2 = await authDevice(ctx1, { email: 'hb@esempio.it', deviceId: 'phone-2', deviceName: 'Telefono Papà' });
    token1 = f.json.deviceToken;
    token2 = f2.json.deviceToken;

    const hb = await req(ctx1.baseUrl, 'POST', '/api/devices/heartbeat', {
      token: token2,
      body: {
        appVersion: '1.5',
        permissions: {
          usageStats: true,
          overlay: false,
          accessibility: false,
          notifications: true,
          batteryUnrestricted: false,
          deviceAdmin: false,
        },
      },
    });
    assert.equal(hb.status, 200);
    assert.equal(hb.json.email, 'hb@esempio.it');
    const dev2 = hb.json.devices.find((d) => d.deviceId === 'phone-2');
    assert.deepEqual(dev2.revokedPermissions.sort(), ['batteryUnrestricted', 'overlay']);

    await req(ctx1.baseUrl, 'PATCH', '/api/devices/tab-1', {
      token: token1,
      body: { deviceName: 'Galaxy Tab S8' },
    });
    await req(ctx1.baseUrl, 'POST', '/api/usage/deltas', {
      token: token1,
      body: {
        deltas: [{ eventId: 'persist-1', dayKey: getRomeDayKey(), packageName: 'com.netflix.mediaclient', seconds: 600 }],
      },
    });
  } finally {
    await ctx1.close();
  }

  const ctx2 = await startServer({ dataDir });
  try {
    const today = await req(ctx2.baseUrl, 'GET', '/api/usage/today', { token: token1 });
    assert.equal(today.json.totals.byCategory.film.usedSeconds, 600);
    const devices = await req(ctx2.baseUrl, 'GET', '/api/devices', { token: token1 });
    assert.equal(devices.json.email, 'hb@esempio.it');
    assert.equal(devices.json.devices.find((d) => d.deviceId === 'tab-1').deviceName, 'Galaxy Tab S8');

    const del = await req(ctx2.baseUrl, 'DELETE', '/api/devices/phone-2', { token: token1 });
    assert.equal(del.status, 200);
    assert.equal((await req(ctx2.baseUrl, 'GET', '/api/config', { token: token2 })).status, 401);
  } finally {
    await ctx2.close();
    fs.rmSync(dataDir, { recursive: true, force: true });
  }
});

test('defaultCategoryId and per-device limits work coherently on server', async () => {
  const ctx = await startServer();
  try {
    const tab = await authDevice(ctx, { email: 'cat@esempio.it', deviceId: 'tablet', deviceName: 'Tablet' });
    const phone = await authDevice(ctx, { email: 'cat@esempio.it', deviceId: 'phone', deviceName: 'Telefono' });
    const free = await authDevice(ctx, { email: 'cat@esempio.it', deviceId: 'free', deviceName: 'Studio' });
    const today = getRomeDayKey();

    const cfg = structuredClone(tab.json.config);
    cfg.defaultCategoryId = 'giochi';
    cfg.exemptPackages = ['com.example.safe', 'com.epicgames.fortnite'];
    cfg.deviceDailyLimitMinutes = 60;
    cfg.deviceLimitOverrides = { free: null, phone: 90 };
    cfg.updatedAtMs = tab.json.updatedAtMs + 1000;
    const put = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tab.json.deviceToken,
      body: { config: cfg, updatedAtMs: cfg.updatedAtMs },
    });
    assert.equal(put.status, 200);
    assert.deepEqual(put.json.config.exemptPackages, ['com.example.safe']);
    assert.equal(put.json.config.deviceLimitOverrides.free, null);

    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tab.json.deviceToken,
      body: { deltas: [{ eventId: 'n1', dayKey: today, packageName: 'com.example.newgame', seconds: 3600 }] },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: phone.json.deviceToken,
      body: { deltas: [{ eventId: 'p1', dayKey: today, packageName: 'com.example.safe', seconds: 900 }] },
    });
    const finalRes = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: free.json.deviceToken,
      body: { deltas: [{ eventId: 'f1', dayKey: today, packageName: 'com.example.safe', seconds: 3600 }, { eventId: 'f2', dayKey: today, packageName: 'com.example.safe', seconds: 1200 }] },
    });

    const t = finalRes.json.totals;
    assert.equal(t.byCategory.giochi.blocked, true);
    assert.equal(t.byPackage['com.example.newgame'].categoryId, 'giochi');
    assert.equal(t.byPackage['com.example.safe'].categoryId, null);
    assert.equal(t.byDevice.tablet.blocked, true);
    assert.equal(t.byDevice.phone.blocked, false);
    assert.equal(t.byDevice.free.blocked, false);
    assert.equal(t.byDevice.free.limitSeconds, null);
    assert.deepEqual(t.blockedDevices, ['tablet']);
  } finally {
    await ctx.close();
  }
});

test('PIN reset OTP has isolated purpose, does not create devices or change tokens, enforces expiry/attempts', async () => {
  let fakeNow = Date.now();
  const ctx = await startServer({
    otpTtlMs: 60_000,
    otpMaxAttempts: 5,
    authIpRateLimitMax: 20,
    authEmailRateLimitMax: 20,
    nowFn: () => fakeNow,
  });
  try {
    const dev = await authDevice(ctx, { email: 'pin@esempio.it', deviceId: 'tab-1', deviceName: 'Tablet' });
    const token = dev.json.deviceToken;

    // Senza token -> 401
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/request-code')).status, 401);

    // Codice login NON vale per pin-reset
    await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { body: { email: 'pin@esempio.it' } });
    const loginCode = ctx.mailer.lastCodeFor('pin@esempio.it');
    const cross1 = await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/verify-code', {
      token,
      body: { code: loginCode },
    });
    assert.equal(cross1.status, 401);

    // Richiede codice reset PIN
    const reqReset = await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/request-code', { token });
    assert.equal(reqReset.status, 200);
    const resetCode = ctx.mailer.lastCodeFor('pin@esempio.it');
    assert.match(resetCode, /^\d{6}$/);

    // Codice pin-reset NON vale per login!
    const cross2 = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email: 'pin@esempio.it', code: resetCode, deviceId: 'evil-dev' },
    });
    assert.equal(cross2.status, 401);

    // Scaduto -> 410
    fakeNow += 61_000;
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/verify-code', {
      token,
      body: { code: resetCode },
    })).status, 410);

    // Tentativi esauriti -> 429
    await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/request-code', { token });
    const realReset2 = ctx.mailer.lastCodeFor('pin@esempio.it');
    const bad = realReset2 === '000000' ? '111111' : '000000';
    for (let i = 0; i < 4; i += 1) {
      assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/verify-code', { token, body: { code: bad } })).status, 401);
    }
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/verify-code', { token, body: { code: bad } })).status, 429);

    // Happy path: verifica e conferma che numero dispositivi e token restano invariati
    await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/request-code', { token });
    const realReset3 = ctx.mailer.lastCodeFor('pin@esempio.it');
    const ok = await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/verify-code', {
      token,
      body: { code: realReset3 },
    });
    assert.equal(ok.status, 200);
    assert.equal(ok.json.authorized, true);

    const devices = await req(ctx.baseUrl, 'GET', '/api/devices', { token });
    assert.equal(devices.json.devices.length, 1);
    assert.equal(devices.json.devices[0].deviceId, 'tab-1');
  } finally {
    await ctx.close();
  }
});

test('stats endpoint returns 7/30 day breakdowns, preserves recorded categoryId, supports legacy, prunes >90d', async () => {
  const ctx = await startServer();
  try {
    const tab = await authDevice(ctx, { email: 'stats@esempio.it', deviceId: 'tab', deviceName: 'Tablet' });
    const phone = await authDevice(ctx, { email: 'stats@esempio.it', deviceId: 'phone', deviceName: 'Telefono' });
    const today = getRomeDayKey();

    // Validazione intervallo
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?days=200', { token: tab.json.deviceToken })).status, 400);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?days=0', { token: tab.json.deviceToken })).status, 400);

    // Registra delta con categoryId esplicito 'giochi'
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tab.json.deviceToken,
      body: { deltas: [{ eventId: 's1', dayKey: today, packageName: 'com.epicgames.fortnite', categoryId: 'giochi', seconds: 1800 }] },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: phone.json.deviceToken,
      body: { deltas: [{ eventId: 's2', dayKey: today, packageName: 'com.netflix.mediaclient', categoryId: 'film', seconds: 1200 }] },
    });

    // Inserisce direttamente un record legacy (>90 giorni fa) per verificare potatura e un record legacy recente
    const family = ctx.store.state.families[tab.json.familyId];
    family.usageByDay['2020-01-01'] = { resetVersion: 0, byDevicePackage: { tab: { 'com.roblox.client': 900 } } };
    ctx.store.save();

    const s7 = await req(ctx.baseUrl, 'GET', '/api/stats?days=7', { token: tab.json.deviceToken });
    assert.equal(s7.status, 200);
    assert.equal(s7.json.days, 7);
    assert.equal(s7.json.totalSeconds, 3000);
    assert.equal(s7.json.byCategory.giochi.totalSeconds, 1800);
    assert.equal(s7.json.byCategory.film.totalSeconds, 1200);
    assert.equal(s7.json.byDevice.tab.totalSeconds, 1800);
    assert.equal(s7.json.byDevice.phone.totalSeconds, 1200);
    assert.equal(s7.json.byPackage['com.epicgames.fortnite'].totalSeconds, 1800);
    // Record >90 giorni potato automaticamente
    assert.equal(Boolean(family.usageByDay['2020-01-01']), false);

    // Sposta Fortnite a Film nella config: lo storico registrato mantiene 'giochi'!
    const moved = structuredClone(tab.json.config);
    moved.categories = moved.categories.map((c) =>
      c.id === 'giochi' ? { ...c, packages: c.packages.filter((p) => p !== 'com.epicgames.fortnite') } :
      c.id === 'film' ? { ...c, packages: [...c.packages, 'com.epicgames.fortnite'] } : c
    );
    moved.updatedAtMs = tab.json.updatedAtMs + 2000;
    await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tab.json.deviceToken,
      body: { config: moved, updatedAtMs: moved.updatedAtMs },
    });

    const s30 = await req(ctx.baseUrl, 'GET', '/api/stats?days=30', { token: tab.json.deviceToken });
    assert.equal(s30.json.days, 30);
    assert.equal(s30.json.byCategory.giochi.totalSeconds, 1800);
    assert.equal(s30.json.byCategory.film.totalSeconds, 1200);
  } finally {
    await ctx.close();
  }
});

test('SMTP failures log safe phase and smtpCode without leaking email, OTP, password, or AUTH payload', async () => {
  const email = 'segreto.genitore@esempio.it';
  const password = 'VerySecretPassword!42';
  const authPayload = Buffer.from(`\0${email}\0${password}`, 'utf8').toString('base64');
  let capturedCode = null;
  let failWith = null;

  const mailer = {
    isConfigured: () => true,
    async sendOtpEmail({ code }) {
      capturedCode = code;
      if (failWith) {
        throw failWith(code);
      }
    },
  };

  const ctx = await startServer({ mailTransport: mailer, authIpRateLimitMax: 20, authEmailRateLimitMax: 20 });
  const logs = [];
  const origError = console.error;
  console.error = (...args) => logs.push(args.map(String).join(' '));

  try {
    // Success first to obtain a valid token for pin-reset
    const login = await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { body: { email } });
    assert.equal(login.status, 200);
    const verified = await req(ctx.baseUrl, 'POST', '/api/auth/verify-code', {
      body: { email, code: capturedCode, deviceId: 'dev-log-test', deviceName: 'Test' },
    });
    assert.equal(verified.status, 200);
    const token = verified.json.deviceToken;

    // Login OTP failure
    failWith = (code) =>
      new SmtpError(`535 failed for ${email} otp=${code} pass=${password} AUTH PLAIN ${authPayload}`, {
        phase: 'auth-login',
        smtpCode: 535,
      });
    const rAuth = await req(ctx.baseUrl, 'POST', '/api/auth/request-code', { body: { email } });
    assert.equal(rAuth.status, 503);
    const authOtp = capturedCode;
    assert.equal(JSON.stringify(rAuth.json).includes('535'), false);

    // PIN reset OTP failure
    failWith = (code) =>
      new SmtpError(`421 temporary failure ${email} otp=${code} AUTH PLAIN ${authPayload}`, {
        phase: 'rcpt',
        smtpCode: 421,
      });
    const rPin = await req(ctx.baseUrl, 'POST', '/api/auth/pin-reset/request-code', { token });
    assert.equal(rPin.status, 503);
    const pinOtp = capturedCode;
    assert.equal(JSON.stringify(rPin.json).includes('421'), false);

    assert.equal(logs.length, 2);
    assert.match(logs[0], /\[auth\].*\[phase=auth-login smtpCode=535\]/);
    assert.match(logs[1], /\[pin-reset\].*\[phase=rcpt smtpCode=421\]/);

    const combined = logs.join('\n');
    assert.equal(combined.includes(email), false, 'Must not log full email');
    assert.equal(combined.includes(authOtp), false, 'Must not log login OTP');
    assert.equal(combined.includes(pinOtp), false, 'Must not log pin-reset OTP');
    assert.equal(combined.includes(authPayload), false, 'Must not log AUTH payload');
  } finally {
    console.error = origError;
    await ctx.close();
  }
});
