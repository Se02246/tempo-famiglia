import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { createAppServer } from '../src/server.js';
import { hashToken } from '../src/store.js';
import { getRomeDayKey } from '../src/time.js';

const FAMILY_CODE_RE = /^TF-[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{4}-[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{4}-[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{4}$/;

function makeTempDir() {
  return fs.mkdtempSync(path.join(os.tmpdir(), 'tempo-famiglia-test-'));
}

async function startServer(opts = {}) {
  const dataDir = opts.dataDir || makeTempDir();
  const { server, store } = createAppServer({ dataDir, ...opts });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;
  return {
    dataDir,
    server,
    store,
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

async function createFamily(ctx, { deviceId = 'tab-s8', deviceName = 'Galaxy Tab S8', platform = 'android', headers } = {}) {
  const r = await req(ctx.baseUrl, 'POST', '/api/families/create', {
    headers,
    body: { deviceId, deviceName, platform },
  });
  assert.equal(r.status, 201);
  assert.match(r.json.familyCode, FAMILY_CODE_RE);
  return r;
}

async function joinFamily(ctx, familyCode, { deviceId = 'phone-mamma', deviceName = 'Telefono Mamma', platform = 'android', headers } = {}) {
  const r = await req(ctx.baseUrl, 'POST', '/api/families/join', {
    headers,
    body: { familyCode, deviceId, deviceName, platform },
  });
  assert.equal(r.status, 200);
  return r;
}

test('health endpoint returns Europe/Rome day without SMTP configuration', async () => {
  const savedEnv = {};
  for (const k of ['SMTP_HOST', 'SMTP_PORT', 'SMTP_USER', 'SMTP_PASS', 'MAIL_FROM']) {
    savedEnv[k] = process.env[k];
    delete process.env[k];
  }
  const ctx = await startServer();
  try {
    const r = await req(ctx.baseUrl, 'GET', '/health');
    assert.equal(r.status, 200);
    assert.equal(r.json.ok, true);
    assert.equal(r.json.app, 'tempo-famiglia');
    assert.equal(typeof r.json.version, 'string');
    assert.ok(r.json.version.length > 0);
    assert.equal(r.json.timeZone, 'Europe/Rome');
    assert.match(r.json.today, /^\d{4}-\d{2}-\d{2}$/);
  } finally {
    await ctx.close();
    for (const [k, v] of Object.entries(savedEnv)) {
      if (v === undefined) delete process.env[k];
      else process.env[k] = v;
    }
  }
});

test('all email/OTP auth and pin-reset endpoints return 410 Gone', async () => {
  const ctx = await startServer();
  try {
    const f = await createFamily(ctx);
    const token = f.json.deviceToken;

    const endpoints = [
      ['/api/auth/request-code', { email: 'genitore@esempio.it' }, null],
      ['/api/auth/verify-code', { email: 'genitore@esempio.it', code: '123456' }, null],
      ['/api/auth/pin-reset/request-code', {}, token],
      ['/api/auth/pin-reset/verify-code', { code: '123456' }, token],
      ['/api/auth/pin-reset/other', {}, token],
    ];
    for (const [urlPath, body, tok] of endpoints) {
      const r = await req(ctx.baseUrl, 'POST', urlPath, { body, token: tok });
      assert.equal(r.status, 410, `${urlPath} must return 410`);
      assert.ok(r.json.error);
    }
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

test('create stores only salted hash of familyCode and SHA-256 hash of deviceToken', async () => {
  const ctx = await startServer();
  try {
    const f = await createFamily(ctx, { deviceId: 'tab-s8', deviceName: 'Galaxy Tab S8', platform: 'android' });
    const rawCode = f.json.familyCode;
    const compactCode = rawCode.replace(/-/g, '');
    assert.match(rawCode, FAMILY_CODE_RE);
    assert.equal(/[01OIL]/.test(rawCode.slice(3)), false, 'Ambiguous chars must never appear in family code body');
    assert.ok(f.json.deviceToken);
    assert.equal(f.json.config.categories.length, 4);
    assert.ok(f.json.config.categories.every((c) => c.dailyLimitMinutes === null));
    assert.ok(f.json.totals);

    const disk = fs.readFileSync(path.join(ctx.dataDir, 'state.json'), 'utf8');
    assert.equal(disk.includes(rawCode), false, 'Plaintext familyCode MUST NOT be stored on disk');
    assert.equal(disk.includes(compactCode), false, 'Normalized familyCode MUST NOT be stored on disk');
    assert.equal(disk.includes(f.json.deviceToken), false, 'Raw deviceToken MUST NOT be stored on disk');
    assert.match(disk, /"familyCodeHash":\s*"[0-9a-f]{64}"/);
    assert.match(disk, /"familyCodeSalt":\s*"[0-9a-f]{32}"/);
    assert.match(disk, /"tokenHash":\s*"[0-9a-f]{64}"/);

    // Subsequent API responses never echo familyCode back
    const cfg = await req(ctx.baseUrl, 'GET', '/api/config', { token: f.json.deviceToken });
    assert.equal(cfg.status, 200);
    assert.equal(JSON.stringify(cfg.json).includes(rawCode), false);
    assert.equal(JSON.stringify(cfg.json).includes(compactCode), false);
  } finally {
    await ctx.close();
  }
});

test('join accepts formatted, lowercase, no-hyphen, and spaced family codes; separate creates isolate families', async () => {
  const ctx = await startServer({ joinIpRateLimitMax: 20, joinCodeRateLimitMax: 20 });
  try {
    const f1 = await createFamily(ctx, { deviceId: 'tab', deviceName: 'Tablet' });
    const f2 = await createFamily(ctx, { deviceId: 'other-tab', deviceName: 'Altro Tablet' });
    assert.notEqual(f1.json.familyId, f2.json.familyId);
    assert.notEqual(f1.json.familyCode, f2.json.familyCode);

    const raw = f1.json.familyCode;
    const lower = raw.toLowerCase();
    const compact = raw.replace(/-/g, '').toLowerCase();
    const spaced = raw.replace(/-/g, ' ');
    const bodyOnly = raw.slice(3).replace(/-/g, '');

    const d2 = await joinFamily(ctx, lower, { deviceId: 'd2', deviceName: 'Telefono 2' });
    const d3 = await joinFamily(ctx, compact, { deviceId: 'd3', deviceName: 'Telefono 3' });
    const d4 = await joinFamily(ctx, spaced, { deviceId: 'd4', deviceName: 'Telefono 4' });
    const d5 = await joinFamily(ctx, bodyOnly, { deviceId: 'd5', deviceName: 'Telefono 5' });

    for (const joined of [d2, d3, d4, d5]) {
      assert.equal(joined.json.familyId, f1.json.familyId);
      assert.ok(joined.json.deviceToken);
      assert.equal(JSON.stringify(joined.json).includes(raw), false);
    }

    const today = getRomeDayKey();
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: f1.json.deviceToken,
      body: { deltas: [{ eventId: 'fam1-1', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 1200 }] },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: d2.json.deviceToken,
      body: { deltas: [{ eventId: 'fam1-2', dayKey: today, packageName: 'com.mojang.minecraftpe', seconds: 600 }] },
    });

    const f1Today = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: f1.json.deviceToken });
    const f2Today = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: f2.json.deviceToken });
    assert.equal(f1Today.json.totals.byCategory.giochi.usedSeconds, 1800);
    assert.equal(f2Today.json.totals.byCategory.giochi.usedSeconds, 0);
  } finally {
    await ctx.close();
  }
});

test('join returns identical generic 401 for wrong valid-format and invalid-format codes', async () => {
  const ctx = await startServer({ joinIpRateLimitMax: 20, joinCodeRateLimitMax: 20 });
  try {
    await createFamily(ctx);
    const rBadValid = await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: { familyCode: 'TF-AAAA-BBBB-CCCC', deviceId: 'x1' },
    });
    const rBadFmt = await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: { familyCode: 'not-a-code', deviceId: 'x2' },
    });
    const rEmpty = await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: { familyCode: '', deviceId: 'x3' },
    });
    assert.equal(rBadValid.status, 401);
    assert.equal(rBadFmt.status, 401);
    assert.equal(rEmpty.status, 401);
    assert.deepEqual(rBadValid.json, rBadFmt.json);
    assert.deepEqual(rBadValid.json, rEmpty.json);
  } finally {
    await ctx.close();
  }
});

test('create and join enforce rate limits per trailing X-Forwarded-For IP and per attempted code', async () => {
  const ctx = await startServer({
    createIpRateLimitMax: 2,
    joinIpRateLimitMax: 3,
    joinCodeRateLimitMax: 2,
    createRateLimitWindowMs: 60_000,
    joinRateLimitWindowMs: 60_000,
  });
  try {
    // Rate limit create per trailing IP (cannot bypass by changing leading spoofed IP)
    const createH = (spoof) => ({ 'X-Forwarded-For': `${spoof}, 203.0.113.99` });
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/create', { headers: createH('1.1.1.1'), body: { deviceId: 'c1' } })).status, 201);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/create', { headers: createH('2.2.2.2'), body: { deviceId: 'c2' } })).status, 201);
    const c3 = await req(ctx.baseUrl, 'POST', '/api/families/create', { headers: createH('3.3.3.3'), body: { deviceId: 'c3' } });
    assert.equal(c3.status, 429);
    assert.ok(c3.headers.get('retry-after'));

    // Rate limit join per attempted code across different IPs
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', {
      headers: { 'X-Forwarded-For': '10.0.0.1, 198.51.100.1' },
      body: { familyCode: 'TF-AAAA-BBBB-CCCC', deviceId: 'j1' },
    })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', {
      headers: { 'X-Forwarded-For': '10.0.0.2, 198.51.100.2' },
      body: { familyCode: 'tf aaaa bbbb cccc', deviceId: 'j2' },
    })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', {
      headers: { 'X-Forwarded-For': '10.0.0.3, 198.51.100.3' },
      body: { familyCode: 'TFAAAABBBBCCCC', deviceId: 'j3' },
    })).status, 429);

    // Rate limit join per trailing IP across different codes
    const joinH = (spoof) => ({ 'X-Forwarded-For': `${spoof}, 198.51.100.55` });
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', { headers: joinH('1.1.1.1'), body: { familyCode: 'TF-CCCC-DDDD-EEEE' } })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', { headers: joinH('2.2.2.2'), body: { familyCode: 'TF-EEEE-FFFF-GGGG' } })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', { headers: joinH('3.3.3.3'), body: { familyCode: 'TF-GGGG-HHHH-JJJJ' } })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', { headers: joinH('4.4.4.4'), body: { familyCode: 'TF-JJJJ-KKKK-MMMM' } })).status, 429);
  } finally {
    await ctx.close();
  }
});

test('regenerate-code invalidates old code without invalidating existing device tokens', async () => {
  const ctx = await startServer({ joinIpRateLimitMax: 20, joinCodeRateLimitMax: 20, verifyCodeIpRateLimitMax: 20 });
  try {
    // Requires auth
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/regenerate-code')).status, 401);

    const d1 = await createFamily(ctx, { deviceId: 'tab-1', deviceName: 'Tablet' });
    const oldCode = d1.json.familyCode;
    const token1 = d1.json.deviceToken;

    const d2 = await joinFamily(ctx, oldCode, { deviceId: 'phone-2', deviceName: 'Telefono' });
    const token2 = d2.json.deviceToken;

    const regen = await req(ctx.baseUrl, 'POST', '/api/families/regenerate-code', { token: token1 });
    assert.equal(regen.status, 200);
    assert.equal(regen.json.ok, true);
    const newCode = regen.json.familyCode;
    assert.match(newCode, FAMILY_CODE_RE);
    assert.notEqual(newCode, oldCode);

    // Old code no longer joins or verifies
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: { familyCode: oldCode, deviceId: 'd3' },
    })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      token: token1,
      body: { familyCode: oldCode },
    })).status, 401);

    // New code joins and verifies
    const d3 = await joinFamily(ctx, newCode, { deviceId: 'd3', deviceName: 'Tablet 2' });
    assert.equal(d3.json.familyId, d1.json.familyId);

    // Existing device tokens keep working
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config', { token: token1 })).status, 200);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config', { token: token2 })).status, 200);
  } finally {
    await ctx.close();
  }
});

test('verify-code checks code without adding devices, scopes to auth family, and rate-limits strictly', async () => {
  const ctx = await startServer({
    verifyCodeIpRateLimitMax: 4,
    verifyCodeTargetRateLimitMax: 4,
    verifyCodeRateLimitWindowMs: 60_000,
  });
  try {
    const fA = await createFamily(ctx, { deviceId: 'dev-a', deviceName: 'A' });
    const fB = await createFamily(ctx, { deviceId: 'dev-b', deviceName: 'B' });

    // Valid (lowercase, no hyphens) for own family -> 200 { ok: true }
    const okRes = await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      token: fA.json.deviceToken,
      body: { familyCode: fA.json.familyCode.toLowerCase().replace(/-/g, '') },
    });
    assert.equal(okRes.status, 200);
    assert.deepEqual(okRes.json, { ok: true });

    // Code from Family B with Family A token -> 401 { ok: false }
    const wrongFam = await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      token: fA.json.deviceToken,
      body: { familyCode: fB.json.familyCode },
    });
    assert.equal(wrongFam.status, 401);
    assert.equal(wrongFam.json.ok, false);

    // Unauthenticated valid code -> 200 { ok: true }
    const unauthOk = await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      body: { familyCode: fB.json.familyCode },
    });
    assert.equal(unauthOk.status, 200);
    assert.deepEqual(unauthOk.json, { ok: true });

    // Does not add any device
    const devsA = await req(ctx.baseUrl, 'GET', '/api/devices', { token: fA.json.deviceToken });
    assert.equal(devsA.json.devices.length, 1);

    // 4th attempt allowed (wrong), 5th attempt -> 429
    const r4 = await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      token: fA.json.deviceToken,
      body: { familyCode: 'TF-AAAA-BBBB-CCCC' },
    });
    assert.equal(r4.status, 401);
    const r5 = await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      token: fA.json.deviceToken,
      body: { familyCode: fA.json.familyCode },
    });
    assert.equal(r5.status, 429);
  } finally {
    await ctx.close();
  }
});

test('pre-existing legacy email-created family keeps working with existing device token', async () => {
  const dataDir = makeTempDir();
  const legacyToken = 'legacy-secret-token-for-test-only';
  const legacyState = {
    schemaVersion: 2,
    families: {
      fam_legacy: {
        familyId: 'fam_legacy',
        email: 'vecchia@esempio.it',
        createdAtMs: 1_700_000_000_000,
        config: {
          childName: 'Sofia',
          avatarColorHex: '#1A73E8',
          warningThresholdMinutes: 10,
          globalDailyLimitMinutes: null,
          deviceDailyLimitMinutes: null,
          devicePerDayLimits: {},
          deviceLimitOverrides: {},
          defaultCategoryId: null,
          exemptPackages: [],
          categories: [],
          appOverrides: {},
          downtime: { enabled: false, startMinutes: 1260, endMinutes: 450, daysOfWeek: [1, 2, 3, 4, 5, 6, 7], exemptCategoryIds: [] },
          dailyAdjustments: {},
          updatedAtMs: 1_700_000_000_000,
          updatedByDeviceId: 'dev_legacy',
        },
        configVersion: 1,
        updatedAtMs: 1_700_000_000_000,
        updatedByDeviceId: 'dev_legacy',
        devices: {
          dev_legacy: {
            deviceId: 'dev_legacy',
            deviceName: 'Vecchio Tablet',
            tokenHash: hashToken(legacyToken),
            createdAtMs: 1_700_000_000_000,
            lastSeenAtMs: 1_700_000_000_000,
            appVersion: '1.6',
            permissions: { usageStats: true, overlay: true, accessibility: false, notifications: true, batteryUnrestricted: true, deviceAdmin: false },
          },
        },
        pairingCodes: {},
        seenEventIds: {},
        usageByDay: {},
      },
    },
    authCodes: {},
  };
  fs.writeFileSync(path.join(dataDir, 'state.json'), JSON.stringify(legacyState, null, 2));

  const ctx = await startServer({ dataDir });
  try {
    const cfg = await req(ctx.baseUrl, 'GET', '/api/config', { token: legacyToken });
    assert.equal(cfg.status, 200);
    assert.equal(cfg.json.config.childName, 'Sofia');

    // Legacy family can generate a family code with regenerate-code and then verify/join
    const regen = await req(ctx.baseUrl, 'POST', '/api/families/regenerate-code', { token: legacyToken });
    assert.equal(regen.status, 200);
    assert.match(regen.json.familyCode, FAMILY_CODE_RE);

    const verify = await req(ctx.baseUrl, 'POST', '/api/families/verify-code', {
      token: legacyToken,
      body: { familyCode: regen.json.familyCode },
    });
    assert.equal(verify.status, 200);
    assert.deepEqual(verify.json, { ok: true });
  } finally {
    await ctx.close();
    fs.rmSync(dataDir, { recursive: true, force: true });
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
    const f = await createFamily(ctx, { deviceId: 'dev-1', deviceName: 'Tablet' });
    const token1 = f.json.deviceToken;

    const codeRes = await req(ctx.baseUrl, 'POST', '/api/pairing/code', { token: token1 });
    assert.equal(codeRes.status, 201);
    const redeem1 = await req(ctx.baseUrl, 'POST', '/api/pairing/redeem', {
      headers: { 'X-Forwarded-For': '1.1.1.1, 198.51.100.7' },
      body: { code: codeRes.json.code, deviceId: 'dev-2', deviceName: 'Telefono' },
    });
    assert.equal(redeem1.status, 201);
    assert.equal(redeem1.json.familyId, f.json.familyId);

    const redeem2 = await req(ctx.baseUrl, 'POST', '/api/pairing/redeem', {
      headers: { 'X-Forwarded-For': '2.2.2.2, 198.51.100.7' },
      body: { code: codeRes.json.code, deviceId: 'dev-3' },
    });
    assert.equal(redeem2.status, 404);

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
    await createFamily(ctx);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config')).status, 401);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config', { token: 'wrong-token' })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: 'wrong' })).status, 401);
  } finally {
    await ctx.close();
  }
});

async function createFamilyWithLegacyLimits(ctx, opts = {}) {
  const f = await createFamily(ctx, opts);
  const cfg = structuredClone(f.json.config);
  cfg.categories = cfg.categories.map((c) =>
    c.id === 'giochi' ? { ...c, dailyLimitMinutes: 60 } :
    c.id === 'intrattenimento' ? { ...c, dailyLimitMinutes: 180 } : c
  );
  cfg.updatedAtMs = f.json.updatedAtMs + 50;
  const put = await req(ctx.baseUrl, 'PUT', '/api/config', {
    token: f.json.deviceToken,
    body: { config: cfg, updatedAtMs: cfg.updatedAtMs },
  });
  assert.equal(put.status, 200);
  f.json.config = put.json.config;
  f.json.updatedAtMs = put.json.updatedAtMs;
  return f;
}

test('delta dedup, cross-device sum, expiration, extra time, resetAtMs and cap 3600s', async () => {
  let fakeNow = Date.now();
  const ctx = await startServer({ nowFn: () => fakeNow });
  try {
    const f = await createFamilyWithLegacyLimits(ctx, { deviceId: 'tablet', deviceName: 'Tablet' });
    const d2Auth = await joinFamily(ctx, f.json.familyCode, { deviceId: 'mamma', deviceName: 'Telefono Mamma' });
    const token1 = f.json.deviceToken;
    const token2 = d2Auth.json.deviceToken;
    const today = getRomeDayKey(fakeNow);

    const huge = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: token1,
      body: { deltas: [{ eventId: 'huge', dayKey: today, packageName: 'com.roblox.client', seconds: 7200 }] },
    });
    assert.equal(huge.json.rejected, 1);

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
    const a = await createFamily(ctx, { deviceId: 'dev-a', deviceName: 'A' });
    const b = await joinFamily(ctx, a.json.familyCode, { deviceId: 'dev-b', deviceName: 'B' });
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

    const cfgOld = structuredClone(a.json.config);
    cfgOld.childName = 'Vecchio';
    cfgOld.updatedAtMs = fakeNow + 1000;
    const rStale = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenB,
      body: { config: cfgOld, updatedAtMs: cfgOld.updatedAtMs },
    });
    assert.equal(rStale.status, 409);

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
    const f = await createFamily(ctx1, { deviceId: 'tab-1', deviceName: 'Tablet vecchio' });
    const f2 = await joinFamily(ctx1, f.json.familyCode, { deviceId: 'phone-2', deviceName: 'Telefono Papà' });
    token1 = f.json.deviceToken;
    token2 = f2.json.deviceToken;

    const hb = await req(ctx1.baseUrl, 'POST', '/api/devices/heartbeat', {
      token: token2,
      body: {
        appVersion: '1.7',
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
    assert.equal(today.json.totals.byCategory.intrattenimento.usedSeconds, 600);
    const devices = await req(ctx2.baseUrl, 'GET', '/api/devices', { token: token1 });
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
    const tab = await createFamilyWithLegacyLimits(ctx, { deviceId: 'tablet', deviceName: 'Tablet' });
    const phone = await joinFamily(ctx, tab.json.familyCode, { deviceId: 'phone', deviceName: 'Telefono' });
    const free = await joinFamily(ctx, tab.json.familyCode, { deviceId: 'free', deviceName: 'Studio' });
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

test('stats endpoint supports arbitrary ranges, preserves >90d permanently, preserves recorded categoryId, and exposes previousPeriod', async () => {
  const ctx = await startServer();
  try {
    const tab = await createFamily(ctx, { deviceId: 'tab', deviceName: 'Tablet' });
    const phone = await joinFamily(ctx, tab.json.familyCode, { deviceId: 'phone', deviceName: 'Telefono' });
    const today = getRomeDayKey();

    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?days=0', { token: tab.json.deviceToken })).status, 400);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?days=5000', { token: tab.json.deviceToken })).status, 400);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?from=2026-12-20&to=2026-12-10', { token: tab.json.deviceToken })).status, 400);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?from=bad&to=2026-12-10', { token: tab.json.deviceToken })).status, 400);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats?days=200', { token: tab.json.deviceToken })).status, 200);

    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tab.json.deviceToken,
      body: { deltas: [{ eventId: 's1', dayKey: today, packageName: 'com.epicgames.fortnite', categoryId: 'giochi', seconds: 1800 }] },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: phone.json.deviceToken,
      body: { deltas: [{ eventId: 's2', dayKey: today, packageName: 'com.netflix.mediaclient', categoryId: 'film', seconds: 1200 }] },
    });

    const family = ctx.store.state.families[tab.json.familyId];
    family.usageByDay['2020-01-01'] = { resetVersion: 0, byDevicePackage: { tab: { 'com.roblox.client': 900 } } };
    family.usageByDay['2026-12-15'] = {
      resetVersion: 0,
      byDevicePackage: { tab: { 'com.epicgames.fortnite': 600 } },
      byDevicePackageCategory: { tab: { 'com.epicgames.fortnite': { giochi: 600 } } },
    };
    family.usageByDay['2026-12-20'] = {
      resetVersion: 0,
      byDevicePackage: { tab: { 'com.epicgames.fortnite': 1200 } },
      byDevicePackageCategory: { tab: { 'com.epicgames.fortnite': { giochi: 1200 } } },
    };
    ctx.store.save();

    const s7 = await req(ctx.baseUrl, 'GET', '/api/stats?days=7', { token: tab.json.deviceToken });
    assert.equal(s7.status, 200);
    assert.equal(s7.json.days, 7);
    assert.equal(s7.json.retentionDays, null);
    assert.equal(s7.json.byCategory.giochi.totalSeconds >= 1800, true);
    assert.equal(s7.json.byCategory.film.totalSeconds, 1200);
    assert.equal(s7.json.byDevice.tab.totalSeconds >= 1800, true);
    assert.equal(s7.json.byDevice.phone.totalSeconds, 1200);
    assert.equal(s7.json.byPackage['com.epicgames.fortnite'].totalSeconds >= 1800, true);
    // Permanent history: 2020-01-01 MUST be preserved!
    assert.equal(Boolean(family.usageByDay['2020-01-01']), true);
    assert.ok(s7.json.previousPeriod);
    assert.equal(s7.json.previousPeriod.days, 7);
    assert.equal(s7.json.previousPeriod.dailyTotals.length, 7);

    // range=all includes 2020-01-01 and sets previousPeriod = null
    const sAll = await req(ctx.baseUrl, 'GET', '/api/stats?range=all', { token: tab.json.deviceToken });
    assert.equal(sAll.status, 200);
    assert.equal(sAll.json.allTime, true);
    assert.equal(sAll.json.earliestDay, '2020-01-01');
    assert.equal(sAll.json.previousPeriod, null);
    assert.ok(sAll.json.records.some((r) => r.dayKey === '2020-01-01' && r.packageName === 'com.roblox.client' && r.seconds === 900));

    // Arbitrary range from/to with previousPeriod
    const sRange = await req(ctx.baseUrl, 'GET', '/api/stats?from=2026-12-18&to=2026-12-22', { token: tab.json.deviceToken });
    assert.equal(sRange.status, 200);
    assert.equal(sRange.json.days, 5);
    assert.equal(sRange.json.totalSeconds, 1200);
    assert.equal(sRange.json.previousPeriod.from, '2026-12-13');
    assert.equal(sRange.json.previousPeriod.to, '2026-12-17');
    assert.equal(sRange.json.previousPeriod.totalSeconds, 600);

    // Moving package to another category preserves previously recorded categoryId
    const moved = structuredClone(tab.json.config);
    moved.categories = moved.categories.map((c) =>
      c.id === 'giochi' ? { ...c, packages: c.packages.filter((p) => p !== 'com.epicgames.fortnite') } :
      c.id === 'intrattenimento' ? { ...c, packages: [...c.packages, 'com.epicgames.fortnite'] } : c
    );
    moved.updatedAtMs = tab.json.updatedAtMs + 2000;
    await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tab.json.deviceToken,
      body: { config: moved, updatedAtMs: moved.updatedAtMs },
    });

    const s30 = await req(ctx.baseUrl, 'GET', '/api/stats?days=30', { token: tab.json.deviceToken });
    assert.equal(s30.json.days, 30);
    assert.equal(s30.json.byCategory.giochi.totalSeconds, 3600);
    assert.equal(s30.json.byCategory.film.totalSeconds, 1200);
  } finally {
    await ctx.close();
  }
});

test('GET /privacy returns public self-contained Italian HTML with all required sections', async () => {
  const ctx = await startServer();
  try {
    const res = await fetch(`${ctx.baseUrl}/privacy`);
    assert.equal(res.status, 200);
    const contentType = res.headers.get('content-type') || '';
    assert.match(contentType, /text\/html/i);
    assert.match(contentType, /charset=utf-8/i);
    assert.equal(res.headers.get('x-content-type-options'), 'nosniff');
    assert.match(res.headers.get('content-security-policy') || '', /default-src 'none'/);

    const html = await res.text();
    assert.match(html, /^<!DOCTYPE html>/i);
    assert.match(html, /<html lang="it">/i);

    // No external resources
    assert.equal(/<script\b/i.test(html), false, 'Privacy page must not include scripts');
    assert.equal(/<link\b/i.test(html), false, 'Privacy page must not include external link tags');
    assert.equal(/src\s*=\s*["']https?:/i.test(html), false, 'Privacy page must not load external src resources');
    assert.equal(/href\s*=\s*["']https?:/i.test(html), false, 'Privacy page must not include external href resources');
    assert.equal(/url\(\s*["']?https?:/i.test(html), false, 'Privacy page must not load external CSS url() resources');

    // Key sections and truthful content
    const lower = html.toLowerCase();
    const expectedSnippets = [
      'informativa sulla privacy',
      'tempo famiglia',
      'ultimo aggiornamento',
      'titolare del trattamento',
      'nessun server centrale',
      'codice gruppo',
      'gruppo dispositivi',
      'dispositivo controllato',
      'dispositivo del genitore',
      'identificativo pseudonimo',
      'nomi pacchetto',
      'categoria',
      'minuti di utilizzo',
      'configurazione',
      'booleani',
      'nessun contenuto',
      'nessuna posizione',
      'audio o video',
      'altri profili utente',
      'pin locale',
      'android keystore',
      'statistiche di utilizzo',
      'sovrapposizione',
      'notifiche',
      'servizio in primo piano',
      'avvio automatico',
      'batteria senza restrizioni',
      'nessuna pubblicità',
      'nessuna analitica di terze parti',
      'nessuna vendita o condivisione',
      'senza scadenza automatica',
      'cancell',
      'csv',
      'json',
      'disinstallazione',
      'sebastianomereu02@gmail.com',
    ];
    for (const snippet of expectedSnippets) {
      assert.ok(lower.includes(snippet), `Missing expected privacy content: "${snippet}"`);
    }
    assert.equal(lower.includes('privacy@tuodominio.it'), false, 'Privacy page must not contain placeholder email');
    assert.equal(lower.includes('segnaposto'), false, 'Privacy page must not contain placeholder note');
    assert.equal(lower.includes('da sostituire'), false, 'Privacy page must not contain replace note');
    assert.equal(lower.includes('da personalizzare'), false, 'Privacy page must not contain customize note');
  } finally {
    await ctx.close();
  }
});

test('GET /privacy/ and HEAD /privacy return 200 text/html', async () => {
  const ctx = await startServer();
  try {
    const slashRes = await fetch(`${ctx.baseUrl}/privacy/`);
    assert.equal(slashRes.status, 200);
    assert.match(slashRes.headers.get('content-type') || '', /text\/html/i);
    assert.ok((await slashRes.text()).includes('Tempo Famiglia'));

    const headRes = await fetch(`${ctx.baseUrl}/privacy`, { method: 'HEAD' });
    assert.equal(headRes.status, 200);
    assert.match(headRes.headers.get('content-type') || '', /text\/html/i);
    assert.equal(await headRes.text(), '');
  } finally {
    await ctx.close();
  }
});

test('device role defaults to child, parent reports empty revokedPermissions even with false flags', async () => {
  const ctx = await startServer();
  try {
    const child = await createFamily(ctx, { deviceId: 'child-1', deviceName: 'Tablet Figlio', platform: 'android' });
    const joinedParent = await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: {
        familyCode: child.json.familyCode,
        deviceId: 'parent-1',
        deviceName: 'Telefono Genitore',
        platform: 'android',
        role: 'parent',
        permissions: { usageStats: false, overlay: false, notifications: false, batteryUnrestricted: false },
      },
    });
    assert.equal(joinedParent.status, 200);

    const list = await req(ctx.baseUrl, 'GET', '/api/devices', { token: joinedParent.json.deviceToken });
    assert.equal(list.status, 200);
    const childDev = list.json.devices.find((d) => d.deviceId === 'child-1');
    const parentDev = list.json.devices.find((d) => d.deviceId === 'parent-1');

    assert.equal(childDev.role, 'child');
    assert.equal(childDev.revokedPermissions.length, 4);

    assert.equal(parentDev.role, 'parent');
    assert.deepEqual(parentDev.revokedPermissions, []);

    // Cambio ruolo via heartbeat da parent -> child riattiva controllo permessi
    const hb = await req(ctx.baseUrl, 'POST', '/api/devices/heartbeat', {
      token: joinedParent.json.deviceToken,
      body: {
        deviceName: 'Telefono Genitore',
        role: 'child',
        permissions: { usageStats: false, overlay: false, notifications: false, batteryUnrestricted: false },
      },
    });
    assert.equal(hb.status, 200);
    const updated = hb.json.devices.find((d) => d.deviceId === 'parent-1');
    assert.equal(updated.role, 'child');
    assert.equal(updated.revokedPermissions.length, 4);
  } finally {
    await ctx.close();
  }
});

test('default seed creates 4 unlimited categories with verified packages', async () => {
  const ctx = await startServer();
  try {
    const f = await createFamily(ctx, { deviceId: 'dev-seed', deviceName: 'Seed Device' });
    const cats = f.json.config.categories;
    assert.deepEqual(
      cats.map((c) => c.id),
      ['giochi', 'intrattenimento', 'social', 'utility']
    );
    for (const c of cats) {
      assert.equal(c.enabled, true);
      assert.equal(c.dailyLimitMinutes, null);
    }
    const byId = Object.fromEntries(cats.map((c) => [c.id, c]));
    assert.ok(byId.giochi.packages.includes('com.epicgames.fortnite'));
    assert.ok(byId.giochi.packages.includes('com.mojang.minecraftpe'));
    assert.ok(byId.giochi.packages.includes('com.roblox.client'));
    assert.ok(byId.intrattenimento.packages.includes('com.google.android.youtube'));
    assert.ok(byId.intrattenimento.packages.includes('com.netflix.mediaclient'));
    assert.ok(byId.intrattenimento.packages.includes('com.amazon.avod.thirdpartyclient'));
    assert.ok(byId.intrattenimento.packages.includes('com.disney.disneyplus'));
    assert.ok(byId.social.packages.includes('com.instagram.android'));
    assert.ok(byId.social.packages.includes('com.facebook.katana'));
    assert.ok(byId.social.packages.includes('com.instagram.barcelona'));
    assert.ok(byId.social.packages.includes('com.zhiliaoapp.musically'));
    assert.ok(byId.social.packages.includes('com.twitter.android'));
    assert.ok(byId.utility.packages.includes('com.whatsapp'));
    assert.ok(byId.utility.packages.includes('com.android.settings'));
  } finally {
    await ctx.close();
  }
});

test('single manager device can belong to multiple isolated groups on same server', async () => {
  const ctx = await startServer();
  try {
    const selfGroup = await createFamily(ctx, { deviceId: 'mgr-self', deviceName: 'I miei dispositivi' });
    const minorGroup = await createFamily(ctx, { deviceId: 'child-tab', deviceName: 'Tablet Minore' });
    const mgrJoinMinor = await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: {
        familyCode: minorGroup.json.familyCode,
        deviceId: 'mgr-parent',
        deviceName: 'Telefono Genitore',
        role: 'parent',
      },
    });
    assert.equal(mgrJoinMinor.status, 200);
    assert.notEqual(selfGroup.json.familyId, minorGroup.json.familyId);

    const today = getRomeDayKey();
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: selfGroup.json.deviceToken,
      body: { deltas: [{ eventId: 'self-1', dayKey: today, packageName: 'com.instagram.android', seconds: 900 }] },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: minorGroup.json.deviceToken,
      body: { deltas: [{ eventId: 'minor-1', dayKey: today, packageName: 'com.roblox.client', seconds: 1500 }] },
    });

    const selfToday = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: selfGroup.json.deviceToken });
    const minorToday = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: mgrJoinMinor.json.deviceToken });
    assert.equal(selfToday.json.totals.byCategory.social.usedSeconds, 900);
    assert.equal(selfToday.json.totals.byCategory.giochi.usedSeconds, 0);
    assert.equal(minorToday.json.totals.byCategory.giochi.usedSeconds, 1500);
    assert.equal(minorToday.json.totals.byCategory.social.usedSeconds, 0);

    // Removing manager from minor group does not affect self group
    await req(ctx.baseUrl, 'DELETE', '/api/devices/mgr-parent', { token: mgrJoinMinor.json.deviceToken });
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config', { token: mgrJoinMinor.json.deviceToken })).status, 401);
    assert.equal((await req(ctx.baseUrl, 'GET', '/api/config', { token: selfGroup.json.deviceToken })).status, 200);
  } finally {
    await ctx.close();
  }
});

test('GET /privacy supports English via ?lang=en and Accept-Language with IT default and Vary header', async () => {
  const ctx = await startServer();
  try {
    // Default Italian
    const itRes = await fetch(`${ctx.baseUrl}/privacy`);
    assert.equal(itRes.status, 200);
    assert.match(itRes.headers.get('vary') || '', /Accept-Language/i);
    const itHtml = await itRes.text();
    assert.match(itHtml, /<html lang="it">/i);
    assert.match(itHtml, /Informativa sulla privacy/i);

    // Query override ?lang=en
    const enQueryRes = await fetch(`${ctx.baseUrl}/privacy?lang=en`, {
      headers: { 'Accept-Language': 'it-IT,it;q=0.9' },
    });
    assert.equal(enQueryRes.status, 200);
    const enQueryHtml = await enQueryRes.text();
    assert.match(enQueryHtml, /<html lang="en">/i);
    assert.match(enQueryHtml, /Privacy Policy/i);
    assert.match(enQueryHtml, /for yourself or for your child/i);
    assert.equal(/<script\b/i.test(enQueryHtml), false);
    assert.equal(/src\s*=\s*["']https?:/i.test(enQueryHtml), false);

    // Accept-Language: en
    const enHeaderRes = await fetch(`${ctx.baseUrl}/privacy`, {
      headers: { 'Accept-Language': 'en-US,en;q=0.9,it;q=0.5' },
    });
    assert.equal(enHeaderRes.status, 200);
    assert.match(await enHeaderRes.text(), /<html lang="en">/i);

    // Query override ?lang=it beats Accept-Language: en
    const itQueryRes = await fetch(`${ctx.baseUrl}/privacy?lang=it`, {
      headers: { 'Accept-Language': 'en-US,en;q=0.9' },
    });
    assert.equal(itQueryRes.status, 200);
    assert.match(await itQueryRes.text(), /<html lang="it">/i);
    assert.equal(enQueryHtml.toLowerCase().includes('90 days'), false, 'EN privacy page must not mention 90-day deletion');
    assert.ok(enQueryHtml.toLowerCase().includes('no automatic expiration'));
  } finally {
    await ctx.close();
  }
});

test('limit exemptions sync and exclude exempt usage from global and device limits without bypassing category/app limits', async () => {
  const ctx = await startServer();
  try {
    const devA = await createFamily(ctx, { deviceId: 'dev-a', deviceName: 'Tablet A' });
    const familyCode = devA.json.familyCode;
    const tokenA = devA.json.deviceToken;
    const devB = await joinFamily(ctx, familyCode, { deviceId: 'dev-b', deviceName: 'Phone B' });
    const tokenB = devB.json.deviceToken;

    const baseCfg = devA.json.config;
    const nextCfg = {
      ...baseCfg,
      globalDailyLimitMinutes: 60,
      globalExemptCategoryIds: ['utility'],
      globalExemptPackages: ['com.roblox.client'],
      deviceDailyLimitMinutes: 45,
      deviceExemptCategoryIds: ['utility'],
      deviceExemptPackages: [],
      deviceExemptionsByDevice: {
        // Explicit empty override on dev-b: must NOT inherit utility exemption
        'dev-b': { categoryIds: [], packages: [] },
      },
      categories: baseCfg.categories.map((c) => {
        if (c.id === 'utility') return { ...c, dailyLimitMinutes: 30 };
        if (c.id === 'giochi') return { ...c, dailyLimitMinutes: 90 };
        return c;
      }),
      appOverrides: {
        'com.roblox.client': 20,
      },
      updatedAtMs: Date.now() + 1000,
    };

    const putRes = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenA,
      body: { config: nextCfg, updatedAtMs: nextCfg.updatedAtMs, updatedByDeviceId: 'dev-a' },
    });
    assert.equal(putRes.status, 200);
    assert.deepEqual(putRes.json.config.globalExemptCategoryIds, ['utility']);
    assert.deepEqual(putRes.json.config.globalExemptPackages, ['com.roblox.client']);
    assert.deepEqual(putRes.json.config.deviceExemptCategoryIds, ['utility']);
    assert.deepEqual(putRes.json.config.deviceExemptionsByDevice['dev-b'], { categoryIds: [], packages: [] });

    const today = getRomeDayKey();
    // dev-a: 40m whatsapp (utility, exempt from global & dev-a), 25m roblox (exempt from global, NOT dev-a), 20m fortnite (counts everywhere)
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tokenA,
      body: {
        deltas: [
          { eventId: 'e1', dayKey: today, packageName: 'com.whatsapp', seconds: 40 * 60, recordedAtMs: Date.now() },
          { eventId: 'e2', dayKey: today, packageName: 'com.roblox.client', seconds: 25 * 60, recordedAtMs: Date.now() },
          { eventId: 'e3', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 20 * 60, recordedAtMs: Date.now() },
        ],
      },
    });
    // dev-b: 50m whatsapp (dev-b has empty override -> counts toward dev-b device limit!)
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tokenB,
      body: {
        deltas: [
          { eventId: 'e4', dayKey: today, packageName: 'com.whatsapp', seconds: 50 * 60, recordedAtMs: Date.now() },
        ],
      },
    });

    const todayRes = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: tokenA });
    assert.equal(todayRes.status, 200);
    const t = todayRes.json.totals;

    // Raw total = 135m; global counted = only fortnite (20m)
    assert.equal(t.totalSeconds, 135 * 60);
    assert.equal(t.globalCountedSeconds, 20 * 60);
    assert.equal(t.globalBlocked, false);
    assert.equal(t.globalRemainingSeconds, 40 * 60);

    // dev-a: raw 85m, counted 45m (roblox 25m + fortnite 20m) -> blocked at 45m
    assert.equal(t.byDevice['dev-a'].usedSeconds, 85 * 60);
    assert.equal(t.byDevice['dev-a'].countedSeconds, 45 * 60);
    assert.equal(t.byDevice['dev-a'].blocked, true);
    assert.equal(t.byDevice['dev-a'].byPackage['com.whatsapp'], 40 * 60);

    // dev-b: explicit empty override -> raw 50m, counted 50m -> blocked at 45m
    assert.equal(t.byDevice['dev-b'].usedSeconds, 50 * 60);
    assert.equal(t.byDevice['dev-b'].countedSeconds, 50 * 60);
    assert.equal(t.byDevice['dev-b'].blocked, true);

    // Utility category limit (30m) and Roblox app override (20m) STILL block
    assert.equal(t.byCategory.utility.blocked, true);
    assert.equal(t.byPackage['com.roblox.client'].blocked, true);
    assert.equal(t.byPackage['com.epicgames.fortnite'].blocked, false);
  } finally {
    await ctx.close();
  }
});

test('downtime exemptPackages syncs with dedup/trim and defaults to empty array when omitted', async () => {
  const ctx = await startServer();
  try {
    const devA = await createFamily(ctx, { deviceId: 'dev-a', deviceName: 'Tablet A' });
    const tokenA = devA.json.deviceToken;
    assert.deepEqual(devA.json.config.downtime.exemptPackages, []);

    const baseCfg = devA.json.config;
    const withExempt = {
      ...baseCfg,
      downtime: {
        ...baseCfg.downtime,
        enabled: true,
        exemptPackages: ['  com.whatsapp  ', '', 'com.whatsapp', 'com.google.android.apps.maps'],
      },
      updatedAtMs: Date.now() + 1000,
    };
    const putRes = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenA,
      body: { config: withExempt, updatedAtMs: withExempt.updatedAtMs, updatedByDeviceId: 'dev-a' },
    });
    assert.equal(putRes.status, 200);
    assert.deepEqual(putRes.json.config.downtime.exemptPackages, ['com.whatsapp', 'com.google.android.apps.maps']);

    const getRes = await req(ctx.baseUrl, 'GET', '/api/config', { token: tokenA });
    assert.equal(getRes.status, 200);
    assert.deepEqual(getRes.json.config.downtime.exemptPackages, ['com.whatsapp', 'com.google.android.apps.maps']);

    // Legacy config omitting exemptPackages defaults to []
    const legacyDowntime = { ...baseCfg.downtime };
    delete legacyDowntime.exemptPackages;
    const legacyCfg = {
      ...baseCfg,
      downtime: legacyDowntime,
      updatedAtMs: Date.now() + 2000,
    };
    const putLegacy = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tokenA,
      body: { config: legacyCfg, updatedAtMs: legacyCfg.updatedAtMs, updatedByDeviceId: 'dev-a' },
    });
    assert.equal(putLegacy.status, 200);
    assert.deepEqual(putLegacy.json.config.downtime.exemptPackages, []);
  } finally {
    await ctx.close();
  }
});

test('legacy schemaVersion 2 usageByDay migrates idempotently to schemaVersion 3 with byDevicePackageCategory', async () => {
  const dataDir = makeTempDir();
  const tok = 'migration-test-token';
  const legacyState = {
    schemaVersion: 2,
    families: {
      fam_mig: {
        familyId: 'fam_mig',
        createdAtMs: 1_700_000_000_000,
        config: {
          childName: 'Leo',
          avatarColorHex: '#1A73E8',
          warningThresholdMinutes: 10,
          globalDailyLimitMinutes: null,
          categories: [{ id: 'giochi', name: 'Giochi', enabled: true, dailyLimitMinutes: null, packages: ['com.roblox.client'] }],
          exemptPackages: [],
          appOverrides: {},
          downtime: { enabled: false, startMinutes: 1260, endMinutes: 450, daysOfWeek: [1, 2, 3, 4, 5, 6, 7], exemptCategoryIds: [], exemptPackages: [] },
          dailyAdjustments: {},
          updatedAtMs: 1_700_000_000_000,
          updatedByDeviceId: 'd1',
        },
        configVersion: 1,
        updatedAtMs: 1_700_000_000_000,
        updatedByDeviceId: 'd1',
        devices: { d1: { deviceId: 'd1', deviceName: 'Tablet', tokenHash: hashToken(tok), createdAtMs: 1, lastSeenAtMs: 1 } },
        pairingCodes: {},
        seenEventIds: {},
        usageByDay: {
          '2024-03-10': { resetVersion: 0, byDevicePackage: { d1: { 'com.roblox.client': 1500, 'com.unknown.app': 300 } } },
        },
      },
    },
    authCodes: {},
  };
  fs.writeFileSync(path.join(dataDir, 'state.json'), JSON.stringify(legacyState, null, 2));

  const ctx = await startServer({ dataDir });
  try {
    assert.equal(ctx.store.state.schemaVersion, 3);
    const b = ctx.store.state.families.fam_mig.usageByDay['2024-03-10'];
    assert.deepEqual(b.byDevicePackageCategory.d1['com.roblox.client'], { giochi: 1500 });
    assert.deepEqual(b.byDevicePackageCategory.d1['com.unknown.app'], { __none__: 300 });
    assert.equal(b.byDevicePackage.d1['com.roblox.client'], 1500);

    const sAll = await req(ctx.baseUrl, 'GET', '/api/stats?range=all', { token: tok });
    assert.equal(sAll.status, 200);
    assert.equal(sAll.json.earliestDay, '2024-03-10');
    assert.equal(sAll.json.totalSeconds, 1800);
    assert.equal(sAll.json.byCategory.giochi.totalSeconds, 1500);
  } finally {
    await ctx.close();
    fs.rmSync(dataDir, { recursive: true, force: true });
  }
});

test('GET /api/stats/export exports CSV and JSON with escaping and range filtering', async () => {
  const ctx = await startServer();
  try {
    const f = await createFamily(ctx, { deviceId: 'tab-1', deviceName: 'Tablet, "Pro"' });
    const tok = f.json.deviceToken;

    assert.equal((await req(ctx.baseUrl, 'GET', '/api/stats/export?format=xml', { token: tok })).status, 400);

    const family = ctx.store.state.families[f.json.familyId];
    family.usageByDay['2026-01-10'] = {
      resetVersion: 0,
      byDevicePackage: { 'tab-1': { 'com.roblox.client': 900 } },
      byDevicePackageCategory: { 'tab-1': { 'com.roblox.client': { giochi: 900 } } },
    };
    family.usageByDay['2026-12-20'] = {
      resetVersion: 0,
      byDevicePackage: { 'tab-1': { 'com.google.android.youtube': 1800 } },
      byDevicePackageCategory: { 'tab-1': { 'com.google.android.youtube': { intrattenimento: 1800 } } },
    };
    ctx.store.save();

    // CSV full export
    const csvRes = await fetch(`${ctx.baseUrl}/api/stats/export?format=csv`, {
      headers: { Authorization: `Bearer ${tok}` },
    });
    assert.equal(csvRes.status, 200);
    assert.match(csvRes.headers.get('content-type') || '', /text\/csv/i);
    assert.match(csvRes.headers.get('content-disposition') || '', /\.csv"/i);
    const csvText = await csvRes.text();
    assert.ok(csvText.startsWith('date,device_id,device_name,category_id,category_name,package_name,seconds,minutes\n'));
    assert.ok(csvText.includes('"Tablet, ""Pro"""'));
    assert.ok(csvText.includes('2026-01-10'));
    assert.ok(csvText.includes('2026-12-20'));

    // JSON range export
    const jsonRes = await req(ctx.baseUrl, 'GET', '/api/stats/export?format=json&from=2026-12-01&to=2026-12-31', { token: tok });
    assert.equal(jsonRes.status, 200);
    assert.equal(jsonRes.json.totalSeconds, 1800);
    assert.equal(jsonRes.json.records.length, 1);
    assert.equal(jsonRes.json.records[0].dayKey, '2026-12-20');
  } finally {
    await ctx.close();
  }
});

test('DELETE /api/stats/history deletes selected range or all history and blocks stale pre-delete deltas', async () => {
  let fakeNow = Date.now();
  const ctx = await startServer({ nowFn: () => fakeNow });
  try {
    const f = await createFamily(ctx, { deviceId: 'tab-1', deviceName: 'Tablet' });
    const tok = f.json.deviceToken;
    const today = getRomeDayKey(fakeNow);

    assert.equal((await req(ctx.baseUrl, 'DELETE', '/api/stats/history')).status, 401);

    const family = ctx.store.state.families[f.json.familyId];
    family.usageByDay['2025-05-01'] = { resetVersion: 0, byDevicePackage: { 'tab-1': { 'com.roblox.client': 600 } } };
    family.usageByDay['2026-06-01'] = { resetVersion: 0, byDevicePackage: { 'tab-1': { 'com.roblox.client': 1200 } } };
    family.usageByDay[today] = {
      resetVersion: 0,
      byDevicePackage: { 'tab-1': { 'com.roblox.client': 300 } },
      byDevicePackageCategory: { 'tab-1': { 'com.roblox.client': { giochi: 300 } } },
    };
    ctx.store.save();

    // Bad range -> 400
    assert.equal((await req(ctx.baseUrl, 'DELETE', '/api/stats/history', {
      token: tok,
      body: { from: '2026-07-01', to: '2026-06-01' },
    })).status, 400);

    // Delete range covering only 2025
    const delRange = await req(ctx.baseUrl, 'DELETE', '/api/stats/history', {
      token: tok,
      body: { from: '2025-01-01', to: '2025-12-31' },
    });
    assert.equal(delRange.status, 200);
    assert.equal(delRange.json.deletedDays, 1);
    assert.equal(Boolean(family.usageByDay['2025-05-01']), false);
    assert.equal(Boolean(family.usageByDay['2026-06-01']), true);

    // Delete ALL history
    const preDeleteTs = fakeNow;
    fakeNow += 5_000;
    const delAll = await req(ctx.baseUrl, 'DELETE', '/api/stats/history', { token: tok, body: {} });
    assert.equal(delAll.status, 200);
    assert.equal(delAll.json.totals.totalSeconds, 0);
    assert.equal(Boolean(family.usageByDay['2026-06-01']), false);

    // Stale delta recorded before delete is rejected
    const stale = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tok,
      body: { deltas: [{ eventId: 'stale-hist', dayKey: today, packageName: 'com.roblox.client', seconds: 300, recordedAtMs: preDeleteTs }] },
    });
    assert.equal(stale.json.accepted, 0);
    assert.equal(stale.json.rejected, 1);
  } finally {
    await ctx.close();
  }
});

test('round 27: uncategorized deltas count in total/device, block when limits reached, appear as Senza categoria in stats/export without duplicates', async () => {
  const ctx = await startServer();
  try {
    const devA = await createFamily(ctx, { deviceId: 'dev-a', deviceName: 'Tablet A' });
    const tok = devA.json.deviceToken;
    const today = getRomeDayKey();

    // Configure global limit 60m, always-free app, global-exempt app
    const cfg = structuredClone(devA.json.config);
    cfg.globalDailyLimitMinutes = 60;
    cfg.defaultCategoryId = 'giochi';
    cfg.exemptPackages = ['com.example.alwaysfree'];
    cfg.globalExemptPackages = ['com.example.gexempt'];
    cfg.updatedAtMs = Date.now() + 1000;
    await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tok,
      body: { config: cfg, updatedAtMs: cfg.updatedAtMs, updatedByDeviceId: 'dev-a' },
    });

    // Push explicit categoryId: null (must stay uncategorized even though defaultCategoryId='giochi')
    // Push duplicate eventId -> must not double count
    // Push same app later with categoryId: 'utility' -> sums cleanly
    const push1 = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tok,
      body: {
        deltas: [
          { eventId: 'r27-1', dayKey: today, packageName: 'com.example.uncat', categoryId: null, seconds: 2400 },
          { eventId: 'r27-1', dayKey: today, packageName: 'com.example.uncat', categoryId: null, seconds: 2400 },
          { eventId: 'r27-2', dayKey: today, packageName: 'com.example.alwaysfree', categoryId: null, seconds: 1200 },
          { eventId: 'r27-3', dayKey: today, packageName: 'com.example.gexempt', categoryId: null, seconds: 600 },
          { eventId: 'r27-4', dayKey: today, packageName: 'com.example.uncat', categoryId: 'utility', seconds: 1200 },
        ],
      },
    });
    assert.equal(push1.status, 200);
    assert.equal(push1.json.accepted, 4);
    assert.equal(push1.json.duplicates, 1);

    // Move com.example.uncat to exempt? No, make sure totals count totalSeconds independently
    const todayRes = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: tok });
    const t = todayRes.json.totals;
    assert.equal(t.totalSeconds, 5400);
    assert.equal(t.byDevice['dev-a'].usedSeconds, 5400);
    // alwaysfree (1200) and gexempt (600) are exempt from global -> counted = 3600 (60m) -> globalBlocked = true
    assert.equal(t.globalCountedSeconds, 3600);
    assert.equal(t.globalBlocked, true);
    assert.equal(t.byPackage['com.example.alwaysfree'].blocked, false);
    assert.equal(t.byPackage['com.example.gexempt'].blocked, false);
    assert.ok(!t.byCategory.__uncategorized__);

    // Push an uncategorized app with NO defaultCategoryId and verify blocked: true when globalBlocked
    const cfgNoDef = structuredClone(todayRes.json.totals ? cfg : devA.json.config);
    cfgNoDef.defaultCategoryId = null;
    cfgNoDef.updatedAtMs = Date.now() + 2000;
    await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: tok,
      body: { config: cfgNoDef, updatedAtMs: cfgNoDef.updatedAtMs, updatedByDeviceId: 'dev-a' },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tok,
      body: {
        deltas: [
          { eventId: 'r27-5', dayKey: today, packageName: 'com.example.brandnew', seconds: 300 },
        ],
      },
    });
    const todayAfter = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: tok });
    const t2 = todayAfter.json.totals;
    assert.equal(t2.totalSeconds, 5700);
    assert.equal(t2.byPackage['com.example.brandnew'].categoryId, null);
    assert.equal(t2.byPackage['com.example.brandnew'].blocked, true);
    assert.ok(t2.blockedPackages.includes('com.example.brandnew'));
    assert.ok(t2.uncategorizedSeconds >= 300);
    assert.ok(todayAfter.json.history7Days[todayAfter.json.history7Days.length - 1].byCategorySeconds.__uncategorized__ >= 300);

    // Stats and exports show Senza categoria
    const stats = await req(ctx.baseUrl, 'GET', '/api/stats?days=7', { token: tok });
    assert.equal(stats.status, 200);
    assert.equal(stats.json.byCategory.__uncategorized__.name, 'Senza categoria');
    assert.equal(stats.json.byCategory.__uncategorized__.totalSeconds, 4500);
    assert.equal(stats.json.byCategory.utility.totalSeconds, 1200);
    assert.equal(stats.json.totalSeconds, 5700);

    const csvRes = await fetch(`${ctx.baseUrl}/api/stats/export?format=csv&days=7`, {
      headers: { Authorization: `Bearer ${tok}` },
    });
    const csvText = await csvRes.text();
    assert.ok(csvText.includes(',,Senza categoria,com.example.brandnew,300,5.00'));

    const jsonExp = await req(ctx.baseUrl, 'GET', '/api/stats/export?format=json&days=7', { token: tok });
    const rec = jsonExp.json.records.find((r) => r.packageName === 'com.example.brandnew');
    assert.equal(rec.categoryId, null);
    assert.equal(rec.categoryName, 'Senza categoria');
  } finally {
    await ctx.close();
  }
});

test('round 27: idempotent migration reconciles partial schemaVersion 3 mismatches without double counting', async () => {
  const dataDir = makeTempDir();
  const tok = 'mig-r27-token';
  const state = {
    schemaVersion: 3,
    families: {
      fam_r27: {
        familyId: 'fam_r27',
        createdAtMs: 1_700_000_000_000,
        config: {
          childName: 'Mia',
          categories: [{ id: 'giochi', name: 'Giochi', enabled: true, dailyLimitMinutes: null, packages: ['com.roblox.client'] }],
          exemptPackages: [],
          appOverrides: {},
          downtime: { enabled: false, startMinutes: 1260, endMinutes: 450, daysOfWeek: [1, 2, 3, 4, 5, 6, 7], exemptCategoryIds: [], exemptPackages: [] },
          dailyAdjustments: {},
          updatedAtMs: 1_700_000_000_000,
          updatedByDeviceId: 'd1',
        },
        configVersion: 1,
        updatedAtMs: 1_700_000_000_000,
        updatedByDeviceId: 'd1',
        devices: { d1: { deviceId: 'd1', deviceName: 'Phone', tokenHash: hashToken(tok), createdAtMs: 1, lastSeenAtMs: 1 } },
        pairingCodes: {},
        seenEventIds: {},
        usageByDay: {
          '2026-12-20': {
            resetVersion: 0,
            byDevicePackage: {
              d1: {
                'com.example.partial': 1000,
              },
            },
            byDevicePackageCategory: {
              d1: {
                'com.example.partial': { __none__: 600 },
                'com.example.onlycat': { __none__: 400 },
              },
            },
          },
        },
      },
    },
    authCodes: {},
  };
  fs.writeFileSync(path.join(dataDir, 'state.json'), JSON.stringify(state, null, 2));

  const ctx = await startServer({ dataDir });
  try {
    const b = ctx.store.state.families.fam_r27.usageByDay['2026-12-20'];
    assert.deepEqual(b.byDevicePackageCategory.d1['com.example.partial'], { __none__: 1000 });
    assert.equal(b.byDevicePackage.d1['com.example.onlycat'], 400);

    // Reloading again is strictly idempotent
    const stats = await req(ctx.baseUrl, 'GET', '/api/stats?from=2026-12-20&to=2026-12-20', { token: tok });
    assert.equal(stats.json.totalSeconds, 1400);
    assert.equal(stats.json.byCategory.__uncategorized__.totalSeconds, 1400);
  } finally {
    await ctx.close();
    fs.rmSync(dataDir, { recursive: true, force: true });
  }
});

test('round 28: globalExemptDeviceIds and categoryExemptPackages sync, default empty, and compute totals accurately', async () => {
  const ctx = await startServer();
  try {
    const devA = await createFamily(ctx, { deviceId: 'tab-exempt', deviceName: 'Tablet Free' });
    assert.deepEqual(devA.json.config.globalExemptDeviceIds, []);
    assert.deepEqual(devA.json.config.categoryExemptPackages, []);

    const devB = await req(ctx.baseUrl, 'POST', '/api/families/join', {
      body: { familyCode: devA.json.familyCode, deviceId: 'phone-main', deviceName: 'Phone Main' },
    });
    assert.equal(devB.status, 200);

    // Config omitting new fields stays backward-compatible (defaults to [])
    const legacyCfg = structuredClone(devA.json.config);
    delete legacyCfg.globalExemptDeviceIds;
    delete legacyCfg.categoryExemptPackages;
    legacyCfg.updatedAtMs = Date.now() + 500;
    const putLegacy = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: devA.json.deviceToken,
      body: { config: legacyCfg, updatedAtMs: legacyCfg.updatedAtMs, updatedByDeviceId: 'tab-exempt' },
    });
    assert.equal(putLegacy.status, 200);
    assert.deepEqual(putLegacy.json.config.globalExemptDeviceIds, []);
    assert.deepEqual(putLegacy.json.config.categoryExemptPackages, []);

    // Configure global limit 30m, category giochi limit 30m, tab-exempt exempt from global, roblox exempt from category
    const cfg = structuredClone(putLegacy.json.config);
    cfg.globalDailyLimitMinutes = 30;
    cfg.globalExemptDeviceIds = ['  tab-exempt  ', 'tab-exempt', ''];
    cfg.categoryExemptPackages = ['  com.roblox.client ', 'com.roblox.client', ''];
    cfg.categories = cfg.categories.map((c) => (c.id === 'giochi' ? { ...c, dailyLimitMinutes: 30 } : c));
    cfg.deviceLimitOverrides = { 'tab-exempt': null };
    cfg.updatedAtMs = Date.now() + 2000;
    const putCfg = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: devA.json.deviceToken,
      body: { config: cfg, updatedAtMs: cfg.updatedAtMs, updatedByDeviceId: 'tab-exempt' },
    });
    assert.equal(putCfg.status, 200);
    assert.deepEqual(putCfg.json.config.globalExemptDeviceIds, ['tab-exempt']);
    assert.deepEqual(putCfg.json.config.categoryExemptPackages, ['com.roblox.client']);

    const today = getRomeDayKey();
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: devA.json.deviceToken,
      body: {
        deltas: [
          { eventId: 'r28-1', dayKey: today, packageName: 'com.roblox.client', seconds: 2400 },
        ],
      },
    });
    await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: devB.json.deviceToken,
      body: {
        deltas: [
          { eventId: 'r28-2', dayKey: today, packageName: 'com.epicgames.fortnite', seconds: 1800 },
        ],
      },
    });

    const todayRes = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: devB.json.deviceToken });
    const t = todayRes.json.totals;
    assert.equal(t.totalSeconds, 4200);
    // tab-exempt (2400s) is excluded from globalCountedSeconds; phone-main (1800s) hits 30m limit
    assert.equal(t.globalCountedSeconds, 1800);
    assert.equal(t.globalBlocked, true);
    // giochi usedSeconds = 4200s, countedSeconds excludes roblox (2400s) = 1800s -> blocked
    assert.equal(t.byCategory.giochi.usedSeconds, 4200);
    assert.equal(t.byCategory.giochi.countedSeconds, 1800);
    assert.equal(t.byCategory.giochi.blocked, true);
    // fortnite is blocked (global + category)
    assert.equal(t.byPackage['com.epicgames.fortnite'].blocked, true);
    assert.ok(t.blockedPackages.includes('com.epicgames.fortnite'));
    // Note: server byPackage is family-wide, so when globalBlocked is true a non-global-exempt app
    // stays blocked for non-exempt devices. Raising global limit isolates categoryExemptPackages:
    const cfgCatOnly = structuredClone(putCfg.json.config);
    cfgCatOnly.globalDailyLimitMinutes = 60;
    cfgCatOnly.updatedAtMs = cfg.updatedAtMs + 1000;
    const putCatOnly = await req(ctx.baseUrl, 'PUT', '/api/config', {
      token: devA.json.deviceToken,
      body: { config: cfgCatOnly, updatedAtMs: cfgCatOnly.updatedAtMs, updatedByDeviceId: 'tab-exempt' },
    });
    assert.equal(putCatOnly.status, 200);
    const todayCatOnly = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: devB.json.deviceToken });
    const t2 = todayCatOnly.json.totals;
    assert.equal(t2.globalBlocked, false);
    assert.equal(t2.byCategory.giochi.blocked, true);
    assert.equal(t2.byPackage['com.roblox.client'].blocked, false);
    assert.equal(t2.byPackage['com.epicgames.fortnite'].blocked, true);
    assert.ok(!t2.blockedPackages.includes('com.roblox.client'));
    assert.ok(t2.blockedPackages.includes('com.epicgames.fortnite'));
  } finally {
    await ctx.close();
  }
});

test('round 32: Europe/Rome day boundary attribution (CET winter and CEST summer)', async () => {
  // Winter CET (UTC+1)
  assert.equal(getRomeDayKey(Date.parse('2026-12-24T22:59:59Z')), '2026-12-24');
  assert.equal(getRomeDayKey(Date.parse('2026-12-24T23:00:00Z')), '2026-12-25');
  // Summer CEST (UTC+2)
  assert.equal(getRomeDayKey(Date.parse('2026-07-10T21:59:59Z')), '2026-07-10');
  assert.equal(getRomeDayKey(Date.parse('2026-07-10T22:00:00Z')), '2026-07-11');

  const fixedNowMs = Date.parse('2026-12-24T23:05:00Z'); // 2026-12-25 00:05 Europe/Rome
  const ctx = await startServer({ nowFn: () => fixedNowMs });
  try {
    const devA = await createFamily(ctx, { deviceId: 'pixel-9', deviceName: 'Pixel 9' });
    const tok = devA.json.deviceToken;

    const push = await req(ctx.baseUrl, 'POST', '/api/usage/deltas', {
      token: tok,
      body: {
        deltas: [
          {
            eventId: 'r32-midnight-today',
            dayKey: '2026-12-25',
            packageName: 'com.google.android.youtube',
            categoryId: 'intrattenimento',
            seconds: 180,
            recordedAtMs: fixedNowMs,
          },
        ],
      },
    });
    assert.equal(push.status, 200);
    assert.equal(push.json.today, '2026-12-25');
    assert.equal(push.json.accepted, 1);
    assert.equal(push.json.totals.dayKey, '2026-12-25');
    assert.equal(push.json.totals.totalSeconds, 180);

    const todayRes = await req(ctx.baseUrl, 'GET', '/api/usage/today', { token: tok });
    assert.equal(todayRes.json.today, '2026-12-25');
    assert.equal(todayRes.json.totals.totalSeconds, 180);
    assert.equal(todayRes.json.totals.byCategory.intrattenimento.usedSeconds, 180);

    const stats = await req(ctx.baseUrl, 'GET', '/api/stats?days=7', { token: tok });
    assert.equal(stats.status, 200);
    assert.equal(stats.json.today, '2026-12-25');
    const yest = stats.json.daysList.find((d) => d.dayKey === '2026-12-24');
    const today = stats.json.daysList.find((d) => d.dayKey === '2026-12-25');
    assert.equal(yest.totalSeconds, 0);
    assert.equal(today.totalSeconds, 180);
    assert.equal(today.byCategory.intrattenimento, 180);
  } finally {
    await ctx.close();
  }
});
