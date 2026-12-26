import { dayKeyToUtcDays, getDayKeysBetween, getLastNDaysKeys, getRomeDayOfWeek, isValidDayKey, shiftDayKey } from './time.js';

export const UNCATEGORIZED_CATEGORY_ID = '__uncategorized__';
export const UNCATEGORIZED_CATEGORY_NAME = 'Senza categoria';

const ALWAYS_EXEMPT_SYSTEM_PREFIXES = [
  'it.mereu.tempofamiglia',
  'android',
  'com.android.systemui',
  'com.google.android.packageinstaller',
  'com.android.packageinstaller',
  'com.android.permissioncontroller',
  'com.google.android.permissioncontroller',
  'com.android.inputmethod',
  'com.google.android.inputmethod',
  'com.samsung.android.honeyboard',
  'com.touchtype.swiftkey',
  'com.android.keyguard',
  'com.android.wallpaper',
  'com.android.settings',
  'com.samsung.android.settings',
  'com.android.incallui',
  'com.android.dialer',
  'com.samsung.android.dialer',
  'com.google.android.dialer',
  'com.android.emergency',
  'com.google.android.apps.kids',
  'com.android.launcher',
  'com.android.launcher2',
  'com.android.launcher3',
  'com.google.android.apps.nexuslauncher',
  'com.sec.android.app.launcher',
  'com.miui.home',
  'com.mi.android.globallauncher',
  'com.huawei.android.launcher',
  'com.hihonor.android.launcher',
  'com.oppo.launcher',
  'com.coloros.launcher',
  'com.oneplus.launcher',
  'net.oneplus.launcher',
  'com.motorola.launcher3',
  'com.nothing.launcher',
  'com.sonyericsson.home',
  'com.asus.launcher',
  'com.lge.launcher2',
  'com.lge.launcher3',
  'com.vivo.launcher',
  'com.bbk.launcher2',
  'com.realme.launcher',
  'com.transsion.XOSLauncher',
  'com.transsion.hilauncher',
  'org.lineageos.trebuchet',
  'com.teslacoilsw.launcher',
  'ch.deletescape.lawnchair',
  'app.lawnchair',
  'com.microsoft.launcher',
  'com.actionlauncher.playstore',
  'ginlemon.flowerfree',
  'com.niagara.launcher',
  'bitpit.launcher',
];

export function isAlwaysExemptSystemPackage(pkg) {
  if (typeof pkg !== 'string' || !pkg.trim()) return true;
  return ALWAYS_EXEMPT_SYSTEM_PREFIXES.some((prefix) => pkg === prefix || pkg.startsWith(`${prefix}.`));
}

export function getEffectiveCategoryLimitSeconds(category, config, dayKey, dayOfWeek) {
  if (!category || !category.enabled) return null;
  const perDay = category.perDayLimits && typeof category.perDayLimits === 'object'
    ? category.perDayLimits[String(dayOfWeek)]
    : undefined;
  const baseMinutes = perDay !== undefined ? perDay : category.dailyLimitMinutes;
  if (baseMinutes === null || baseMinutes === undefined) return null;
  if (typeof baseMinutes !== 'number' || !Number.isFinite(baseMinutes) || baseMinutes < 0) {
    return null;
  }
  const dayAdj = config.dailyAdjustments?.[dayKey];
  const extraMinutes = Number(dayAdj?.extraByCategoryMinutes?.[category.id] || 0);
  return Math.max(0, Math.round((baseMinutes + extraMinutes) * 60));
}

export function getEffectiveCategoryExtraSeconds(categoryId, config, dayKey) {
  const dayAdj = config.dailyAdjustments?.[dayKey];
  const extraMinutes = Number(dayAdj?.extraByCategoryMinutes?.[categoryId] || 0);
  return Math.max(0, Math.round(extraMinutes * 60));
}

export function getEffectiveGlobalLimitSeconds(config, dayKey) {
  const baseMinutes = config.globalDailyLimitMinutes;
  if (baseMinutes === null || baseMinutes === undefined) return null;
  if (typeof baseMinutes !== 'number' || !Number.isFinite(baseMinutes) || baseMinutes < 0) {
    return null;
  }
  const dayAdj = config.dailyAdjustments?.[dayKey];
  const extraMinutes = Number(dayAdj?.extraGlobalMinutes || 0);
  return Math.max(0, Math.round((baseMinutes + extraMinutes) * 60));
}

export function getEffectiveDeviceExtraSeconds(deviceId, config, dayKey) {
  const dayAdj = config.dailyAdjustments?.[dayKey];
  const extraMinutes = Number(dayAdj?.extraByDeviceMinutes?.[deviceId] || 0);
  return Math.max(0, Math.round(extraMinutes * 60));
}

export function getEffectiveDeviceLimitSeconds(deviceId, config, dayKey, dayOfWeek) {
  const overrides = config.deviceLimitOverrides && typeof config.deviceLimitOverrides === 'object'
    ? config.deviceLimitOverrides
    : {};
  let baseMinutes;
  if (Object.prototype.hasOwnProperty.call(overrides, deviceId)) {
    baseMinutes = overrides[deviceId];
    if (baseMinutes === null || baseMinutes === undefined) return null;
  } else {
    const perDay = config.devicePerDayLimits && typeof config.devicePerDayLimits === 'object'
      ? config.devicePerDayLimits[String(dayOfWeek)]
      : undefined;
    baseMinutes = perDay !== undefined ? perDay : config.deviceDailyLimitMinutes;
  }
  if (baseMinutes === null || baseMinutes === undefined) return null;
  if (typeof baseMinutes !== 'number' || !Number.isFinite(baseMinutes) || baseMinutes < 0) {
    return null;
  }
  const extraMinutes = Number(config.dailyAdjustments?.[dayKey]?.extraByDeviceMinutes?.[deviceId] || 0);
  return Math.max(0, Math.round((baseMinutes + extraMinutes) * 60));
}

export function computeDayTotals(family, dayKey) {
  const config = family.config || {};
  const categories = Array.isArray(config.categories) ? config.categories : [];
  const appOverrides = config.appOverrides && typeof config.appOverrides === 'object'
    ? config.appOverrides
    : {};
  const dayBucket = family.usageByDay?.[dayKey] || { resetVersion: 0, byDevicePackage: {} };
  const byDevicePackage = dayBucket.byDevicePackage || {};
  const dayOfWeek = getRomeDayOfWeek(dayKey);

  // Map each package -> explicit categoryId (first matching wins if malformed config)
  const pkgToCategory = new Map();
  for (const cat of categories) {
    if (!cat || !Array.isArray(cat.packages)) continue;
    for (const pkg of cat.packages) {
      if (typeof pkg === 'string' && !pkgToCategory.has(pkg)) {
        pkgToCategory.set(pkg, cat.id);
      }
    }
  }

  const exemptSet = new Set(
    Array.isArray(config.exemptPackages)
      ? config.exemptPackages.filter((p) => typeof p === 'string')
      : []
  );
  const globalExemptCatSet = new Set(
    Array.isArray(config.globalExemptCategoryIds)
      ? config.globalExemptCategoryIds.filter((c) => typeof c === 'string')
      : []
  );
  const globalExemptPkgSet = new Set(
    Array.isArray(config.globalExemptPackages)
      ? config.globalExemptPackages.filter((p) => typeof p === 'string')
      : []
  );
  const globalExemptDeviceSet = new Set(
    Array.isArray(config.globalExemptDeviceIds)
      ? config.globalExemptDeviceIds.filter((d) => typeof d === 'string')
      : []
  );
  const categoryExemptPkgSet = new Set(
    Array.isArray(config.categoryExemptPackages)
      ? config.categoryExemptPackages.filter((p) => typeof p === 'string')
      : []
  );
  const defaultDeviceExemptCatSet = new Set(
    Array.isArray(config.deviceExemptCategoryIds)
      ? config.deviceExemptCategoryIds.filter((c) => typeof c === 'string')
      : []
  );
  const defaultDeviceExemptPkgSet = new Set(
    Array.isArray(config.deviceExemptPackages)
      ? config.deviceExemptPackages.filter((p) => typeof p === 'string')
      : []
  );
  const deviceExemptionsByDevice =
    config.deviceExemptionsByDevice && typeof config.deviceExemptionsByDevice === 'object'
      ? config.deviceExemptionsByDevice
      : {};

  const getDeviceExemptions = (devId) => {
    if (Object.prototype.hasOwnProperty.call(deviceExemptionsByDevice, devId)) {
      const entry = deviceExemptionsByDevice[devId] || {};
      return {
        catSet: new Set(Array.isArray(entry.categoryIds) ? entry.categoryIds.filter((c) => typeof c === 'string') : []),
        pkgSet: new Set(Array.isArray(entry.packages) ? entry.packages.filter((p) => typeof p === 'string') : []),
      };
    }
    return { catSet: defaultDeviceExemptCatSet, pkgSet: defaultDeviceExemptPkgSet };
  };

  const isExemptFromGlobal = (devId, pkg, catId) =>
    isAlwaysExemptSystemPackage(pkg) ||
    exemptSet.has(pkg) ||
    globalExemptPkgSet.has(pkg) ||
    (devId !== null && globalExemptDeviceSet.has(devId)) ||
    (catId !== null && globalExemptCatSet.has(catId));

  const isExemptFromCategory = (pkg) =>
    isAlwaysExemptSystemPackage(pkg) || exemptSet.has(pkg) || categoryExemptPkgSet.has(pkg);

  const isExemptFromDevice = (devId, pkg, catId) => {
    if (isAlwaysExemptSystemPackage(pkg) || exemptSet.has(pkg)) return true;
    const { catSet, pkgSet } = getDeviceExemptions(devId);
    if (pkgSet.has(pkg)) return true;
    return catId !== null && catSet.has(catId);
  };

  const activeDefaultCatId =
    typeof config.defaultCategoryId === 'string' &&
    categories.some((c) => c && c.id === config.defaultCategoryId && c.enabled)
      ? config.defaultCategoryId
      : null;

  const resolveCategoryId = (pkg) => {
    if (pkgToCategory.has(pkg)) return pkgToCategory.get(pkg);
    if (exemptSet.has(pkg)) return null;
    return activeDefaultCatId;
  };

  let totalSeconds = 0;
  let globalCountedSeconds = 0;
  let uncategorizedSeconds = 0;
  const packageSeconds = {};
  const categorySeconds = {};
  const categoryCountedSeconds = {};
  const byDevice = {};

  for (const cat of categories) {
    categorySeconds[cat.id] = 0;
    categoryCountedSeconds[cat.id] = 0;
  }

  for (const [deviceId, pkgMap] of Object.entries(byDevicePackage)) {
    const devEntry = {
      deviceId,
      deviceName: family.devices?.[deviceId]?.deviceName || deviceId,
      usedSeconds: 0,
      countedSeconds: 0,
      uncategorizedSeconds: 0,
      byCategory: {},
      byPackage: {},
    };
    for (const [pkg, rawSecs] of Object.entries(pkgMap || {})) {
      const secs = Number.isFinite(rawSecs) && rawSecs > 0 ? Math.round(rawSecs) : 0;
      if (secs <= 0) continue;
      totalSeconds += secs;
      devEntry.usedSeconds += secs;
      devEntry.byPackage[pkg] = (devEntry.byPackage[pkg] || 0) + secs;
      packageSeconds[pkg] = (packageSeconds[pkg] || 0) + secs;
      const catId = resolveCategoryId(pkg);
      if (catId) {
        categorySeconds[catId] = (categorySeconds[catId] || 0) + secs;
        if (!isExemptFromCategory(pkg)) {
          categoryCountedSeconds[catId] = (categoryCountedSeconds[catId] || 0) + secs;
        }
        devEntry.byCategory[catId] = (devEntry.byCategory[catId] || 0) + secs;
      } else {
        uncategorizedSeconds += secs;
        devEntry.uncategorizedSeconds += secs;
      }
      if (!isExemptFromGlobal(deviceId, pkg, catId)) {
        globalCountedSeconds += secs;
      }
      if (!isExemptFromDevice(deviceId, pkg, catId)) {
        devEntry.countedSeconds += secs;
      }
    }
    byDevice[deviceId] = devEntry;
  }

  const allDeviceIds = new Set([
    ...Object.keys(byDevice),
    ...Object.keys(family.devices || {}),
    ...Object.keys(config.deviceLimitOverrides || {}),
  ]);
  const blockedDevices = [];
  for (const devId of allDeviceIds) {
    if (!byDevice[devId]) {
      byDevice[devId] = {
        deviceId: devId,
        deviceName: family.devices?.[devId]?.deviceName || devId,
        usedSeconds: 0,
        countedSeconds: 0,
        uncategorizedSeconds: 0,
        byCategory: {},
        byPackage: {},
      };
    }
    const devEntry = byDevice[devId];
    const limitSeconds = getEffectiveDeviceLimitSeconds(devId, config, dayKey, dayOfWeek);
    const extraSeconds = getEffectiveDeviceExtraSeconds(devId, config, dayKey);
    const remainingSeconds = limitSeconds === null ? null : Math.max(0, limitSeconds - devEntry.countedSeconds);
    const blocked = limitSeconds !== null && devEntry.countedSeconds >= limitSeconds;
    devEntry.limitSeconds = limitSeconds;
    devEntry.extraSeconds = extraSeconds;
    devEntry.remainingSeconds = remainingSeconds;
    devEntry.blocked = blocked;
    if (blocked) blockedDevices.push(devId);
  }

  const globalLimitSeconds = getEffectiveGlobalLimitSeconds(config, dayKey);
  const globalExtraSeconds = Math.max(
    0,
    Math.round(Number(config.dailyAdjustments?.[dayKey]?.extraGlobalMinutes || 0) * 60)
  );
  const globalBlocked = globalLimitSeconds !== null && globalCountedSeconds >= globalLimitSeconds;

  const byCategory = {};
  const blockedCategories = [];
  const blockedPackagesSet = new Set();

  for (const cat of categories) {
    const usedSeconds = categorySeconds[cat.id] || 0;
    const countedSeconds = categoryCountedSeconds[cat.id] || 0;
    const limitSeconds = getEffectiveCategoryLimitSeconds(cat, config, dayKey, dayOfWeek);
    const extraSeconds = getEffectiveCategoryExtraSeconds(cat.id, config, dayKey);
    const remainingSeconds = limitSeconds === null ? null : Math.max(0, limitSeconds - countedSeconds);
    const blocked = cat.enabled && limitSeconds !== null && countedSeconds >= limitSeconds;
    byCategory[cat.id] = {
      id: cat.id,
      name: cat.name,
      enabled: Boolean(cat.enabled),
      usedSeconds,
      countedSeconds,
      limitSeconds,
      extraSeconds,
      remainingSeconds,
      blocked,
    };
    if (blocked) {
      blockedCategories.push(cat.id);
      for (const pkg of cat.packages || []) {
        if (!isExemptFromCategory(pkg)) {
          blockedPackagesSet.add(pkg);
        }
      }
    }
  }

  const byPackage = {};
  const allPackages = new Set([
    ...Object.keys(packageSeconds),
    ...Object.keys(appOverrides),
    ...pkgToCategory.keys(),
  ]);

  for (const pkg of allPackages) {
    const usedSeconds = packageSeconds[pkg] || 0;
    const overrideMins = appOverrides[pkg];
    const limitSeconds =
      typeof overrideMins === 'number' && Number.isFinite(overrideMins) && overrideMins >= 0
        ? Math.round(overrideMins * 60)
        : null;
    const overrideBlocked = limitSeconds !== null && usedSeconds >= limitSeconds;
    const catId = resolveCategoryId(pkg);
    const catBlocked = catId ? Boolean(byCategory[catId]?.blocked) : false;
    const exemptFromCategory = isExemptFromCategory(pkg);
    const exemptFromGlobal = isExemptFromGlobal(null, pkg, catId);
    const blocked = !isAlwaysExemptSystemPackage(pkg) && (
      overrideBlocked || (catBlocked && !exemptFromCategory) || (globalBlocked && !exemptFromGlobal)
    );
    if (blocked) {
      blockedPackagesSet.add(pkg);
    }
    byPackage[pkg] = {
      packageName: pkg,
      categoryId: catId,
      usedSeconds,
      limitSeconds,
      blocked,
    };
  }

  return {
    dayKey,
    resetVersion: Number(dayBucket.resetVersion || 0),
    resetAtMs: Number(dayBucket.resetAtMs || 0),
    totalSeconds,
    uncategorizedSeconds,
    globalCountedSeconds,
    globalLimitSeconds,
    globalExtraSeconds,
    globalRemainingSeconds: globalLimitSeconds === null ? null : Math.max(0, globalLimitSeconds - globalCountedSeconds),
    globalBlocked,
    byCategory,
    byPackage,
    byDevice,
    blockedDevices,
    blockedCategories,
    blockedPackages: Array.from(blockedPackagesSet),
  };
}

export const STATS_RETENTION_DAYS = null;
export const MAX_STATS_SPAN_DAYS = 3660;

export function computeHistory7Days(family, todayKey) {
  const keys = getLastNDaysKeys(todayKey, 7);
  return keys.map((dayKey) => {
    const totals = computeDayTotals(family, dayKey);
    const byCategorySeconds = {};
    for (const [catId, entry] of Object.entries(totals.byCategory)) {
      byCategorySeconds[catId] = entry.usedSeconds;
    }
    if (totals.uncategorizedSeconds > 0) {
      byCategorySeconds[UNCATEGORIZED_CATEGORY_ID] = totals.uncategorizedSeconds;
    }
    return {
      dayKey,
      totalSeconds: totals.totalSeconds,
      byCategorySeconds,
    };
  });
}

function extractBucketRecords(bucket, resolveCatFallback) {
  const records = [];
  if (!bucket || typeof bucket !== 'object') return records;
  const catBuckets = bucket.byDevicePackageCategory;
  const legacyBuckets = bucket.byDevicePackage || {};

  if (catBuckets && typeof catBuckets === 'object') {
    for (const [devId, pkgMap] of Object.entries(catBuckets)) {
      for (const [pkg, catMap] of Object.entries(pkgMap || {})) {
        for (const [catKey, rawSecs] of Object.entries(catMap || {})) {
          const secs = Number.isFinite(rawSecs) && rawSecs > 0 ? Math.round(rawSecs) : 0;
          if (secs <= 0) continue;
          records.push({
            devId,
            pkg,
            catId: catKey === '__none__' ? null : catKey,
            secs,
          });
        }
      }
    }
  }

  for (const [devId, pkgMap] of Object.entries(legacyBuckets)) {
    for (const [pkg, rawSecs] of Object.entries(pkgMap || {})) {
      if (catBuckets?.[devId]?.[pkg]) continue;
      const secs = Number.isFinite(rawSecs) && rawSecs > 0 ? Math.round(rawSecs) : 0;
      if (secs <= 0) continue;
      records.push({
        devId,
        pkg,
        catId: resolveCatFallback(pkg),
        secs,
      });
    }
  }
  return records;
}

function buildCategoryResolver(config) {
  const categories = Array.isArray(config?.categories) ? config.categories : [];
  const pkgToExplicit = new Map();
  for (const cat of categories) {
    if (!cat || !Array.isArray(cat.packages)) continue;
    for (const pkg of cat.packages) {
      if (typeof pkg === 'string' && !pkgToExplicit.has(pkg)) pkgToExplicit.set(pkg, cat.id);
    }
  }
  const exemptSet = new Set(Array.isArray(config?.exemptPackages) ? config.exemptPackages : []);
  const activeDefaultCatId =
    typeof config?.defaultCategoryId === 'string' &&
    categories.some((c) => c && c.id === config.defaultCategoryId && c.enabled)
      ? config.defaultCategoryId
      : null;
  const resolveCatFallback = (pkg) => {
    if (pkgToExplicit.has(pkg)) return pkgToExplicit.get(pkg);
    if (exemptSet.has(pkg)) return null;
    return activeDefaultCatId;
  };
  const categoryNameMap = new Map(categories.map((c) => [c.id, c.name]));
  return { resolveCatFallback, categoryNameMap };
}

function bucketHasData(bucket) {
  if (!bucket || typeof bucket !== 'object') return false;
  if (bucket.byDevicePackageCategory && typeof bucket.byDevicePackageCategory === 'object') {
    for (const pkgMap of Object.values(bucket.byDevicePackageCategory)) {
      for (const catMap of Object.values(pkgMap || {})) {
        for (const secs of Object.values(catMap || {})) {
          if (Number.isFinite(secs) && secs > 0) return true;
        }
      }
    }
  }
  if (bucket.byDevicePackage && typeof bucket.byDevicePackage === 'object') {
    for (const pkgMap of Object.values(bucket.byDevicePackage)) {
      for (const secs of Object.values(pkgMap || {})) {
        if (Number.isFinite(secs) && secs > 0) return true;
      }
    }
  }
  return false;
}

/**
 * Aggregati giornalieri permanenti per giorno × dispositivo × package × categoria.
 * Supporta intervalli arbitrari (`days`, `from`/`to`, `all`) e calcola il periodo precedente per il confronto.
 */
export function computeRangeStats(family, todayKey, options = {}) {
  const opts = typeof options === 'number' ? { days: options } : (options || {});
  const config = family.config || {};
  const { resolveCatFallback, categoryNameMap } = buildCategoryResolver(config);

  const recordedDays = Object.entries(family.usageByDay || {})
    .filter(([dayKey, bucket]) => isValidDayKey(dayKey) && bucketHasData(bucket))
    .map(([dayKey]) => dayKey)
    .sort();
  const earliestDay = recordedDays.length > 0 ? recordedDays[0] : null;
  const recordedDaysCount = recordedDays.length;

  let allTime = false;
  let startDay = todayKey;
  let endDay = todayKey;
  let dayKeys;

  if (opts.all === true) {
    allTime = true;
    endDay = todayKey;
    startDay = earliestDay && earliestDay <= todayKey ? earliestDay : todayKey;
    const span = dayKeyToUtcDays(endDay) - dayKeyToUtcDays(startDay) + 1;
    if (span <= MAX_STATS_SPAN_DAYS) {
      dayKeys = getDayKeysBetween(startDay, endDay);
    } else {
      const union = new Set(recordedDays);
      union.add(todayKey);
      dayKeys = Array.from(union).sort();
      startDay = dayKeys[0] || todayKey;
      endDay = dayKeys[dayKeys.length - 1] || todayKey;
    }
  } else if (opts.from && opts.to && isValidDayKey(opts.from) && isValidDayKey(opts.to) && opts.from <= opts.to) {
    startDay = opts.from;
    endDay = opts.to;
    dayKeys = getDayKeysBetween(startDay, endDay);
  } else {
    const rawDays = Number.isFinite(opts.days) ? opts.days : 7;
    const clampedDays = Math.max(1, Math.min(MAX_STATS_SPAN_DAYS, Math.round(rawDays)));
    dayKeys = getLastNDaysKeys(todayKey, clampedDays);
    startDay = dayKeys[0];
    endDay = dayKeys[dayKeys.length - 1];
  }

  let totalSeconds = 0;
  const daysList = [];
  const byCategory = {};
  const byDevice = {};
  const byPackage = {};
  const records = [];

  const ensureCat = (catId) => {
    if (!byCategory[catId]) {
      byCategory[catId] = {
        categoryId: catId,
        name: catId === UNCATEGORIZED_CATEGORY_ID ? UNCATEGORIZED_CATEGORY_NAME : (categoryNameMap.get(catId) || catId),
        totalSeconds: 0,
        byDay: {},
        byDevice: {},
        byPackage: {},
      };
    }
    return byCategory[catId];
  };
  const ensureDev = (devId) => {
    if (!byDevice[devId]) {
      byDevice[devId] = {
        deviceId: devId,
        deviceName: family.devices?.[devId]?.deviceName || devId,
        totalSeconds: 0,
        byDay: {},
        byCategory: {},
        byPackage: {},
      };
    }
    return byDevice[devId];
  };
  const ensurePkg = (pkg) => {
    if (!byPackage[pkg]) {
      byPackage[pkg] = {
        packageName: pkg,
        lastCategoryId: resolveCatFallback(pkg),
        totalSeconds: 0,
        byDay: {},
        byDevice: {},
      };
    }
    return byPackage[pkg];
  };

  for (const dayKey of dayKeys) {
    const bucket = family.usageByDay?.[dayKey];
    const dayEntry = {
      dayKey,
      totalSeconds: 0,
      byCategory: {},
      byDevice: {},
      byPackage: {},
    };
    const dayRecords = extractBucketRecords(bucket, resolveCatFallback);
    for (const r of dayRecords) {
      records.push({
        dayKey,
        deviceId: r.devId,
        packageName: r.pkg,
        categoryId: r.catId,
        seconds: r.secs,
      });

      totalSeconds += r.secs;
      dayEntry.totalSeconds += r.secs;
      dayEntry.byDevice[r.devId] = (dayEntry.byDevice[r.devId] || 0) + r.secs;
      dayEntry.byPackage[r.pkg] = (dayEntry.byPackage[r.pkg] || 0) + r.secs;

      const dObj = ensureDev(r.devId);
      dObj.totalSeconds += r.secs;
      dObj.byDay[dayKey] = (dObj.byDay[dayKey] || 0) + r.secs;
      dObj.byPackage[r.pkg] = (dObj.byPackage[r.pkg] || 0) + r.secs;

      const pObj = ensurePkg(r.pkg);
      pObj.totalSeconds += r.secs;
      pObj.lastCategoryId = r.catId;
      pObj.byDay[dayKey] = (pObj.byDay[dayKey] || 0) + r.secs;
      pObj.byDevice[r.devId] = (pObj.byDevice[r.devId] || 0) + r.secs;

      const effectiveCatId = r.catId || UNCATEGORIZED_CATEGORY_ID;
      dayEntry.byCategory[effectiveCatId] = (dayEntry.byCategory[effectiveCatId] || 0) + r.secs;
      dObj.byCategory[effectiveCatId] = (dObj.byCategory[effectiveCatId] || 0) + r.secs;
      const cObj = ensureCat(effectiveCatId);
      cObj.totalSeconds += r.secs;
      cObj.byDay[dayKey] = (cObj.byDay[dayKey] || 0) + r.secs;
      cObj.byDevice[r.devId] = (cObj.byDevice[r.devId] || 0) + r.secs;
      cObj.byPackage[r.pkg] = (cObj.byPackage[r.pkg] || 0) + r.secs;
    }
    daysList.push(dayEntry);
  }

  let previousPeriod = null;
  if (!allTime && dayKeys.length > 0) {
    const count = dayKeys.length;
    const prevTo = shiftDayKey(startDay, -1);
    const prevFrom = shiftDayKey(startDay, -count);
    const prevKeys = getDayKeysBetween(prevFrom, prevTo);
    let prevTotal = 0;
    const prevByCategory = {};
    const prevByDevice = {};
    const prevByPackage = {};
    const prevDailyTotals = [];

    for (const pk of prevKeys) {
      let dayTotal = 0;
      const prevRecords = extractBucketRecords(family.usageByDay?.[pk], resolveCatFallback);
      for (const r of prevRecords) {
        dayTotal += r.secs;
        prevTotal += r.secs;
        prevByDevice[r.devId] = (prevByDevice[r.devId] || 0) + r.secs;
        prevByPackage[r.pkg] = (prevByPackage[r.pkg] || 0) + r.secs;
        const effectiveCatId = r.catId || UNCATEGORIZED_CATEGORY_ID;
        prevByCategory[effectiveCatId] = (prevByCategory[effectiveCatId] || 0) + r.secs;
      }
      prevDailyTotals.push(dayTotal);
    }

    previousPeriod = {
      from: prevFrom,
      to: prevTo,
      days: count,
      totalSeconds: prevTotal,
      byCategory: prevByCategory,
      byDevice: prevByDevice,
      byPackage: prevByPackage,
      dailyTotals: prevDailyTotals,
    };
  }

  return {
    today: todayKey,
    from: startDay,
    to: endDay,
    days: dayKeys.length,
    allTime,
    earliestDay,
    recordedDaysCount,
    retentionDays: STATS_RETENTION_DAYS,
    totalSeconds,
    daysList,
    byCategory,
    byDevice,
    byPackage,
    records,
    previousPeriod,
  };
}

export function escapeCsvCell(value) {
  const str = value === null || value === undefined ? '' : String(value);
  if (/[",\r\n]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export function exportStatsToCsv(statsReport, family) {
  const config = family?.config || {};
  const { categoryNameMap } = buildCategoryResolver(config);
  const rows = [
    ['date', 'device_id', 'device_name', 'category_id', 'category_name', 'package_name', 'seconds', 'minutes'].join(','),
  ];
  const sorted = [...(statsReport?.records || [])].sort((a, b) => {
    if (a.dayKey !== b.dayKey) return a.dayKey.localeCompare(b.dayKey);
    if (a.deviceId !== b.deviceId) return a.deviceId.localeCompare(b.deviceId);
    return a.packageName.localeCompare(b.packageName);
  });
  for (const r of sorted) {
    const devName = family?.devices?.[r.deviceId]?.deviceName || r.deviceId;
    const catId = r.categoryId || '';
    const catName = r.categoryId ? (categoryNameMap.get(r.categoryId) || r.categoryId) : UNCATEGORIZED_CATEGORY_NAME;
    const minutes = (r.seconds / 60).toFixed(2);
    rows.push(
      [
        r.dayKey,
        r.deviceId,
        devName,
        catId,
        catName,
        r.packageName,
        r.seconds,
        minutes,
      ].map(escapeCsvCell).join(',')
    );
  }
  return rows.join('\n') + '\n';
}

export function exportStatsToJson(statsReport, family, exportedAtMs = Date.now()) {
  const config = family?.config || {};
  const { categoryNameMap } = buildCategoryResolver(config);
  const sorted = [...(statsReport?.records || [])]
    .sort((a, b) => {
      if (a.dayKey !== b.dayKey) return a.dayKey.localeCompare(b.dayKey);
      if (a.deviceId !== b.deviceId) return a.deviceId.localeCompare(b.deviceId);
      return a.packageName.localeCompare(b.packageName);
    })
    .map((r) => ({
      dayKey: r.dayKey,
      deviceId: r.deviceId,
      deviceName: family?.devices?.[r.deviceId]?.deviceName || r.deviceId,
      categoryId: r.categoryId || null,
      categoryName: r.categoryId ? (categoryNameMap.get(r.categoryId) || r.categoryId) : UNCATEGORIZED_CATEGORY_NAME,
      packageName: r.packageName,
      seconds: r.seconds,
      minutes: Number((r.seconds / 60).toFixed(2)),
    }));
  return {
    exportedAtMs,
    familyId: family?.familyId || null,
    from: statsReport?.from || statsReport?.today || '',
    to: statsReport?.to || statsReport?.today || '',
    days: statsReport?.days || 0,
    allTime: Boolean(statsReport?.allTime),
    totalSeconds: statsReport?.totalSeconds || 0,
    recordedDaysCount: statsReport?.recordedDaysCount || 0,
    records: sorted,
    daysList: statsReport?.daysList || [],
    byCategory: statsReport?.byCategory || {},
    byDevice: statsReport?.byDevice || {},
    byPackage: statsReport?.byPackage || {},
  };
}
