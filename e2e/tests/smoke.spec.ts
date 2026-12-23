import { expect, test } from "@playwright/test";
import { loginAsDevOwner } from "../fixtures/adminLogin";
import { collectApiResponses } from "../fixtures/apiResponses";
import { storefrontUrl } from "../fixtures/urls";

const storeName = "open-commerce";

test("storefront home shows the store name", async ({ page }) => {
  const apiResponses = collectApiResponses(page);

  await page.goto(storefrontUrl);

  // The storefront calls the API on the server, so the browser sees no /api request: the h1 proves SSR reached the backend.
  await expect(page.locator("h1")).toHaveText(storeName);
  expect(apiResponses.serverErrors(), "API responses with status >= 500").toEqual([]);
});

test("admin shows the store name without console errors", async ({ page }) => {
  const apiResponses = collectApiResponses(page);
  const consoleErrors: string[] = [];
  page.on("console", (message) => {
    if (message.type() === "error") consoleErrors.push(message.text());
  });
  page.on("pageerror", (error) => consoleErrors.push(error.message));

  await loginAsDevOwner(page);

  // Network checks come first: when the API fails, the message names the request instead of a missing h1.
  expect(apiResponses.serverErrors(), "API responses with status >= 500").toEqual([]);
  expect(apiResponses.statusesOf("/api/store/meta"), "statuses seen for /api/store/meta").toContain(200);
  expect(apiResponses.statusesOf("/api/admin/auth/session"), "statuses seen for /api/admin/auth/session").toContain(200);
  expect(apiResponses.statusesOf("/api/admin/auth/login"), "statuses seen for /api/admin/auth/login").toContain(200);
  await expect(page.locator("h1")).toHaveText(storeName);
  expect(consoleErrors, "console errors").toEqual([]);
});
