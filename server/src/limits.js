import { getLastNDaysKeys, getRomeDayOfWeek } from './time.js';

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

  const isExemptFromGlobal = (pkg, catId) =>
    exemptSet.has(pkg) || globalExemptPkgSet.has(pkg) || (catId !== null && globalExemptCatSet.has(catId));

  const isExemptFromDevice = (devId, pkg, catId) => {
    if (exemptSet.has(pkg)) return true;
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
  const packageSeconds = {};
  const categorySeconds = {};
  const byDevice = {};

  for (const cat of categories) {
    categorySeconds[cat.id] = 0;
  }

  for (const [deviceId, pkgMap] of Object.entries(byDevicePackage)) {
    const devEntry = {
      deviceId,
      deviceName: family.devices?.[deviceId]?.deviceName || deviceId,
      usedSeconds: 0,
      countedSeconds: 0,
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
        devEntry.byCategory[catId] = (devEntry.byCategory[catId] || 0) + secs;
      }
      if (!isExemptFromGlobal(pkg, catId)) {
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
    const limitSeconds = getEffectiveCategoryLimitSeconds(cat, config, dayKey, dayOfWeek);
    const extraSeconds = getEffectiveCategoryExtraSeconds(cat.id, config, dayKey);
    const remainingSeconds = limitSeconds === null ? null : Math.max(0, limitSeconds - usedSeconds);
    const blocked = cat.enabled && limitSeconds !== null && usedSeconds >= limitSeconds;
    byCategory[cat.id] = {
      id: cat.id,
      name: cat.name,
      enabled: Boolean(cat.enabled),
      usedSeconds,
      limitSeconds,
      extraSeconds,
      remainingSeconds,
      blocked,
    };
    if (blocked) {
      blockedCategories.push(cat.id);
      for (const pkg of cat.packages || []) {
        blockedPackagesSet.add(pkg);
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
    const exemptFromGlobal = isExemptFromGlobal(pkg, catId);
    const blocked = overrideBlocked || catBlocked || (globalBlocked && !exemptFromGlobal && (catId !== null || limitSeconds !== null));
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

export const STATS_RETENTION_DAYS = 90;

export function computeHistory7Days(family, todayKey) {
  const keys = getLastNDaysKeys(todayKey, 7);
  return keys.map((dayKey) => {
    const totals = computeDayTotals(family, dayKey);
    const byCategorySeconds = {};
    for (const [catId, entry] of Object.entries(totals.byCategory)) {
      byCategorySeconds[catId] = entry.usedSeconds;
    }
    return {
      dayKey,
      totalSeconds: totals.totalSeconds,
      byCategorySeconds,
    };
  });
}

function addToNested(map, k1, k2, amount) {
  if (!map[k1]) map[k1] = {};
  map[k1][k2] = (map[k1][k2] || 0) + amount;
}

/**
 * Aggregati giornalieri per giorno × dispositivo × package × categoria (fino a 90 giorni).
 * Legge `byDevicePackageCategory` quando presente (categoria effettiva al momento dell'uso)
 * e ripiega sui bucket legacy `byDevicePackage` risolvendo la categoria corrente.
 */
export function computeRangeStats(family, todayKey, days = 7) {
  const clampedDays = Math.max(1, Math.min(STATS_RETENTION_DAYS, Math.round(days)));
  const config = family.config || {};
  const categories = Array.isArray(config.categories) ? config.categories : [];
  const pkgToExplicit = new Map();
  for (const cat of categories) {
    if (!cat || !Array.isArray(cat.packages)) continue;
    for (const pkg of cat.packages) {
      if (typeof pkg === 'string' && !pkgToExplicit.has(pkg)) pkgToExplicit.set(pkg, cat.id);
    }
  }
  const exemptSet = new Set(Array.isArray(config.exemptPackages) ? config.exemptPackages : []);
  const activeDefaultCatId =
    typeof config.defaultCategoryId === 'string' &&
    categories.some((c) => c && c.id === config.defaultCategoryId && c.enabled)
      ? config.defaultCategoryId
      : null;
  const resolveCatFallback = (pkg) => {
    if (pkgToExplicit.has(pkg)) return pkgToExplicit.get(pkg);
    if (exemptSet.has(pkg)) return null;
    return activeDefaultCatId;
  };
  const categoryNameMap = new Map(categories.map((c) => [c.id, c.name]));

  const dayKeys = getLastNDaysKeys(todayKey, clampedDays);
  let totalSeconds = 0;
  const daysList = [];
  const byCategory = {};
  const byDevice = {};
  const byPackage = {};

  const ensureCat = (catId) => {
    if (!byCategory[catId]) {
      byCategory[catId] = {
        categoryId: catId,
        name: categoryNameMap.get(catId) || catId,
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
    if (bucket) {
      const records = [];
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

      // Retrocompatibilità: eventuali bucket legacy non ancora presenti in byDevicePackageCategory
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

      for (const r of records) {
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

        if (r.catId) {
          dayEntry.byCategory[r.catId] = (dayEntry.byCategory[r.catId] || 0) + r.secs;
          dObj.byCategory[r.catId] = (dObj.byCategory[r.catId] || 0) + r.secs;
          const cObj = ensureCat(r.catId);
          cObj.totalSeconds += r.secs;
          cObj.byDay[dayKey] = (cObj.byDay[dayKey] || 0) + r.secs;
          cObj.byDevice[r.devId] = (cObj.byDevice[r.devId] || 0) + r.secs;
          cObj.byPackage[r.pkg] = (cObj.byPackage[r.pkg] || 0) + r.secs;
        }
      }
    }
    daysList.push(dayEntry);
  }

  return {
    today: todayKey,
    days: clampedDays,
    retentionDays: STATS_RETENTION_DAYS,
    totalSeconds,
    daysList,
    byCategory,
    byDevice,
    byPackage,
  };
}
