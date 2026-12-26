import fs from 'node:fs';
import http from 'node:http';
import {
  JsonStore,
  createDefaultConfig,
  generateFamilyCode,
  generateId,
  generatePairingCode,
  generateSalt,
  generateToken,
  hashFamilyCode,
  hashToken,
  normalizeFamilyCode,
  verifyFamilyCodeHash,
} from './store.js';
import {
  MAX_STATS_SPAN_DAYS,
  computeDayTotals,
  computeHistory7Days,
  computeRangeStats,
  exportStatsToCsv,
  exportStatsToJson,
} from './limits.js';
import { TIME_ZONE, clampDeltaDayKey, dayKeyToUtcDays, getRomeDayKey, isValidDayKey } from './time.js';
import { renderPrivacyHtml, resolvePrivacyLang } from './privacy.js';

const MAX_BODY_BYTES = 1024 * 1024;
const MAX_DELTA_BATCH = 500;
const MAX_DELTA_SECONDS = 3600;
const MAX_FUTURE_SKEW_MS = 5 * 60 * 1000;
const SERVER_APP_NAME = 'tempo-famiglia';
const SERVER_VERSION = (() => {
  try {
    const pkg = JSON.parse(fs.readFileSync(new URL('../package.json', import.meta.url), 'utf8'));
    return typeof pkg.version === 'string' && pkg.version.trim() ? pkg.version.trim() : '1.0.0';
  } catch {
    return '1.0.0';
  }
})();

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

function parseStatsQuery(url, { defaultAll = false } = {}) {
  const rawRange = (url.searchParams.get('range') || '').trim().toLowerCase();
  const rawAll = (url.searchParams.get('all') || '').trim().toLowerCase();
  const rawFrom = url.searchParams.get('from');
  const rawTo = url.searchParams.get('to');
  const rawDays = url.searchParams.get('days');

  const hasAny =
    Boolean(rawRange) ||
    Boolean(rawAll) ||
    (rawFrom !== null && rawFrom !== '') ||
    (rawTo !== null && rawTo !== '') ||
    (rawDays !== null && rawDays !== '');

  if (!hasAny) {
    return { ok: true, options: defaultAll ? { all: true } : { days: 7 } };
  }
  if (rawRange === 'all' || rawAll === '1' || rawAll === 'true') {
    return { ok: true, options: { all: true } };
  }
  if (rawFrom !== null || rawTo !== null) {
    const from = (rawFrom || '').trim();
    const to = (rawTo || '').trim();
    if (!isValidDayKey(from) || !isValidDayKey(to)) {
      return { ok: false, error: 'Parametri from/to non validi: usa il formato YYYY-MM-DD.' };
    }
    if (from > to) {
      return { ok: false, error: 'La data di inizio (from) deve precedere o coincidere con la data di fine (to).' };
    }
    const span = dayKeyToUtcDays(to) - dayKeyToUtcDays(from) + 1;
    if (span > MAX_STATS_SPAN_DAYS) {
      return { ok: false, error: `Intervallo troppo ampio: massimo ${MAX_STATS_SPAN_DAYS} giorni.` };
    }
    return { ok: true, options: { from, to } };
  }
  if (rawDays !== null && rawDays !== '') {
    const parsed = Number(rawDays);
    if (!Number.isInteger(parsed) || parsed < 1 || parsed > MAX_STATS_SPAN_DAYS) {
      return { ok: false, error: `Intervallo non valido: usa un intero tra 1 e ${MAX_STATS_SPAN_DAYS} giorni.` };
    }
    return { ok: true, options: { days: parsed } };
  }
  return { ok: true, options: defaultAll ? { all: true } : { days: 7 } };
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

function sendHtml(res, statusCode, html, { headOnly = false, extraHeaders = {} } = {}) {
  res.writeHead(statusCode, {
    'Content-Type': 'text/html; charset=utf-8',
    'Content-Length': Buffer.byteLength(html),
    'Cache-Control': 'public, max-age=300',
    'X-Content-Type-Options': 'nosniff',
    'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'",
    ...extraHeaders,
  });
  if (headOnly) {
    res.end();
    return;
  }
  res.end(html);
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

function sanitizeRole(rawRole, fallback = 'child') {
  if (typeof rawRole !== 'string') return fallback;
  const cleaned = rawRole.trim().toLowerCase();
  if (cleaned === 'parent') return 'parent';
  if (cleaned === 'child') return 'child';
  return fallback;
}

function serializeDevices(family, todayKey) {
  const totals = computeDayTotals(family, todayKey);
  return Object.values(family.devices || {})
    .map((d) => {
      const role = sanitizeRole(d.role, 'child');
      return {
        deviceId: d.deviceId,
        deviceName: d.deviceName,
        platform: d.platform || 'android',
        role,
        createdAtMs: d.createdAtMs,
        lastSeenAtMs: d.lastSeenAtMs,
        appVersion: d.appVersion || '',
        permissions: sanitizePermissions(d.permissions),
        revokedPermissions: role === 'parent' ? [] : computeRevokedPermissions(d.permissions),
        todaySeconds: totals.byDevice[d.deviceId]?.usedSeconds || 0,
      };
    })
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

  const cleanCatIdArray = (arr) =>
    Array.isArray(arr)
      ? Array.from(
          new Set(
            arr
              .filter((s) => typeof s === 'string' && s.trim().length > 0)
              .map((s) => s.trim().slice(0, 64))
              .filter((s) => validCategoryIds.has(s))
          )
        )
      : [];

  const cleanPkgArray = (arr) =>
    Array.isArray(arr)
      ? Array.from(
          new Set(
            arr
              .filter((s) => typeof s === 'string' && s.trim().length > 0)
              .map((s) => s.trim().slice(0, 180))
          )
        )
      : [];

  const dtIn = input.downtime && typeof input.downtime === 'object' ? input.downtime : {};
  const daysOfWeek = Array.isArray(dtIn.daysOfWeek)
    ? Array.from(new Set(dtIn.daysOfWeek.map(Number).filter((n) => n >= 1 && n <= 7))).sort()
    : [1, 2, 3, 4, 5, 6, 7];

  const exemptCategoryIds = Array.isArray(dtIn.exemptCategoryIds)
    ? Array.from(new Set(dtIn.exemptCategoryIds.filter((s) => typeof s === 'string')))
    : [];
  const downtimeExemptPackages = cleanPkgArray(dtIn.exemptPackages);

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

  const globalExemptCategoryIds = cleanCatIdArray(input.globalExemptCategoryIds);
  const globalExemptPackages = cleanPkgArray(input.globalExemptPackages);
  const globalExemptDeviceIds = Array.isArray(input.globalExemptDeviceIds)
    ? Array.from(
        new Set(
          input.globalExemptDeviceIds
            .filter((s) => typeof s === 'string' && s.trim().length > 0)
            .map((s) => s.trim().slice(0, 64))
        )
      )
    : [];
  const categoryExemptPackages = cleanPkgArray(input.categoryExemptPackages);
  const deviceExemptCategoryIds = cleanCatIdArray(input.deviceExemptCategoryIds);
  const deviceExemptPackages = cleanPkgArray(input.deviceExemptPackages);

  // Preserva esplicitamente la distinzione tra chiave assente (= eredita generali) e oggetto presente (anche vuoto)
  const deviceExemptionsByDevice = {};
  if (input.deviceExemptionsByDevice && typeof input.deviceExemptionsByDevice === 'object') {
    for (const [devId, rawEx] of Object.entries(input.deviceExemptionsByDevice)) {
      const cleanDev = sanitizeString(devId, '', 64);
      if (!cleanDev || !rawEx || typeof rawEx !== 'object' || Array.isArray(rawEx)) continue;
      deviceExemptionsByDevice[cleanDev] = {
        categoryIds: cleanCatIdArray(rawEx.categoryIds),
        packages: cleanPkgArray(rawEx.packages),
      };
    }
  }

  const updatedAtMs =
    typeof input.updatedAtMs === 'number' && Number.isFinite(input.updatedAtMs) && input.updatedAtMs > 0
      ? Math.round(input.updatedAtMs)
      : nowMs;

  return {
    childName: sanitizeString(input.childName, fallback.childName || 'Figlio', 48),
    avatarColorHex: sanitizeString(input.avatarColorHex, fallback.avatarColorHex || '#1A73E8', 16),
    warningThresholdMinutes:
      typeof input.warningThresholdMinutes === 'number' && Number.isFinite(input.warningThresholdMinutes)
        ? Math.max(1, Math.min(120, Math.round(input.warningThresholdMinutes)))
        : fallback.warningThresholdMinutes ?? 10,
    globalDailyLimitMinutes,
    globalExemptCategoryIds,
    globalExemptPackages,
    globalExemptDeviceIds,
    deviceDailyLimitMinutes,
    devicePerDayLimits,
    deviceLimitOverrides,
    deviceExemptCategoryIds,
    deviceExemptPackages,
    deviceExemptionsByDevice,
    defaultCategoryId,
    exemptPackages,
    categoryExemptPackages,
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
      exemptPackages: downtimeExemptPackages,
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
  createIpRateLimitMax = 10,
  createRateLimitWindowMs = 10 * 60 * 1000,
  joinIpRateLimitMax = 10,
  joinCodeRateLimitMax = 5,
  joinRateLimitWindowMs = 10 * 60 * 1000,
  verifyCodeIpRateLimitMax = 5,
  verifyCodeTargetRateLimitMax = 5,
  verifyCodeRateLimitWindowMs = 10 * 60 * 1000,
  regenRateLimitMax = 5,
  nowFn = () => Date.now(),
} = {}) {
  const store = new JsonStore(dataDir);
  const pairingLimiter = new SlidingWindowRateLimiter(rateLimitMax, rateLimitWindowMs);
  const createIpLimiter = new SlidingWindowRateLimiter(createIpRateLimitMax, createRateLimitWindowMs);
  const joinIpLimiter = new SlidingWindowRateLimiter(joinIpRateLimitMax, joinRateLimitWindowMs);
  const joinCodeLimiter = new SlidingWindowRateLimiter(joinCodeRateLimitMax, joinRateLimitWindowMs);
  const verifyCodeIpLimiter = new SlidingWindowRateLimiter(verifyCodeIpRateLimitMax, verifyCodeRateLimitWindowMs);
  const verifyCodeTargetLimiter = new SlidingWindowRateLimiter(verifyCodeTargetRateLimitMax, verifyCodeRateLimitWindowMs);
  const regenLimiter = new SlidingWindowRateLimiter(regenRateLimitMax, rateLimitWindowMs);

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
          app: SERVER_APP_NAME,
          version: SERVER_VERSION,
          timeZone: TIME_ZONE,
          today: todayKey,
          serverTimeMs: nowMs,
        });
        return;
      }

      // GET /privacy (pagina pubblica HTML it/en per Google Play Console)
      if ((method === 'GET' || method === 'HEAD') && (pathname === '/privacy' || pathname === '/privacy/')) {
        const lang = resolvePrivacyLang(url, req.headers['accept-language']);
        sendHtml(res, 200, renderPrivacyHtml(lang), {
          headOnly: method === 'HEAD',
          extraHeaders: { Vary: 'Accept-Language' },
        });
        return;
      }

      // Email/OTP auth & pin-reset disabled permanently (410 Gone)
      if (
        method === 'POST' &&
        (pathname === '/api/auth/request-code' ||
          pathname === '/api/auth/verify-code' ||
          pathname.startsWith('/api/auth/pin-reset/'))
      ) {
        sendJson(res, 410, {
          error: 'Accesso e recupero via email disattivati. Usa il codice gruppo.',
        });
        return;
      }

      // POST /api/families/create — crea nuova famiglia con codice famiglia (restituito una sola volta)
      if (method === 'POST' && pathname === '/api/families/create') {
        const clientKey = getClientKey(req);
        const ipRl = createIpLimiter.check(clientKey, nowMs);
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
        const familyId = generateId('fam');
        const deviceId = sanitizeString(body.deviceId, generateId('dev'), 64);
        const deviceName = sanitizeString(body.deviceName, 'Dispositivo Android', 60);
        const platform = sanitizeString(body.platform, 'android', 32);
        const role = sanitizeRole(body.role, 'child');
        const appVersion = sanitizeString(body.appVersion, '', 32);
        const permissions = sanitizePermissions(body.permissions);

        const familyCode = generateFamilyCode();
        const normalizedCode = normalizeFamilyCode(familyCode);
        const familyCodeSalt = generateSalt();
        const familyCodeHash = hashFamilyCode(normalizedCode, familyCodeSalt);
        const rawToken = generateToken();

        const baseConfig = createDefaultConfig(nowMs, deviceId);
        const config = body.config
          ? validateAndNormalizeConfig(body.config, baseConfig, nowMs, deviceId) || baseConfig
          : baseConfig;
        config.updatedAtMs = clampUpdatedAtMs(config.updatedAtMs, nowMs);
        config.updatedByDeviceId = deviceId;

        const family = {
          familyId,
          familyCodeSalt,
          familyCodeHash,
          familyCodeUpdatedAtMs: nowMs,
          createdAtMs: nowMs,
          config,
          configVersion: 1,
          updatedAtMs: config.updatedAtMs,
          updatedByDeviceId: deviceId,
          devices: {
            [deviceId]: {
              deviceId,
              deviceName,
              platform,
              role,
              tokenHash: hashToken(rawToken),
              createdAtMs: nowMs,
              lastSeenAtMs: nowMs,
              appVersion,
              permissions,
            },
          },
          pairingCodes: {},
          seenEventIds: {},
          usageByDay: {},
        };
        store.state.families[familyId] = family;
        store.save();

        const totals = computeDayTotals(family, todayKey);
        sendJson(res, 201, {
          familyId,
          familyCode,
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

      // POST /api/families/join — collega dispositivo a una famiglia esistente tramite codice famiglia
      if (method === 'POST' && pathname === '/api/families/join') {
        const clientKey = getClientKey(req);
        const ipRl = joinIpLimiter.check(clientKey, nowMs);
        if (!ipRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi tentativi da questa rete. Riprova più tardi.' },
            { 'Retry-After': String(ipRl.retryAfterSeconds) }
          );
          return;
        }

        const body = await readJsonBody(req);
        const rawCode = typeof body.familyCode === 'string' ? body.familyCode : '';
        const normalized = normalizeFamilyCode(rawCode);
        const codeRlKey = hashToken(normalized || rawCode.trim().toUpperCase());
        const codeRl = joinCodeLimiter.check(codeRlKey, nowMs);
        if (!codeRl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppi tentativi per questo codice. Riprova più tardi.' },
            { 'Retry-After': String(codeRl.retryAfterSeconds) }
          );
          return;
        }

        const matched = store.findFamilyByCode(rawCode);
        if (!matched) {
          sendJson(res, 401, { error: 'Codice gruppo non valido.' });
          return;
        }

        const { familyId, family } = matched;
        const deviceId = sanitizeString(body.deviceId, generateId('dev'), 64);
        const deviceName = sanitizeString(body.deviceName, 'Dispositivo Android', 60);
        const platform = sanitizeString(body.platform, 'android', 32);
        const role = sanitizeRole(body.role, 'child');
        const appVersion = sanitizeString(body.appVersion, '', 32);
        const permissions = sanitizePermissions(body.permissions);
        const rawToken = generateToken();

        family.devices = family.devices || {};
        family.devices[deviceId] = {
          deviceId,
          deviceName,
          platform,
          role,
          tokenHash: hashToken(rawToken),
          createdAtMs: family.devices[deviceId]?.createdAtMs || nowMs,
          lastSeenAtMs: nowMs,
          appVersion,
          permissions,
        };
        store.save();

        const totals = computeDayTotals(family, todayKey);
        sendJson(res, 200, {
          familyId,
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

      // POST /api/families/regenerate-code — autenticato, invalida il vecchio codice ma mantiene i token
      if (method === 'POST' && pathname === '/api/families/regenerate-code') {
        const auth = requireAuth(req, res);
        if (!auth) return;

        const rl = regenLimiter.check(auth.familyId, nowMs);
        if (!rl.allowed) {
          sendJson(
            res,
            429,
            { error: 'Troppe rigenerazioni ravvicinate. Riprova più tardi.' },
            { 'Retry-After': String(rl.retryAfterSeconds) }
          );
          return;
        }

        const newCode = generateFamilyCode();
        const normalized = normalizeFamilyCode(newCode);
        const salt = generateSalt();
        auth.family.familyCodeSalt = salt;
        auth.family.familyCodeHash = hashFamilyCode(normalized, salt);
        auth.family.familyCodeUpdatedAtMs = nowMs;
        store.save();

        sendJson(res, 200, {
          ok: true,
          familyId: auth.familyId,
          familyCode: newCode,
          updatedAtMs: nowMs,
        });
        return;
      }

      // POST /api/families/verify-code — verifica codice famiglia senza collegare dispositivi (recupero PIN locale)
      if (method === 'POST' && pathname === '/api/families/verify-code') {
        const clientKey = getClientKey(req);
        const ipRl = verifyCodeIpLimiter.check(clientKey, nowMs);
        if (!ipRl.allowed) {
          sendJson(
            res,
            429,
            { ok: false, error: 'Troppi tentativi. Riprova più tardi.' },
            { 'Retry-After': String(ipRl.retryAfterSeconds) }
          );
          return;
        }

        const body = await readJsonBody(req);
        const rawCode = typeof body.familyCode === 'string' ? body.familyCode : '';
        const normalized = normalizeFamilyCode(rawCode);
        const codeRlKey = hashToken(normalized || rawCode.trim().toUpperCase());
        const codeRl = verifyCodeTargetLimiter.check(codeRlKey, nowMs);
        if (!codeRl.allowed) {
          sendJson(
            res,
            429,
            { ok: false, error: 'Troppi tentativi. Riprova più tardi.' },
            { 'Retry-After': String(codeRl.retryAfterSeconds) }
          );
          return;
        }

        const hasAuthHeader = typeof req.headers.authorization === 'string' && req.headers.authorization.trim().length > 0;
        let isValid = false;
        if (hasAuthHeader) {
          const auth = requireAuth(req, res);
          if (!auth) return;
          if (normalized && auth.family.familyCodeSalt && auth.family.familyCodeHash) {
            isValid = verifyFamilyCodeHash(normalized, auth.family.familyCodeSalt, auth.family.familyCodeHash);
          }
        } else {
          isValid = Boolean(store.findFamilyByCode(rawCode));
        }

        if (!isValid) {
          sendJson(res, 401, { ok: false, error: 'Codice gruppo non valido.' });
          return;
        }
        sendJson(res, 200, { ok: true });
        return;
      }

      // POST /api/families — chiuso permanentemente: usa /api/families/create
      if (method === 'POST' && pathname === '/api/families') {
        sendJson(res, 403, {
          error: 'Endpoint disabilitato. Usa POST /api/families/create.',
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
          const hasExplicitCategoryField = Object.prototype.hasOwnProperty.call(delta, 'categoryId');
          let recordedCatId = null;
          if (typeof delta.categoryId === 'string' && delta.categoryId.trim()) {
            const cleanedCat = delta.categoryId.trim().slice(0, 64);
            recordedCatId = (cleanedCat === '__none__' || cleanedCat === '__uncategorized__') ? null : cleanedCat;
          } else if (hasExplicitCategoryField && delta.categoryId === null) {
            recordedCatId = null;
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

      // GET /api/stats?days=N | ?from=YYYY-MM-DD&to=YYYY-MM-DD | ?range=all
      if (method === 'GET' && pathname === '/api/stats') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const parsed = parseStatsQuery(url, { defaultAll: false });
        if (!parsed.ok) {
          sendJson(res, 400, { error: parsed.error });
          return;
        }
        sendJson(res, 200, computeRangeStats(auth.family, todayKey, parsed.options));
        return;
      }

      // GET /api/stats/export?format=csv|json[&from=...&to=... | &range=all | &days=N]
      if (method === 'GET' && pathname === '/api/stats/export') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const format = (url.searchParams.get('format') || 'json').trim().toLowerCase();
        if (format !== 'csv' && format !== 'json') {
          sendJson(res, 400, { error: 'Formato non valido: usa csv o json.' });
          return;
        }
        const parsed = parseStatsQuery(url, { defaultAll: true });
        if (!parsed.ok) {
          sendJson(res, 400, { error: parsed.error });
          return;
        }
        const report = computeRangeStats(auth.family, todayKey, parsed.options);
        if (format === 'csv') {
          const csv = exportStatsToCsv(report, auth.family);
          res.writeHead(200, {
            'Content-Type': 'text/csv; charset=utf-8',
            'Content-Length': Buffer.byteLength(csv),
            'Content-Disposition': `attachment; filename="tempo-famiglia-history-${todayKey}.csv"`,
            'Cache-Control': 'no-store',
          });
          res.end(csv);
          return;
        }
        const jsonBody = JSON.stringify(exportStatsToJson(report, auth.family, nowMs), null, 2);
        res.writeHead(200, {
          'Content-Type': 'application/json; charset=utf-8',
          'Content-Length': Buffer.byteLength(jsonBody),
          'Content-Disposition': `attachment; filename="tempo-famiglia-history-${todayKey}.json"`,
          'Cache-Control': 'no-store',
        });
        res.end(jsonBody);
        return;
      }

      // DELETE /api/stats/history (optional JSON body { from, to })
      if (method === 'DELETE' && pathname === '/api/stats/history') {
        const auth = requireAuth(req, res);
        if (!auth) return;
        const body = await readJsonBody(req);
        const { family } = auth;
        family.usageByDay = family.usageByDay || {};
        const hasFrom = typeof body.from === 'string' && body.from.trim().length > 0;
        const hasTo = typeof body.to === 'string' && body.to.trim().length > 0;

        let deletedDays = 0;
        if (hasFrom || hasTo) {
          const from = hasFrom ? body.from.trim() : '';
          const to = hasTo ? body.to.trim() : '';
          if (!isValidDayKey(from) || !isValidDayKey(to) || from > to) {
            sendJson(res, 400, { error: 'Intervallo from/to non valido: usa YYYY-MM-DD con from <= to.' });
            return;
          }
          for (const dayKey of Object.keys(family.usageByDay)) {
            if (dayKey >= from && dayKey <= to) {
              if (dayKey !== todayKey) {
                delete family.usageByDay[dayKey];
              } else {
                const prevVersion = Number(family.usageByDay[todayKey]?.resetVersion || 0);
                family.usageByDay[todayKey] = {
                  resetVersion: prevVersion + 1,
                  resetAtMs: nowMs,
                  byDevicePackage: {},
                  byDevicePackageCategory: {},
                };
              }
              deletedDays += 1;
            }
          }
        } else {
          const prevVersion = Number(family.usageByDay[todayKey]?.resetVersion || 0);
          deletedDays = Object.keys(family.usageByDay).length;
          family.usageByDay = {
            [todayKey]: {
              resetVersion: prevVersion + 1,
              resetAtMs: nowMs,
              byDevicePackage: {},
              byDevicePackageCategory: {},
            },
          };
        }

        store.save();
        const remainingDays = Object.keys(family.usageByDay).filter((d) => {
          const b = family.usageByDay[d];
          return b && ((b.byDevicePackage && Object.keys(b.byDevicePackage).length > 0) ||
            (b.byDevicePackageCategory && Object.keys(b.byDevicePackageCategory).length > 0));
        }).length;
        const totals = computeDayTotals(family, todayKey);
        sendJson(res, 200, {
          ok: true,
          deletedDays,
          remainingDays,
          today: todayKey,
          resetAtMs: nowMs,
          totals,
        });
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
          byDevicePackageCategory: {},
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
        if (typeof body.role === 'string' && body.role.trim()) {
          device.role = sanitizeRole(body.role, device.role || 'child');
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
