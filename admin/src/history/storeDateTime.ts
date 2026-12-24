import { STORE_TIME_ZONE } from "./format";

export const MAX_STORE_DATE_TIME = "9999-12-31T23:59";

const LOCAL_DATE_TIME = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::\d{2}(?:\.\d{1,3})?)?$/;
const MINUTE_MS = 60_000;

const ZONE_PARTS = new Intl.DateTimeFormat("en-US", {
  timeZone: STORE_TIME_ZONE,
  hourCycle: "h23",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  second: "2-digit",
});

function utcMillis(year: number, month: number, day: number, hour: number, minute: number): number {
  const date = new Date(0);
  date.setUTCFullYear(year, month - 1, day);
  date.setUTCHours(hour, minute, 0, 0);
  return date.getTime();
}

function zoneOffsetMillis(instant: number): number {
  const parts = Object.fromEntries(ZONE_PARTS.formatToParts(instant).map((part) => [part.type, Number(part.value)]));
  const wallClock = utcMillis(parts.year, parts.month, parts.day, parts.hour, parts.minute) + parts.second * 1000;
  return wallClock - Math.floor(instant / 1000) * 1000;
}

export function storeDateTimeToMillis(value: string): number | null {
  const match = LOCAL_DATE_TIME.exec(value);
  if (!match) return null;
  const [year, month, day, hour, minute] = match.slice(1).map(Number);
  if (year < 1 || month < 1 || month > 12 || day < 1 || hour > 23 || minute > 59) return null;

  const wallClock = utcMillis(year, month, day, hour, minute);
  if (new Date(wallClock).getUTCDate() !== day) return null;

  const guess = wallClock - zoneOffsetMillis(wallClock);
  return wallClock - zoneOffsetMillis(guess);
}

export function storeDateTimeToIso(value: string, extraMinutes = 0): string {
  const millis = storeDateTimeToMillis(value);
  if (millis === null) throw new Error(`Invalid store date-time: ${value}`);
  return new Date(millis + extraMinutes * MINUTE_MS).toISOString();
}
