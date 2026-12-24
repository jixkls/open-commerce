import { describe, expect, it } from "vitest";
import { formatDateTime } from "./format";

describe("formatDateTime", () => {
  it("showsTheStoreTimeZoneWhateverTheBrowserZone", () => {
    expect(formatDateTime("2026-12-20T02:15:30Z")).toBe("19/12/2026, 23:15:30");
  });
});
