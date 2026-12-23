import http from 'node:http';
import {
  JsonStore,
  createDefaultConfig,
  generateId,
  generatePairingCode,
  generateSalt,
  generateToken,
  hashOtp,
  hashToken,
  normalizeEmail,
  verifyOtpHash,
} from './store.js';
import { createSmtpMailer, formatSmtpErrorForLog } from './mailer.js';
import { STATS_RETENTION_DAYS, computeDayTotals, computeHistory7Days, computeRangeStats } from './limits.js';
import { TIME_ZONE, clampDeltaDayKey, getRomeDayKey } from './time.js';

const MAX_BODY_BYTES = 1024 * 1024;
const MAX_DELTA_BATCH = 500;
const MAX_DELTA_SECONDS = 3600;
const MAX_FUTURE_SKEW_MS = 5 * 60 * 1000;

function clampUpdatedAtMs(rawTs, nowMs) {
  const candidate = typeof rawTs === 'number' && Number.isFinite(rawTs) && rawTs > 0
    ? Math.round(rawTs)
    : nowMs;
  return Math.max(0, Math.min(candidate, nowMs + MAX_FUTURE_SKEW_MS));
}

function sanitizeString(value, fallback = '', maxLen = 120) {
  if (typeof value !== 'string') return fallback;
  const trimmed = value.trim();
  if (!trimmed) return fallback;
  return trimmed.slice(0, maxLen);
}

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
    ...extraHeaders,
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on('data', (chunk) => {
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        reject(Object.assign(new Error('Payload troppo grande'), { statusCode: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (chunks.length === 0) {
        resolve({});
        return;
      }
      try {
        const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'));
        if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
          reject(Object.assign(new Error('JSON oggetto atteso'), { statusCode: 400 }));
          return;
        }
        resolve(parsed);
      } catch {
        reject(Object.assign(new Error('JSON non valido'), { statusCode: 400 }));
      }
    });
    req.on('error', (err) => reject(err));
  });
}

function extractBearerToken(req) {
  const auth = req.headers.authorization;
  if (typeof auth !== 'string') return null;
  const match = /^Bearer\s+(.+)$/i.exec(auth.trim());
  return match ? match[1].trim() : null;
}

function sanitizePermissions(perms) {
  if (!perms || typeof perms !== 'object') {
    return {
      usageStats: false,
      overlay: false,
      accessibility: false,
      notifications: false,
      batteryUnrestricted: false,
      deviceAdmin: false,
    };
  }
  return {
    usageStats: Boolean(perms.usageStats),
    overlay: Boolean(perms.overlay),
    accessibility: Boolean(perms.accessibility),
    notifications: Boolean(perms.notifications),
    batteryUnrestricted: Boolean(perms.batteryUnrestricted),
    deviceAdmin: Boolean(perms.deviceAdmin),
  };
}

function computeRevokedPermissions(perms) {
  const p = sanitizePermissions(perms);
  const missing = [];
  if (!p.usageStats) missing.push('usageStats');
  if (!p.overlay) missing.push('overlay');
  if (!p.notifications) missing.push('notifications');
  if (!p.batteryUnrestricted) missing.push('batteryUnrestricted');
  return missing;
}

function serializeDevices(family, todayKey) {
  const totals = computeDayTotals(family, todayKey);
  return Object.values(family.devices || {})
    .map((d) => ({
      deviceId: d.deviceId,
      deviceName: d.deviceName,
      createdAtMs: d.createdAtMs,
      lastSeenAtMs: d.lastSeenAtMs,
      appVersion: d.appVersion || '',
      permissions: sanitizePermissions(d.permissions),
      revokedPermissions: computeRevokedPermissions(d.permissions),
      todaySeconds: totals.byDevice[d.deviceId]?.usedSeconds || 0,
    }))
    .sort((a, b) => (b.lastSeenAtMs || 0) - (a.lastSeenAtMs || 0));
}

function validateAndNormalizeConfig(input, fallback, nowMs, callerDeviceId) {
  if (!input || typeof input !== 'object') return null;
  const categories = Array.isArray(input.categories)
    ? input.categories
        .filter((c) => c && typeof c === 'object' && typeof c.id === 'string' && c.id.trim())
        .map((c) => {
          const perDayLimits = {};
          if (c.perDayLimits && typeof c.perDayLimits === 'object') {
            for (const [k, v] of Object.entries(c.perDayLimits)) {
              const dayNum = Number(k);
              if (dayNum >= 1 && dayNum <= 7) {
                if (v === null) {
                  perDayLimits[String(dayNum)] = null;
                } else if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
                  perDayLimits[String(dayNum)] = Math.min(1440, Math.round(v));
                }
              }
            }
          }
          const packages = Array.isArray(c.packages)
            ? Array.from(
                new Set(
                  c.packages
                    .filter((p) => typeof p === 'string' && p.trim().length > 0)
                    .map((p) => p.trim().slice(0, 180))
                )
              )
            : [];
          const dailyLimitMinutes =
            c.dailyLimitMinutes === null || c.dailyLimitMinutes === undefined
              ? null
              : typeof c.dailyLimitMinutes === 'number' &&
                Number.isFinite(c.dailyLimitMinutes) &&
                c.dailyLimitMinutes >= 0
                ? Math.min(1440, Math.round(c.dailyLimitMinutes))
                : null;
          return {
            id: sanitizeString(c.id, 'cat', 64),
            name: sanitizeString(c.name, 'Categoria', 60),
            icon: sanitizeString(c.icon, 'other', 32),
            colorHex: sanitizeString(c.colorHex, '#1A73E8', 16),
            enabled: c.enabled !== false,
            dailyLimitMinutes,
            perDayLimits,
            packages,
          };
        })
    : fallback.categories || [];

  // Enforce: one package in at most one category
  const assignedPkgs = new Set();
  for (const cat of categories) {
    cat.packages = cat.packages.filter((pkg) => {
      if (assignedPkgs.has(pkg)) return false;
      assignedPkgs.add(pkg);
      return true;
    });
  }

  const validCategoryIds = new Set(categories.map((c) => c.id));
  const rawDefaultCatId =
    typeof input.defaultCategoryId === 'string' && input.defaultCategoryId.trim()
      ? input.defaultCategoryId.trim().slice(0, 64)
      : null;
  const defaultCategoryId = rawDefaultCatId && validCategoryIds.has(rawDefaultCatId)
    ? rawDefaultCatId
    : null;

  const exemptPackages = Array.isArray(input.exemptPackages)
    ? Array.from(
        new Set(
          input.exemptPackages
            .filter((p) => typeof p === 'string' && p.trim().length > 0)
            .map((p) => p.trim().slice(0, 180))
            .filter((p) => !assignedPkgs.has(p))
        )
      )
    : [];

  const appOverrides = {};
  if (input.appOverrides && typeof input.appOverrides === 'object') {
    for (const [pkg, mins] of Object.entries(input.appOverrides)) {
      if (typeof pkg === 'string' && pkg.trim() && typeof mins === 'number' && Number.isFinite(mins) && mins >= 0) {
        appOverrides[pkg.trim().slice(0, 180)] = Math.min(1440, Math.round(mins));
      }
    }
  }

  const dtIn = input.downtime && typeof input.downtime === 'object' ? input.downtime : {};
  const daysOfWeek = Array.isArray(dtIn.daysOfWeek)
    ? Array.from(new Set(dtIn.daysOfWeek.map(Number).filter((n) => n >= 1 && n <= 7))).sort()
    : [1, 2, 3, 4, 5, 6, 7];

  const exemptCategoryIds = Array.isArray(dtIn.exemptCategoryIds)
    ? Array.from(new Set(dtIn.exemptCategoryIds.filter((s) => typeof s === 'string')))
    : [];

  const dailyAdjustments = {};
  if (input.dailyAdjustments && typeof input.dailyAdjustments === 'object') {
    for (const [dayKey, adj] of Object.entries(input.dailyAdjustments)) {
      if (!/^\d{4}-\d{2}-\d{2}$/.test(dayKey) || !adj || typeof adj !== 'object') continue;
      const extraByCategoryMinutes = {};
      if (adj.extraByCategoryMinutes && typeof adj.extraByCategoryMinutes === 'object') {
        for (const [catId, mins] of Object.entries(adj.extraByCategoryMinutes)) {
          if (typeof mins === 'number' && Number.isFinite(mins) && mins >= 0) {
            extraByCategoryMinutes[catId] = Math.min(1440, Math.round(mins));
          }
        }
      }
      const extraByDeviceMinutes = {};
      if (adj.extraByDeviceMinutes && typeof adj.extraByDeviceMinutes === 'object') {
        for (const [devId, mins] of Object.entries(adj.extraByDeviceMinutes)) {
          if (typeof mins === 'number' && Number.isFinite(mins) && mins >= 0) {
            extraByDeviceMinutes[devId] = Math.min(1440, Math.round(mins));
          }
        }
      }
      dailyAdjustments[dayKey] = {
        extraGlobalMinutes:
          typeof adj.extraGlobalMinutes === 'number' && Number.isFinite(adj.extraGlobalMinutes) && adj.extraGlobalMinutes >= 0
            ? Math.min(1440, Math.round(adj.extraGlobalMinutes))
            : 0,
        extraByCategoryMinutes,
        extraByDeviceMinutes,
      };
    }
  }

  const globalDailyLimitMinutes =
    input.globalDailyLimitMinutes === null || input.globalDailyLimitMinutes === undefined
      ? null
      : typeof input.globalDailyLimitMinutes === 'number' &&
        Number.isFinite(input.globalDailyLimitMinutes) &&
        input.globalDailyLimitMinutes >= 0
        ? Math.min(1440, Math.round(input.globalDailyLimitMinutes))
        : null;

  const deviceDailyLimitMinutes =
    input.deviceDailyLimitMinutes === null || input.deviceDailyLimitMinutes === undefined
      ? null
      : typeof input.deviceDailyLimitMinutes === 'number' &&
        Number.isFinite(input.deviceDailyLimitMinutes) &&
        input.deviceDailyLimitMinutes >= 0
        ? Math.min(1440, Math.round(input.deviceDailyLimitMinutes))
        : null;

  const devicePerDayLimits = {};
  if (input.devicePerDayLimits && typeof input.devicePerDayLimits === 'object') {
    for (const [k, v] of Object.entries(input.devicePerDayLimits)) {
      const dayNum = Number(k);
      if (dayNum >= 1 && dayNum <= 7) {
        if (v === null) {
          devicePerDayLimits[String(dayNum)] = null;
        } else if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
          devicePerDayLimits[String(dayNum)] = Math.min(1440, Math.round(v));
        }
      }
    }
  }

  // Preserva esplicitamente la distinzione tra chiave assente (= Predefinito) e valore null (= Illimitato)
  const deviceLimitOverrides = {};
  if (input.deviceLimitOverrides && typeof input.deviceLimitOverrides === 'object') {
    for (const [devId, v] of Object.entries(input.deviceLimitOverrides)) {
      const cleanDev = sanitizeString(devId, '', 64);
      if (!cleanDev) continue;
      if (v === null) {
        deviceLimitOverrides[cleanDev] = null;
      } else if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
        deviceLimitOverrides[cleanDev] = Math.min(1440, Math.round(v));
      }
    }
  }

  const updatedAtMs =
    typeof input.updatedAtMs === 'number' && Number.isFinite(input.updatedAtMs) && input.updatedAtMs > 0
      ? Math.round(input.updatedAtMs)
      : nowMs;

  return {
    childName: sanitizeString(input.childName, fallback.childName || 'Bambina', 48),
    avatarColorHex: sanitizeString(input.avatarColorHex, fallback.avatarColorHex || '#1A73E8', 16),
    warningThresholdMinutes:
      typeof input.warningThresholdMinutes === 'number' && Number.isFinite(input.warningThresholdMinutes)
        ? Math.max(1, Math.min(120, Math.round(input.warningThresholdMinutes)))
        : fallback.warningThresholdMinutes ?? 10,
    globalDailyLimitMinutes,
    deviceDailyLimitMinutes,
    devicePerDayLimits,
    deviceLimitOverrides,
    defaultCategoryId,
    exemptPackages,
    categories,
    appOverrides,
    downtime: {
      enabled: Boolean(dtIn.enabled),
      startMinutes:
        typeof dtIn.startMinutes === 'number' && Number.isFinite(dtIn.startMinutes)
          ? Math.max(0, Math.min(1439, Math.round(dtIn.startMinutes)))
          : 21 * 60,
      endMinutes:
        typeof dtIn.endMinutes === 'number' && Number.isFinite(dtIn.endMinutes)
          ? Math.max(0, Math.min(1439, Math.round(dtIn.endMinutes)))
          : 7 * 60 + 30,
      daysOfWeek,
      exemptCategoryIds,
    },
    dailyAdjustments,
    updatedAtMs,
    updatedByDeviceId: callerDeviceId,
  };
}

class SlidingWindowRateLimiter {
  constructor(maxRequests = 10, windowMs = 10 * 60 * 1000) {
    this.maxRequests = maxRequests;
    this.windowMs = windowMs;
    this.buckets = new Map();
  }

  check(key, nowMs = Date.now()) {
    const cutoff = nowMs - this.windowMs;
    const prev = this.buckets.get(key) || [];
    const recent = prev.filter((ts) => ts > cutoff);
    if (recent.length >= this.maxRequests) {
      const oldest = recent[0];
      const retryAfterSeconds = Math.max(1, Math.ceil((oldest + this.windowMs - nowMs) / 1000));
      this.buckets.set(key, recent);
      return { allowed: false, retryAfterSeconds };
    }
    recent.push(nowMs);
    this.buckets.set(key, recent);
    return { allowed: true, retryAfterSeconds: 0 };
  }
}

function getClientKey(req) {
  const forwarded = req.headers['x-forwarded-for'];
  if (typeof forwarded === 'string' && forwarded.trim()) {
    const parts = forwarded.split(',').map((s) => s.trim()).filter(Boolean);
    if (parts.length > 0) {
      return parts[parts.length - 1];
    }
  }
  return req.socket?.remoteAddress || 'unknown';
}

export function createAppServer({
  dataDir = process.env.DATA_DIR || './data',
  pairingTtlMs = 10 * 60 * 1000,
  rateLimitMax = 10,
  rateLimitWindowMs = 10 * 60 * 1000,
  otpTtlMs = 10 * 60 * 1000,
  otpMaxAttempts = 5,
  authIpRateLimitMax = 10,
  authEmailRateLimitMax = 5,
  authRateLimitWindowMs = 10 * 60 * 1000,
  mailTransport = createSmtpMailer(),
  nowFn = () => Date.now(),
} = {}) {
  const store = new JsonStore(dataDir);
  const pairingLimiter = new SlidingWindowRateLimiter(rateLimitMax, rateLimitWindowMs);
  const authIpLimiter = new SlidingWindowRateLimiter(authIpRateLimitMax, authRateLimitWindowMs);
  const authEmailLimiter = new SlidingWindowRateLimiter(authEmailRateLimitMax, authRateLimitWindowMs);
  const verifyIpLimiter = new SlidingWindowRateLimiter(rateLimitMax * 2, rateLimitWindowMs);

  function requireAuth(req, res) {
    const token = extractBearerToken(req);
    if (!token) {
      sendJson(res, 401, { error: 'Token mancante' });
      return null;
    }
    const found = store.findFamilyAndDeviceByToken(token);
    if (!found) {
      sendJson(res, 401, { error: 'Token non valido' });
      return null;
    }
    return found;
  }

  const server = http.createServer(async (req, res) => {
    try {
      const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
      const method = (req.method || 'GET').toUpperCase();
      const pathname = url.pathname;
      const nowMs = nowFn();
      const todayKey = getRomeDayKey(nowMs);

      if (store.pruneExpired(nowMs, todayKey)) {
        store.save();
      }

      // GET /health
      if (method === 'GET' && pathname === '/health') {
        sendJson(res, 200, {
          ok: true,
          status: 'ok',
          timeZone: TIME_ZONE,
          today: todayKey,
          serverTimeMs: nowMs,
        });
        return;
      }

      // POST /api/auth/request-code (email OTP passwordless)
      if (method === 'POST' && pathname === '/api/auth/request-code') {
        const clientKey = getClientKey(req);
        const ipRl = authIpLimiter.check(clientKey, nowMs);
        if (!ipRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppe richieste da questa rete. Riprova più tardi.' },
            { 'Retry-After': String(ipRl.retryAfterSeconds) }
          );
          return;
        }

        const body = await readJsonBody(req);
        const email = normalizeEmail(body.email);
        if (!email) {
          sendJson(res, 400, { error: 'Inserisci un indirizzo email valido.' });
          return;
        }

        const emailRl = authEmailLimiter.check(email, nowMs);
        if (!emailRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi codici richiesti per questa email. Riprova tra qualche minuto.' },
            { 'Retry-After': String(emailRl.retryAfterSeconds) }
          );
          return;
        }

        if (!mailTransport || !mailTransport.isConfigured()) {
          console.error('[auth] SMTP non configurato: impossibile inviare codice di accesso.');
          sendJson(res, 503, { error: 'Invio email temporaneamente non disponibile. Riprova più tardi.' });
          return;
        }

        const code = generatePairingCode();
        const salt = generateSalt();
        store.state.authCodes = store.state.authCodes || {};
        store.state.authCodes[`login:${email}`] = {
          purpose: 'login',
          salt,
          codeHash: hashOtp(code, salt),
          createdAtMs: nowMs,
          expiresAtMs: nowMs + otpTtlMs,
          attempts: 0,
          used: false,
        };
        store.save();

        try {
          await mailTransport.sendOtpEmail({
            to: email,
            code,
            ttlMinutes: Math.max(1, Math.round(otpTtlMs / 60_000)),
            purpose: 'login',
          });
        } catch (err) {
          delete store.state.authCodes[`login:${email}`];
          store.save();
          console.error(formatSmtpErrorForLog("[auth] Errore durante l'invio SMTP del codice", err, [email, code]));
          sendJson(res, 503, { error: 'Invio email temporaneamente non disponibile. Riprova più tardi.' });
          return;
        }

        // Risposta sempre generica (nessuna enumerazione account, mai codice in risposta)
        sendJson(res, 200, {
          ok: true,
          message: 'Se l\'indirizzo è valido, abbiamo inviato un codice di 6 cifre via email.',
          ttlSeconds: Math.round(otpTtlMs / 1000),
        });
        return;
      }

      // POST /api/auth/verify-code (crea o riusa famiglia legata all'email)
      if (method === 'POST' && pathname === '/api/auth/verify-code') {
        const clientKey = getClientKey(req);
        const ipRl = verifyIpLimiter.check(clientKey, nowMs);
        if (!ipRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi tentativi. Riprova più tardi.' },
            { 'Retry-After': String(ipRl.retryAfterSeconds) }
          );
          return;
        }

        const body = await readJsonBody(req);
        const email = normalizeEmail(body.email);
        if (!email) {
          sendJson(res, 400, { error: 'Inserisci un indirizzo email valido.' });
          return;
        }
        const code = typeof body.code === 'string' ? body.code.replace(/\D/g, '') : '';
        if (code.length !== 6) {
          sendJson(res, 400, { error: 'Il codice deve avere 6 cifre.' });
          return;
        }

        store.state.authCodes = store.state.authCodes || {};
        const loginKey = `login:${email}`;
        const entry = store.state.authCodes[loginKey];
        if (!entry || entry.used || entry.purpose !== 'login') {
          sendJson(res, 401, { error: 'Codice non valido o già utilizzato.' });
          return;
        }
        if (entry.expiresAtMs <= nowMs) {
          delete store.state.authCodes[loginKey];
          store.save();
          sendJson(res, 410, { error: 'Codice scaduto. Richiedine uno nuovo.' });
          return;
        }
        if (Number(entry.attempts || 0) >= otpMaxAttempts) {
          delete store.state.authCodes[loginKey];
          store.save();
          sendJson(res, 429, { error: 'Troppi tentativi errati. Richiedi un nuovo codice.' });
          return;
        }

        const matches = verifyOtpHash(code, entry.salt, entry.codeHash);
        if (!matches) {
          entry.attempts = Number(entry.attempts || 0) + 1;
          if (entry.attempts >= otpMaxAttempts) {
            delete store.state.authCodes[loginKey];
            store.save();
            sendJson(res, 429, { error: 'Troppi tentativi errati. Richiedi un nuovo codice.' });
            return;
          }
          store.save();
          sendJson(res, 401, { error: 'Codice non corretto.' });
          return;
        }

        // Consuma subito il codice monouso
        delete store.state.authCodes[loginKey];

        const deviceId = sanitizeString(body.deviceId, generateId('dev'), 64);
        const deviceName = sanitizeString(body.deviceName, 'Dispositivo Android', 60);
        const rawToken = generateToken();
        const existing = store.findFamilyByEmail(email);

        let familyId;
        let family;
        if (existing) {
          familyId = existing.familyId;
          family = existing.family;
          family.devices = family.devices || {};
          family.devices[deviceId] = {
            deviceId,
            deviceName,
            tokenHash: hashToken(rawToken),
            createdAtMs: family.devices[deviceId]?.createdAtMs || nowMs,
            lastSeenAtMs: nowMs,
            appVersion: sanitizeString(body.appVersion, '', 32),
            permissions: sanitizePermissions(body.permissions),
          };
        } else {
          familyId = generateId('fam');
          const baseConfig = createDefaultConfig(nowMs, deviceId);
          const config = body.config
            ? validateAndNormalizeConfig(body.config, baseConfig, nowMs, deviceId) || baseConfig
            : baseConfig;
          config.updatedAtMs = clampUpdatedAtMs(config.updatedAtMs, nowMs);
          config.updatedByDeviceId = deviceId;

          family = {
            familyId,
            email,
            createdAtMs: nowMs,
            config,
            configVersion: 1,
            updatedAtMs: config.updatedAtMs,
            updatedByDeviceId: deviceId,
            devices: {
              [deviceId]: {
                deviceId,
                deviceName,
                tokenHash: hashToken(rawToken),
                createdAtMs: nowMs,
                lastSeenAtMs: nowMs,
                appVersion: sanitizeString(body.appVersion, '', 32),
                permissions: sanitizePermissions(body.permissions),
              },
            },
            pairingCodes: {},
            seenEventIds: {},
            usageByDay: {},
          };
          store.state.families[familyId] = family;
        }

        store.save();
        const totals = computeDayTotals(family, todayKey);
        sendJson(res, 200, {
          familyId,
          email: family.email,
          deviceId,
          deviceToken: rawToken,
          config: family.config,
          configVersion: family.configVersion,
          updatedAtMs: family.updatedAtMs,
          updatedByDeviceId: family.updatedByDeviceId,
          today: todayKey,
          serverTimeMs: nowMs,
          totals,
        });
        return;
      }

      // POST /api/auth/pin-reset/request-code (scopo distinto 'pin-reset', auth richiesta)
      if (method === 'POST' && pathname === '/api/auth/pin-reset/request-code') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const email = normalizeEmail(auth.family.email);
        if (!email) {
          sendJson(res, 400, { error: 'Nessuna email collegata a questa famiglia.' });
          return;
        }

        const clientKey = getClientKey(req);
        const ipRl = authIpLimiter.check(clientKey, nowMs);
        if (!ipRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppe richieste da questa rete. Riprova più tardi.' },
            { 'Retry-After': String(ipRl.retryAfterSeconds) }
          );
          return;
        }
        const emailRl = authEmailLimiter.check(`pin-reset:${email}`, nowMs);
        if (!emailRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi codici richiesti. Riprova tra qualche minuto.' },
            { 'Retry-After': String(emailRl.retryAfterSeconds) }
          );
          return;
        }
        if (!mailTransport || !mailTransport.isConfigured()) {
          console.error('[pin-reset] SMTP non configurato: impossibile inviare codice reset PIN.');
          sendJson(res, 503, { error: 'Invio email temporaneamente non disponibile. Riprova più tardi.' });
          return;
        }

        const resetKey = `pin-reset:${email}`;
        const code = generatePairingCode();
        const salt = generateSalt();
        store.state.authCodes = store.state.authCodes || {};
        store.state.authCodes[resetKey] = {
          purpose: 'pin-reset',
          salt,
          codeHash: hashOtp(code, salt),
          createdAtMs: nowMs,
          expiresAtMs: nowMs + otpTtlMs,
          attempts: 0,
          used: false,
        };
        store.save();

        try {
          await mailTransport.sendOtpEmail({
            to: email,
            code,
            ttlMinutes: Math.max(1, Math.round(otpTtlMs / 60_000)),
            purpose: 'pin-reset',
          });
        } catch (err) {
          delete store.state.authCodes[resetKey];
          store.save();
          console.error(formatSmtpErrorForLog("[pin-reset] Errore durante l'invio SMTP del codice reset PIN", err, [email, code]));
          sendJson(res, 503, { error: 'Invio email temporaneamente non disponibile. Riprova più tardi.' });
          return;
        }

        sendJson(res, 200, {
          ok: true,
          message: 'Se l\'account è configurato, abbiamo inviato un codice per il cambio PIN via email.',
          ttlSeconds: Math.round(otpTtlMs / 1000),
        });
        return;
      }

      // POST /api/auth/pin-reset/verify-code (autorizza solo cambio PIN locale, non crea dispositivi/token)
      if (method === 'POST' && pathname === '/api/auth/pin-reset/verify-code') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const email = normalizeEmail(auth.family.email);
        if (!email) {
          sendJson(res, 400, { error: 'Nessuna email collegata a questa famiglia.' });
          return;
        }

        const clientKey = getClientKey(req);
        const ipRl = verifyIpLimiter.check(clientKey, nowMs);
        if (!ipRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi tentativi. Riprova più tardi.' },
            { 'Retry-After': String(ipRl.retryAfterSeconds) }
          );
          return;
        }

        const body = await readJsonBody(req);
        const code = typeof body.code === 'string' ? body.code.replace(/\D/g, '') : '';
        if (code.length !== 6) {
          sendJson(res, 400, { error: 'Il codice deve avere 6 cifre.' });
          return;
        }

        const resetKey = `pin-reset:${email}`;
        store.state.authCodes = store.state.authCodes || {};
        const entry = store.state.authCodes[resetKey];
        if (!entry || entry.used || entry.purpose !== 'pin-reset') {
          sendJson(res, 401, { error: 'Codice non valido o già utilizzato.' });
          return;
        }
        if (entry.expiresAtMs <= nowMs) {
          delete store.state.authCodes[resetKey];
          store.save();
          sendJson(res, 410, { error: 'Codice scaduto. Richiedine uno nuovo.' });
          return;
        }
        if (Number(entry.attempts || 0) >= otpMaxAttempts) {
          delete store.state.authCodes[resetKey];
          store.save();
          sendJson(res, 429, { error: 'Troppi tentativi errati. Richiedi un nuovo codice.' });
          return;
        }

        const matches = verifyOtpHash(code, entry.salt, entry.codeHash);
        if (!matches) {
          entry.attempts = Number(entry.attempts || 0) + 1;
          if (entry.attempts >= otpMaxAttempts) {
            delete store.state.authCodes[resetKey];
            store.save();
            sendJson(res, 429, { error: 'Troppi tentativi errati. Richiedi un nuovo codice.' });
            return;
          }
          store.save();
          sendJson(res, 401, { error: 'Codice non corretto.' });
          return;
        }

        delete store.state.authCodes[resetKey];
        store.save();
        sendJson(res, 200, { ok: true, authorized: true });
        return;
      }

      // POST /api/families — chiuso permanentemente: niente creazione anonima (ALLOW_NEW_FAMILIES non lo riapre)
      if (method === 'POST' && pathname === '/api/families') {
        sendJson(res, 403, {
          error: 'Creazione anonima disabilitata. Usa l\'accesso email con codice.',
        });
        return;
      }

      // POST /api/pairing/code (auth required)
      if (method === 'POST' && pathname === '/api/pairing/code') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const { family } = auth;
        family.pairingCodes = family.pairingCodes || {};

        let code = generatePairingCode();
        let guard = 0;
        while (
          Object.values(store.state.families).some((f) => f.pairingCodes?.[code] && !f.pairingCodes[code].used) &&
          guard < 20
        ) {
          code = generatePairingCode();
          guard += 1;
        }
        const expiresAtMs = nowMs + pairingTtlMs;
        family.pairingCodes[code] = {
          code,
          createdAtMs: nowMs,
          expiresAtMs,
          used: false,
          createdByDeviceId: auth.deviceId,
        };
        store.save();

        sendJson(res, 201, {
          code,
          expiresAtMs,
          ttlSeconds: Math.round(pairingTtlMs / 1000),
        });
        return;
      }

      // POST /api/pairing/redeem (rate-limited, no auth)
      if (method === 'POST' && pathname === '/api/pairing/redeem') {
        const clientKey = getClientKey(req);
        const rl = pairingLimiter.check(clientKey, nowMs);
        if (!rl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi tentativi di abbinamento. Riprova più tardi.' },
            { 'Retry-After': String(rl.retryAfterSeconds) }
          );
          return;
        }

        const body = await readJsonBody(req);
        const code = typeof body.code === 'string' ? body.code.replace(/\D/g, '') : '';
        if (code.length !== 6) {
          sendJson(res, 400, { error: 'Il codice di abbinamento deve avere 6 cifre.' });
          return;
        }

        let matched = null;
        for (const [familyId, family] of Object.entries(store.state.families)) {
          const entry = family.pairingCodes?.[code];
          if (entry && !entry.used) {
            matched = { familyId, family, entry };
            break;
          }
        }
        if (!matched) {
          sendJson(res, 404, { error: 'Codice non valido o già usato.' });
          return;
        }
        if (matched.entry.expiresAtMs <= nowMs) {
          delete matched.family.pairingCodes[code];
          store.save();
          sendJson(res, 410, { error: 'Codice scaduto.' });
          return;
        }

        matched.entry.used = true;
        matched.entry.usedAtMs = nowMs;

        const deviceId = sanitizeString(body.deviceId, generateId('dev'), 64);
        const deviceName = sanitizeString(body.deviceName, 'Nuovo dispositivo', 60);
        const rawToken = generateToken();
        matched.family.devices = matched.family.devices || {};
        matched.family.devices[deviceId] = {
          deviceId,
          deviceName,
          tokenHash: hashToken(rawToken),
          createdAtMs: nowMs,
          lastSeenAtMs: nowMs,
          appVersion: sanitizeString(body.appVersion, '', 32),
          permissions: sanitizePermissions(body.permissions),
        };
        store.save();

        sendJson(res, 201, {
          familyId: matched.familyId,
          deviceId,
          deviceToken: rawToken,
          config: matched.family.config,
          configVersion: matched.family.configVersion,
          updatedAtMs: matched.family.updatedAtMs,
          updatedByDeviceId: matched.family.updatedByDeviceId,
          today: todayKey,
          serverTimeMs: nowMs,
        });
        return;
      }

      // GET /api/config
      if (method === 'GET' && pathname === '/api/config') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const { family } = auth;
        sendJson(res, 200, {
          email: family.email || null,
          config: family.config,
          configVersion: family.configVersion,
          updatedAtMs: family.updatedAtMs,
          updatedByDeviceId: family.updatedByDeviceId,
          today: todayKey,
          serverTimeMs: nowMs,
        });
        return;
      }

      // PUT /api/config (LWW with updatedAtMs + deviceId tie-breaker)
      if (method === 'PUT' && pathname === '/api/config') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const body = await readJsonBody(req);
        const { family, deviceId } = auth;

        const incomingConfig = body.config && typeof body.config === 'object' ? body.config : body;
        const rawIncomingUpdatedAt =
          typeof body.updatedAtMs === 'number'
            ? Math.round(body.updatedAtMs)
            : typeof incomingConfig.updatedAtMs === 'number'
              ? Math.round(incomingConfig.updatedAtMs)
              : nowMs;
        const incomingUpdatedAt = clampUpdatedAtMs(rawIncomingUpdatedAt, nowMs);
        const incomingDeviceId = sanitizeString(
          body.updatedByDeviceId || incomingConfig.updatedByDeviceId,
          deviceId,
          64
        );

        const currentUpdatedAt = Number(family.updatedAtMs || 0);
        const currentDeviceId = String(family.updatedByDeviceId || '');

        const incomingWins =
          incomingUpdatedAt > currentUpdatedAt ||
          (incomingUpdatedAt === currentUpdatedAt && incomingDeviceId >= currentDeviceId);

        if (!incomingWins) {
          sendJson(res, 409, {
            accepted: false,
            conflict: true,
            config: family.config,
            configVersion: family.configVersion,
            updatedAtMs: family.updatedAtMs,
            updatedByDeviceId: family.updatedByDeviceId,
            today: todayKey,
            serverTimeMs: nowMs,
          });
          return;
        }

        const normalized = validateAndNormalizeConfig(
          incomingConfig,
          family.config,
          incomingUpdatedAt,
          incomingDeviceId
        );
        if (!normalized) {
          sendJson(res, 400, { error: 'Configurazione non valida.' });
          return;
        }
        normalized.updatedAtMs = incomingUpdatedAt;
        normalized.updatedByDeviceId = incomingDeviceId;

        family.config = normalized;
        family.configVersion = Number(family.configVersion || 0) + 1;
        family.updatedAtMs = incomingUpdatedAt;
        family.updatedByDeviceId = incomingDeviceId;
        store.save();

        sendJson(res, 200, {
          accepted: true,
          conflict: false,
          config: family.config,
          configVersion: family.configVersion,
          updatedAtMs: family.updatedAtMs,
          updatedByDeviceId: family.updatedByDeviceId,
          today: todayKey,
          serverTimeMs: nowMs,
        });
        return;
      }

      // POST /api/usage/deltas (idempotent by eventId UUID)
      if (method === 'POST' && pathname === '/api/usage/deltas') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const body = await readJsonBody(req);
        const deltas = Array.isArray(body.deltas) ? body.deltas : [];
        if (deltas.length > MAX_DELTA_BATCH) {
          sendJson(res, 400, { error: `Massimo ${MAX_DELTA_BATCH} delta per richiesta.` });
          return;
        }

        const { family, deviceId, device } = auth;
        family.seenEventIds = family.seenEventIds || {};
        family.usageByDay = family.usageByDay || {};

        let accepted = 0;
        let duplicates = 0;
        let rejected = 0;

        for (const delta of deltas) {
          if (!delta || typeof delta !== 'object') {
            rejected += 1;
            continue;
          }
          const eventId = typeof delta.eventId === 'string' ? delta.eventId.trim() : '';
          const packageName = typeof delta.packageName === 'string' ? delta.packageName.trim() : '';
          const seconds = Number(delta.seconds);
          if (!eventId || eventId.length > 128 || !packageName || packageName.length > 180) {
            rejected += 1;
            continue;
          }
          if (!Number.isFinite(seconds) || seconds <= 0 || seconds > MAX_DELTA_SECONDS) {
            rejected += 1;
            continue;
          }
          if (Object.prototype.hasOwnProperty.call(family.seenEventIds, eventId)) {
            duplicates += 1;
            continue;
          }

          const targetDay = clampDeltaDayKey(delta.dayKey, todayKey, 7);
          if (!targetDay) {
            rejected += 1;
            continue;
          }

          const recordedAtMs =
            typeof delta.recordedAtMs === 'number' && Number.isFinite(delta.recordedAtMs)
              ? Math.round(delta.recordedAtMs)
              : nowMs;

          const dayResetAtMs = Number(family.usageByDay[targetDay]?.resetAtMs || 0);
          if (dayResetAtMs > 0 && recordedAtMs <= dayResetAtMs) {
            // Scarta i delta registrati prima dell'ultimo azzeramento ma li segna come visti (dedup)
            family.seenEventIds[eventId] = nowMs;
            rejected += 1;
            continue;
          }

          family.seenEventIds[eventId] = nowMs;
          if (!family.usageByDay[targetDay]) {
            family.usageByDay[targetDay] = {
              resetVersion: 0,
              resetAtMs: 0,
              byDevicePackage: {},
              byDevicePackageCategory: {},
            };
          }
          const bucket = family.usageByDay[targetDay];
          bucket.byDevicePackage = bucket.byDevicePackage || {};
          if (!bucket.byDevicePackage[deviceId]) {
            bucket.byDevicePackage[deviceId] = {};
          }
          const prev = Number(bucket.byDevicePackage[deviceId][packageName] || 0);
          const rounded = Math.round(seconds);
          bucket.byDevicePackage[deviceId][packageName] = prev + rounded;

          // Aggregato storico: registra la categoria effettiva al momento dell'uso
          let recordedCatId = null;
          if (typeof delta.categoryId === 'string' && delta.categoryId.trim()) {
            recordedCatId = delta.categoryId.trim().slice(0, 64);
          } else {
            const cats = Array.isArray(family.config?.categories) ? family.config.categories : [];
            const explicit = cats.find((c) => c && Array.isArray(c.packages) && c.packages.includes(packageName));
            if (explicit) {
              recordedCatId = explicit.id;
            } else {
              const exempt = Array.isArray(family.config?.exemptPackages) && family.config.exemptPackages.includes(packageName);
              if (!exempt && family.config?.defaultCategoryId) {
                const defCat = cats.find((c) => c && c.id === family.config.defaultCategoryId && c.enabled);
                recordedCatId = defCat ? defCat.id : null;
              }
            }
          }
          const catKey = recordedCatId || '__none__';
          bucket.byDevicePackageCategory = bucket.byDevicePackageCategory || {};
          if (!bucket.byDevicePackageCategory[deviceId]) {
            bucket.byDevicePackageCategory[deviceId] = {};
          }
          if (!bucket.byDevicePackageCategory[deviceId][packageName]) {
            bucket.byDevicePackageCategory[deviceId][packageName] = {};
          }
          bucket.byDevicePackageCategory[deviceId][packageName][catKey] =
            Number(bucket.byDevicePackageCategory[deviceId][packageName][catKey] || 0) + rounded;

          accepted += 1;
        }

        device.lastSeenAtMs = nowMs;
        store.save();

        const totals = computeDayTotals(family, todayKey);
        sendJson(res, 200, {
          accepted,
          duplicates,
          rejected,
          today: todayKey,
          serverTimeMs: nowMs,
          totals,
        });
        return;
      }

      // GET /api/usage/today
      if (method === 'GET' && pathname === '/api/usage/today') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const { family } = auth;
        const totals = computeDayTotals(family, todayKey);
        const history7Days = computeHistory7Days(family, todayKey);
        sendJson(res, 200, {
          today: todayKey,
          serverTimeMs: nowMs,
          totals,
          history7Days,
        });
        return;
      }

      // GET /api/stats?days=7|30|90
      if (method === 'GET' && pathname === '/api/stats') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const rawDays = url.searchParams.get('days');
        let days = 7;
        if (rawDays !== null && rawDays !== '') {
          const parsed = Number(rawDays);
          if (!Number.isInteger(parsed) || parsed < 1 || parsed > STATS_RETENTION_DAYS) {
            sendJson(res, 400, { error: `Intervallo non valido: usa un intero tra 1 e ${STATS_RETENTION_DAYS} giorni.` });
            return;
          }
          days = parsed;
        }
        sendJson(res, 200, computeRangeStats(auth.family, todayKey, days));
        return;
      }

      // POST /api/usage/reset-today
      if (method === 'POST' && pathname === '/api/usage/reset-today') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const { family } = auth;
        family.usageByDay = family.usageByDay || {};
        const prevVersion = Number(family.usageByDay[todayKey]?.resetVersion || 0);
        family.usageByDay[todayKey] = {
          resetVersion: prevVersion + 1,
          resetAtMs: nowMs,
          byDevicePackage: {},
        };
        store.save();

        const totals = computeDayTotals(family, todayKey);
        sendJson(res, 200, {
          ok: true,
          today: todayKey,
          resetVersion: prevVersion + 1,
          resetAtMs: nowMs,
          totals,
        });
        return;
      }

      // POST /api/devices/heartbeat
      if (method === 'POST' && pathname === '/api/devices/heartbeat') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const body = await readJsonBody(req);
        const { family, device } = auth;
        device.lastSeenAtMs = nowMs;
        if (typeof body.deviceName === 'string' && body.deviceName.trim()) {
          device.deviceName = sanitizeString(body.deviceName, device.deviceName, 60);
        }
        if (typeof body.appVersion === 'string') {
          device.appVersion = sanitizeString(body.appVersion, device.appVersion || '', 32);
        }
        if (body.permissions && typeof body.permissions === 'object') {
          device.permissions = sanitizePermissions(body.permissions);
        }
        store.save();

        sendJson(res, 200, {
          ok: true,
          email: family.email || null,
          today: todayKey,
          serverTimeMs: nowMs,
          configVersion: family.configVersion,
          devices: serializeDevices(family, todayKey),
        });
        return;
      }

      // GET /api/devices
      if (method === 'GET' && pathname === '/api/devices') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const { family } = auth;
        sendJson(res, 200, {
          email: family.email || null,
          today: todayKey,
          devices: serializeDevices(family, todayKey),
        });
        return;
      }

      // PATCH /api/devices/:deviceId
      const deviceMatch = /^\/api\/devices\/([^/]+)$/.exec(pathname);
      if (deviceMatch && method === 'PATCH') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const targetId = decodeURIComponent(deviceMatch[1]);
        const target = auth.family.devices?.[targetId];
        if (!target) {
          sendJson(res, 404, { error: 'Dispositivo non trovato.' });
          return;
        }
        const body = await readJsonBody(req);
        const nextName = sanitizeString(body.deviceName, '', 60);
        if (!nextName) {
          sendJson(res, 400, { error: 'Nome dispositivo obbligatorio.' });
          return;
        }
        target.deviceName = nextName;
        store.save();
        sendJson(res, 200, {
          ok: true,
          devices: serializeDevices(auth.family, todayKey),
        });
        return;
      }

      // DELETE /api/devices/:deviceId
      if (deviceMatch && method === 'DELETE') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const targetId = decodeURIComponent(deviceMatch[1]);
        if (!auth.family.devices?.[targetId]) {
          sendJson(res, 404, { error: 'Dispositivo non trovato.' });
          return;
        }
        delete auth.family.devices[targetId];
        store.save();
        sendJson(res, 200, {
          ok: true,
          removedDeviceId: targetId,
          devices: serializeDevices(auth.family, todayKey),
        });
        return;
      }

      sendJson(res, 404, { error: 'Endpoint non trovato.' });
    } catch (err) {
      const status = Number.isInteger(err?.statusCode) ? err.statusCode : 500;
      const message = status >= 500 ? 'Errore interno del server.' : err.message;
      sendJson(res, status, { error: message });
    }
  });

  return { server, store };
}
