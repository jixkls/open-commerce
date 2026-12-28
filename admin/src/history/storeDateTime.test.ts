import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { MAX_STORE_DATE_TIME, storeDateTimeToIso, storeDateTimeToMillis } from "./storeDateTime";

describe("storeDateTime", () => {
  const browserTimeZone = process.env.TZ;

  beforeAll(() => {
    process.env.TZ = "America/Manaus";
  });

  afterAll(() => {
    process.env.TZ = browserTimeZone;
  });

  it("readsTheWallClockInSaoPauloWhateverTheBrowserZone", () => {
    expect(new Date(2026, 11, 20, 10, 15).toISOString()).toBe("2026-12-20T14:15:00.000Z");

    expect(storeDateTimeToIso("2026-12-20T10:15")).toBe("2026-12-20T13:15:00.000Z");
    expect(storeDateTimeToIso("2026-12-20T10:15", 1)).toBe("2026-12-20T13:16:00.000Z");
    expect(storeDateTimeToIso("2026-12-31T23:59", 1)).toBe("2027-01-01T03:00:00.000Z");
  });

  it("ignoresSecondsSentByTheBrowser", () => {
    expect(storeDateTimeToIso("2026-12-20T10:15:42.5")).toBe("2026-12-20T13:15:00.000Z");
  });

  it("usesTheHistoricalOffsetOfSaoPaulo", () => {
    expect(storeDateTimeToIso("2018-01-15T12:00")).toBe("2018-01-15T14:00:00.000Z");
  });

  it("acceptsTheLastMinuteOfYear9999", () => {
    expect(storeDateTimeToIso(MAX_STORE_DATE_TIME)).toBe("+010000-01-01T02:59:00.000Z");
  });

  it.each([
    "",
    "275760-01-01T00:00",
    "2026-02-30T10:00",
    "2026-13-01T00:00",
    "2026-12-20T24:00",
    "2026-12-20T10:60",
    "0000-01-01T00:00",
    "2026-12-20",
  ])("rejects %j", (value) => {
    expect(storeDateTimeToMillis(value)).toBeNull();
  });
});
