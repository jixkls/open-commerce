import { expect, test, type Page } from "@playwright/test";
import { devAdmin, enrollTwoFactor, loadTwoFactorState, popRecoveryCode, submitPassword } from "../fixtures/adminLogin";
import { collectApiResponses } from "../fixtures/apiResponses";
import { adminUrl } from "../fixtures/urls";

const storeName = "open-commerce";

function collectConsoleErrors(page: Page): string[] {
  const consoleErrors: string[] = [];
  page.on("console", (message) => {
    if (message.type() === "error") consoleErrors.push(message.text());
  });
  page.on("pageerror", (error) => consoleErrors.push(error.message));
  return consoleErrors;
}

test("anonymous visitor is sent to the login page", async ({ page, context }) => {
  const apiResponses = collectApiResponses(page);
  const consoleErrors = collectConsoleErrors(page);

  const sessionResponse = page.waitForResponse((response) => new URL(response.url()).pathname === "/api/admin/auth/session");
  await page.goto(`${adminUrl}/store`);
  const body = await (await sessionResponse).json();

  await expect(page).toHaveURL(/\/login$/);
  expect(body.status).toBe("ANONYMOUS");
  expect(body).not.toHaveProperty("user");
  expect((await context.cookies()).map((cookie) => cookie.name)).toContain("XSRF-TOKEN");
  expect(apiResponses.serverErrors(), "API responses with status >= 500").toEqual([]);
  expect(consoleErrors, "console errors").toEqual([]);
});

test("wrong password shows a generic error", async ({ page }) => {
  const apiResponses = collectApiResponses(page);
  const consoleErrors = collectConsoleErrors(page);

  await page.goto(`${adminUrl}/login`);
  await expect(page.getByRole("button", { name: "Entrar" })).not.toHaveCSS("background-color", "rgba(0, 0, 0, 0)");
  await page.getByLabel("E-mail").fill(devAdmin.email);
  await page.getByLabel("Senha").fill("definitely-not-the-password");
  await page.getByRole("button", { name: "Entrar" }).click();

  await expect(page.getByRole("alert")).toHaveText("E-mail ou senha inválidos.");
  expect(apiResponses.statusesOf("/api/admin/auth/login"), "statuses seen for /api/admin/auth/login").toEqual([401]);
  await expect(page).toHaveURL(/\/login$/);
  expect(apiResponses.serverErrors(), "API responses with status >= 500").toEqual([]);
  expect(consoleErrors.filter((text) => !text.includes("401")), "unexpected console errors").toEqual([]);
});

test("admin enrolls 2FA, keeps session, logs out, and verifies with single-use recovery code", async ({ page, context }) => {
  const apiResponses = collectApiResponses(page);
  const consoleErrors = collectConsoleErrors(page);

  await submitPassword(page);
  await expect(page).toHaveURL(/\/2fa\/(setup|verify)$/);

  const sessionCookie = (await context.cookies()).find((cookie) => cookie.name === "OC_ADMIN_SESSION");
  expect(sessionCookie, "OC_ADMIN_SESSION cookie").toBeDefined();
  expect(sessionCookie?.path).toBe("/api/admin");
  expect(sessionCookie?.httpOnly).toBe(true);

  if (page.url().endsWith("/2fa/setup")) {
    // Cannot bypass mandatory 2FA enrollment by navigating directly to /store.
    await page.goto(`${adminUrl}/store`);
    await expect(page).toHaveURL(/\/2fa\/setup$/);

    await page.getByLabel("Código de 6 dígitos").fill("000000");
    await page.getByRole("button", { name: "Ativar 2FA" }).click();
    await expect(page.getByRole("alert")).toContainText(/inválido/i);

    await enrollTwoFactor(page);
  } else {
    const recoveryCode = popRecoveryCode();
    await page.getByRole("button", { name: /Usar código de recuperação/i }).click();
    await page.getByLabel("Código de recuperação").fill(recoveryCode);
    await page.getByRole("button", { name: "Verificar" }).click();
    await expect(page).toHaveURL(/\/store$/);
    await expect(page.getByText(devAdmin.name)).toBeVisible();
    await expect(page.getByRole("button", { name: "Sair" })).toBeVisible();
  }

  await expect(page.locator("h1")).toHaveText(storeName);
  await expect(page.getByText(devAdmin.name)).toBeVisible();

  const currencyBox = await page.locator("header").getByText("BRL", { exact: true }).boundingBox();
  const nameBox = await page.getByText(devAdmin.name).boundingBox();
  expect(currencyBox, "currency box").not.toBeNull();
  expect(nameBox, "user name box").not.toBeNull();
  expect(
    nameBox!.x - (currencyBox!.x + currencyBox!.width),
    "horizontal gap between the currency and the user name in the header",
  ).toBeGreaterThanOrEqual(24);
  await expect(page.getByText("Administrador", { exact: true })).toBeVisible();

  await page.reload();
  await expect(page.getByRole("button", { name: "Sair" })).toBeVisible();
  await expect(page).toHaveURL(/\/store$/);

  await page.getByRole("button", { name: "Sair" }).click();
  await expect(page).toHaveURL(/\/login$/);

  // Second login must require 2FA verification, and a consumed recovery code cannot be reused.
  await submitPassword(page);
  await expect(page).toHaveURL(/\/2fa\/verify$/);
  await page.goto(`${adminUrl}/store`);
  await expect(page).toHaveURL(/\/2fa\/verify$/);

  const state = loadTwoFactorState();
  expect(state).toBeDefined();
  const usedRecoveryCode = popRecoveryCode();
  await page.getByRole("button", { name: /Usar código de recuperação/i }).click();
  await page.getByLabel("Código de recuperação").fill(usedRecoveryCode);
  await page.getByRole("button", { name: "Verificar" }).click();
  await expect(page).toHaveURL(/\/store$/);
  await expect(page.getByText(devAdmin.name)).toBeVisible();
  await expect(page.getByRole("button", { name: "Sair" })).toBeVisible();

  await page.getByRole("button", { name: "Sair" }).click();
  await expect(page).toHaveURL(/\/login$/);
  await submitPassword(page);
  await expect(page).toHaveURL(/\/2fa\/verify$/);
  await page.getByRole("button", { name: /Usar código de recuperação/i }).click();
  await page.getByLabel("Código de recuperação").fill(usedRecoveryCode);
  await page.getByRole("button", { name: "Verificar" }).click();
  await expect(page.getByRole("alert")).toContainText(/inválido/i);

  expect(apiResponses.serverErrors(), "API responses with status >= 500").toEqual([]);
  expect(consoleErrors.filter((text) => !text.includes("422")), "unexpected console errors").toEqual([]);
});
