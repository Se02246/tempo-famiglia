import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';

const STATE_FILE = 'state.json';
const SEEN_RETENTION_MS = 14 * 24 * 60 * 60 * 1000;
export const STATS_RETENTION_DAYS = null;

export function hashToken(token) {
  return crypto.createHash('sha256').update(String(token), 'utf8').digest('hex');
}

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

export const FAMILY_CODE_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';
const FAMILY_CODE_BODY_LEN = 12;

export function generateFamilyCode() {
  let body = '';
  for (let i = 0; i < FAMILY_CODE_BODY_LEN; i += 1) {
    body += FAMILY_CODE_ALPHABET[crypto.randomInt(0, FAMILY_CODE_ALPHABET.length)];
  }
  return `TF-${body.slice(0, 4)}-${body.slice(4, 8)}-${body.slice(8, 12)}`;
}

export function normalizeFamilyCode(raw) {
  if (typeof raw !== 'string') return null;
  const cleaned = raw.trim().toUpperCase().replace(/[\s-]+/g, '');
  let body;
  if (cleaned.length === FAMILY_CODE_BODY_LEN + 2 && cleaned.startsWith('TF')) {
    body = cleaned.slice(2);
  } else if (cleaned.length === FAMILY_CODE_BODY_LEN) {
    body = cleaned;
  } else {
    return null;
  }
  for (let i = 0; i < body.length; i += 1) {
    if (!FAMILY_CODE_ALPHABET.includes(body[i])) return null;
  }
  return `TF${body}`;
}

export function hashFamilyCode(normalizedCode, salt) {
  return crypto
    .createHmac('sha256', String(salt))
    .update(String(normalizedCode), 'utf8')
    .digest('hex');
}

export function verifyFamilyCodeHash(normalizedCode, salt, expectedHash) {
  if (typeof normalizedCode !== 'string' || typeof salt !== 'string' || typeof expectedHash !== 'string') {
    return false;
  }
  const actual = hashFamilyCode(normalizedCode, salt);
  return verifyTokenHash(actual, expectedHash);
}

export function normalizeEmail(raw) {
  if (typeof raw !== 'string') return null;
  if (/[\r\n]/.test(raw)) return null;
  const cleaned = raw.trim().toLowerCase();
  if (!cleaned || cleaned.length > 254 || !EMAIL_RE.test(cleaned)) return null;
  return cleaned;
}

export function generateSalt() {
  return crypto.randomBytes(16).toString('hex');
}

export function hashOtp(code, salt) {
  return crypto.pbkdf2Sync(String(code), String(salt), 60_000, 32, 'sha256').toString('hex');
}

export function verifyOtpHash(code, salt, expectedHash) {
  if (typeof code !== 'string' || typeof salt !== 'string' || typeof expectedHash !== 'string') {
    return false;
  }
  const actual = hashOtp(code, salt);
  return verifyTokenHash(actual, expectedHash);
}

export function verifyTokenHash(hashA, hashB) {
  if (typeof hashA !== 'string' || typeof hashB !== 'string') return false;
  if (hashA.length !== hashB.length) return false;
  try {
    return crypto.timingSafeEqual(Buffer.from(hashA, 'hex'), Buffer.from(hashB, 'hex'));
  } catch {
    return false;
  }
}

export function generateToken() {
  return crypto.randomBytes(32).toString('base64url');
}

export function generatePairingCode() {
  return String(crypto.randomInt(0, 1_000_000)).padStart(6, '0');
}

export function generateId(prefix = 'id') {
  return `${prefix}_${crypto.randomBytes(12).toString('hex')}`;
}

export function createDefaultConfig(nowMs = Date.now(), deviceId = 'seed') {
  return {
    childName: 'Profilo',
    avatarColorHex: '#1A73E8',
    warningThresholdMinutes: 10,
    globalDailyLimitMinutes: null,
    globalExemptCategoryIds: [],
    globalExemptPackages: [],
    globalExemptDeviceIds: [],
    deviceDailyLimitMinutes: null,
    devicePerDayLimits: {},
    deviceLimitOverrides: {},
    deviceExemptCategoryIds: [],
    deviceExemptPackages: [],
    deviceExemptionsByDevice: {},
    defaultCategoryId: null,
    exemptPackages: [],
    categoryExemptPackages: [],
    categories: [
      {
        id: 'giochi',
        name: 'Giochi',
        icon: 'games',
        colorHex: '#1A73E8',
        enabled: true,
        dailyLimitMinutes: null,
        perDayLimits: {},
        packages: [
          'com.epicgames.fortnite',
          'com.mojang.minecraftpe',
          'com.roblox.client',
        ],
      },
      {
        id: 'intrattenimento',
        name: 'Intrattenimento',
        icon: 'film',
        colorHex: '#E37400',
        enabled: true,
        dailyLimitMinutes: null,
        perDayLimits: {},
        packages: [
          'com.google.android.youtube',
          'com.netflix.mediaclient',
          'com.amazon.avod.thirdpartyclient',
          'com.disney.disneyplus',
        ],
      },
      {
        id: 'social',
        name: 'Social',
        icon: 'social',
        colorHex: '#9334E6',
        enabled: true,
        dailyLimitMinutes: null,
        perDayLimits: {},
        packages: [
          'com.instagram.android',
          'com.facebook.katana',
          'com.instagram.barcelona',
          'com.zhiliaoapp.musically',
          'com.twitter.android',
        ],
      },
      {
        id: 'utility',
        name: 'Utility',
        icon: 'utility',
        colorHex: '#1E8E3E',
        enabled: true,
        dailyLimitMinutes: null,
        perDayLimits: {},
        packages: [
          'com.whatsapp',
          'com.google.android.calculator',
          'com.sec.android.app.popupcalculator',
          'com.google.android.dialer',
          'com.samsung.android.dialer',
          'com.google.android.apps.messaging',
          'com.samsung.android.messaging',
          'com.android.settings',
          'com.samsung.android.settings',
          'com.google.android.deskclock',
          'com.sec.android.app.clockpackage',
          'com.google.android.GoogleCamera',
          'com.sec.android.app.camera',
          'com.android.camera2',
        ],
      },
    ],
    appOverrides: {},
    downtime: {
      enabled: false,
      startMinutes: 21 * 60,
      endMinutes: 7 * 60 + 30,
      daysOfWeek: [1, 2, 3, 4, 5, 6, 7],
      exemptCategoryIds: [],
      exemptPackages: [],
    },
    dailyAdjustments: {},
    updatedAtMs: nowMs,
    updatedByDeviceId: deviceId,
  };
}

function resolveCategoryForMigration(config, packageName) {
  const cats = Array.isArray(config?.categories) ? config.categories : [];
  const explicit = cats.find((c) => c && Array.isArray(c.packages) && c.packages.includes(packageName));
  if (explicit) return explicit.id;
  const exempt = Array.isArray(config?.exemptPackages) && config.exemptPackages.includes(packageName);
  if (!exempt && config?.defaultCategoryId) {
    const defCat = cats.find((c) => c && c.id === config.defaultCategoryId && c.enabled);
    if (defCat) return defCat.id;
  }
  return null;
}

export function migrateFamilyHistory(family) {
  if (!family || !family.usageByDay || typeof family.usageByDay !== 'object') return false;
  let changed = false;
  for (const bucket of Object.values(family.usageByDay)) {
    if (!bucket || typeof bucket !== 'object') continue;
    const legacy = bucket.byDevicePackage;
    const catBuckets = bucket.byDevicePackageCategory;

    // 1) Legacy/missing or partial reconciliation: byDevicePackage -> byDevicePackageCategory
    if (legacy && typeof legacy === 'object') {
      for (const [devId, pkgMap] of Object.entries(legacy)) {
        if (!pkgMap || typeof pkgMap !== 'object') continue;
        for (const [pkg, rawSecs] of Object.entries(pkgMap)) {
          const secs = Number.isFinite(rawSecs) && rawSecs > 0 ? Math.round(rawSecs) : 0;
          if (secs <= 0) continue;
          const existing = bucket.byDevicePackageCategory?.[devId]?.[pkg];
          if (!existing || typeof existing !== 'object' || Object.keys(existing).length === 0) {
            const catId = resolveCategoryForMigration(family.config, pkg);
            const catKey = catId || '__none__';
            if (!bucket.byDevicePackageCategory || typeof bucket.byDevicePackageCategory !== 'object') {
              bucket.byDevicePackageCategory = {};
            }
            if (!bucket.byDevicePackageCategory[devId] || typeof bucket.byDevicePackageCategory[devId] !== 'object') {
              bucket.byDevicePackageCategory[devId] = {};
            }
            bucket.byDevicePackageCategory[devId][pkg] = { [catKey]: secs };
            changed = true;
          } else {
            let catSum = 0;
            for (const v of Object.values(existing)) {
              if (Number.isFinite(v) && v > 0) catSum += Math.round(v);
            }
            if (catSum < secs) {
              const catId = resolveCategoryForMigration(family.config, pkg);
              const catKey = catId || '__none__';
              existing[catKey] = Number(existing[catKey] || 0) + (secs - catSum);
              changed = true;
            }
          }
        }
      }
    }

    // 2) Reverse reconciliation: byDevicePackageCategory -> byDevicePackage
    if (catBuckets && typeof catBuckets === 'object') {
      for (const [devId, pkgMap] of Object.entries(catBuckets)) {
        if (!pkgMap || typeof pkgMap !== 'object') continue;
        for (const [pkg, catMap] of Object.entries(pkgMap)) {
          if (!catMap || typeof catMap !== 'object') continue;
          let catSum = 0;
          for (const v of Object.values(catMap)) {
            if (Number.isFinite(v) && v > 0) catSum += Math.round(v);
          }
          if (catSum <= 0) continue;
          if (!bucket.byDevicePackage || typeof bucket.byDevicePackage !== 'object') {
            bucket.byDevicePackage = {};
          }
          if (!bucket.byDevicePackage[devId] || typeof bucket.byDevicePackage[devId] !== 'object') {
            bucket.byDevicePackage[devId] = {};
          }
          const curLegacy = Number(bucket.byDevicePackage[devId][pkg] || 0);
          if (curLegacy < catSum) {
            bucket.byDevicePackage[devId][pkg] = catSum;
            changed = true;
          }
        }
      }
    }
  }
  return changed;
}

function emptyState() {
  return {
    schemaVersion: 3,
    families: {},
    authCodes: {},
  };
}

export class JsonStore {
  constructor(dataDir) {
    this.dataDir = path.resolve(dataDir);
    this.filePath = path.join(this.dataDir, STATE_FILE);
    this.state = emptyState();
    this._ensureDir();
    this._load();
  }

  _ensureDir() {
    fs.mkdirSync(this.dataDir, { recursive: true });
  }

  _load() {
    if (!fs.existsSync(this.filePath)) {
      this.state = emptyState();
      return;
    }
    const raw = fs.readFileSync(this.filePath, 'utf8');
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object' || typeof parsed.families !== 'object') {
      throw new Error('File di stato non valido');
    }
    if (!parsed.authCodes || typeof parsed.authCodes !== 'object') {
      parsed.authCodes = {};
    }
    let migrated = false;
    for (const family of Object.values(parsed.families)) {
      if (migrateFamilyHistory(family)) {
        migrated = true;
      }
    }
    const prevVersion = Number(parsed.schemaVersion || 0);
    this.state = parsed;
    if (migrated || prevVersion < 3) {
      this.state.schemaVersion = 3;
      this.save();
    }
  }

  save() {
    this._ensureDir();
    const tmpPath = `${this.filePath}.${process.pid}.${Date.now()}.${crypto.randomBytes(4).toString('hex')}.tmp`;
    const serialized = JSON.stringify(this.state, null, 2);
    const fd = fs.openSync(tmpPath, 'w', 0o600);
    try {
      fs.writeFileSync(fd, serialized, 'utf8');
      fs.fsyncSync(fd);
    } finally {
      fs.closeSync(fd);
    }
    fs.renameSync(tmpPath, this.filePath);
  }

  pruneExpired(nowMs = Date.now(), todayKey = null) {
    let changed = false;
    if (this.state.authCodes && typeof this.state.authCodes === 'object') {
      for (const [key, entry] of Object.entries(this.state.authCodes)) {
        if (!entry || entry.used || entry.expiresAtMs + 60_000 < nowMs) {
          delete this.state.authCodes[key];
          changed = true;
        }
      }
    }
    for (const family of Object.values(this.state.families)) {
      if (family.pairingCodes) {
        for (const [code, entry] of Object.entries(family.pairingCodes)) {
          if (entry.used || entry.expiresAtMs + 60_000 < nowMs) {
            delete family.pairingCodes[code];
            changed = true;
          }
        }
      }
      if (family.seenEventIds) {
        const cutoff = nowMs - SEEN_RETENTION_MS;
        for (const [eventId, recordedAt] of Object.entries(family.seenEventIds)) {
          if (recordedAt < cutoff) {
            delete family.seenEventIds[eventId];
            changed = true;
          }
        }
      }
    }
    return changed;
  }

  findFamilyByEmail(email) {
    const normalized = normalizeEmail(email);
    if (!normalized) return null;
    for (const [familyId, family] of Object.entries(this.state.families)) {
      if (family && normalizeEmail(family.email) === normalized) {
        return { familyId, family };
      }
    }
    return null;
  }

  findFamilyByCode(rawCode) {
    const normalized = normalizeFamilyCode(rawCode);
    if (!normalized) return null;
    let found = null;
    for (const [familyId, family] of Object.entries(this.state.families)) {
      if (!family || !family.familyCodeSalt || !family.familyCodeHash) continue;
      if (verifyFamilyCodeHash(normalized, family.familyCodeSalt, family.familyCodeHash)) {
        found = { familyId, family };
      }
    }
    return found;
  }

  findFamilyAndDeviceByToken(rawToken) {
    if (!rawToken) return null;
    const candidateHash = hashToken(rawToken);
    for (const [familyId, family] of Object.entries(this.state.families)) {
      if (!family.devices) continue;
      for (const [deviceId, device] of Object.entries(family.devices)) {
        if (verifyTokenHash(device.tokenHash, candidateHash)) {
          return { familyId, family, deviceId, device };
        }
      }
    }
    return null;
  }
}
