import { describe, expect, it } from "vitest";
import { safeReturnPath } from "./safeReturnPath";

describe("safeReturnPath", () => {
  it("keepsInAppPaths", () => {
    expect(safeReturnPath("/store/products?x=1")).toBe("/store/products?x=1");
  });

  it.each(["//evil.example", "/\\evil.example", "https://evil.example", undefined, 42])(
    "fallsBackToHomeFor %s",
    (from) => {
      expect(safeReturnPath(from)).toBe("/");
    },
  );
});
