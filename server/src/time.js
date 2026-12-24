const ROME_TZ = 'Europe/Rome';

const dayKeyFormatter = new Intl.DateTimeFormat('en-CA', {
  timeZone: ROME_TZ,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
});

const DAY_KEY_RE = /^(\d{4})-(\d{2})-(\d{2})$/;

export const TIME_ZONE = ROME_TZ;

export function getRomeDayKey(dateMs = Date.now()) {
  const parts = dayKeyFormatter.formatToParts(new Date(dateMs));
  const year = parts.find((p) => p.type === 'year')?.value;
  const month = parts.find((p) => p.type === 'month')?.value;
  const day = parts.find((p) => p.type === 'day')?.value;
  return `${year}-${month}-${day}`;
}

export function isValidDayKey(value) {
  if (typeof value !== 'string') return false;
  const match = DAY_KEY_RE.exec(value);
  if (!match) return false;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const d = new Date(Date.UTC(year, month - 1, day));
  return (
    d.getUTCFullYear() === year &&
    d.getUTCMonth() === month - 1 &&
    d.getUTCDate() === day
  );
}

/**
 * Returns ISO day of week: 1 = Monday .. 7 = Sunday.
 */
export function getRomeDayOfWeek(dayKey) {
  const match = DAY_KEY_RE.exec(dayKey);
  if (!match) return 1;
  const d = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])));
  const jsDay = d.getUTCDay(); // 0 = Sun .. 6 = Sat
  return jsDay === 0 ? 7 : jsDay;
}

export function dayKeyToUtcDays(dayKey) {
  const match = DAY_KEY_RE.exec(dayKey);
  if (!match) return 0;
  return Math.floor(
    Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])) / 86_400_000
  );
}

export function shiftDayKey(dayKey, deltaDays) {
  const match = DAY_KEY_RE.exec(dayKey);
  if (!match) return dayKey;
  const d = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]) + deltaDays));
  const y = String(d.getUTCFullYear()).padStart(4, '0');
  const m = String(d.getUTCMonth() + 1).padStart(2, '0');
  const day = String(d.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function getLastNDaysKeys(todayKey, count = 7) {
  const keys = [];
  for (let i = count - 1; i >= 0; i -= 1) {
    keys.push(shiftDayKey(todayKey, -i));
  }
  return keys;
}

export function getDayKeysBetween(fromKey, toKey) {
  if (!isValidDayKey(fromKey) || !isValidDayKey(toKey) || fromKey > toKey) {
    return [];
  }
  const span = dayKeyToUtcDays(toKey) - dayKeyToUtcDays(fromKey);
  const keys = [];
  for (let i = 0; i <= span; i += 1) {
    keys.push(shiftDayKey(fromKey, i));
  }
  return keys;
}

/**
 * Accepts a delta dayKey within [serverToday - maxPastDays, serverToday].
 * Future dates (e.g. manipulated clock) are clamped to serverToday.
 * Invalid or very old dates return null.
 */
export function clampDeltaDayKey(requestedDay, serverToday, maxPastDays = 7) {
  if (!isValidDayKey(requestedDay)) return serverToday;
  const diff = dayKeyToUtcDays(requestedDay) - dayKeyToUtcDays(serverToday);
  if (diff > 0) return serverToday;
  if (diff < -maxPastDays) return null;
  return requestedDay;
}
