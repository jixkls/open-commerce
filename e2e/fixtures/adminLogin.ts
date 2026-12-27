import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { expect, type Page } from "@playwright/test";
import { currentTotpStep, generateTotpCode } from "./totp";
import { adminUrl } from "./urls";

// Public development-only defaults, created by the dev profile bootstrap.
export const devAdmin = {
  email: process.env.ADMIN_EMAIL ?? "admin@example.com",
  password: process.env.ADMIN_PASSWORD ?? "dev-admin-password",
  name: "Admin (dev)",
};

interface TwoFactorState {
  secret: string;
  lastStep: number;
  recoveryCodes: string[];
}

const STATE_FILE = join(tmpdir(), "open-commerce-e2e-2fa-state.json");

export function loadTwoFactorState(): TwoFactorState | undefined {
  if (!existsSync(STATE_FILE)) return undefined;
  return JSON.parse(readFileSync(STATE_FILE, "utf8")) as TwoFactorState;
}

export function saveTwoFactorState(state: TwoFactorState): void {
  writeFileSync(STATE_FILE, JSON.stringify(state, null, 2), "utf8");
}

export function popRecoveryCode(): string {
  const state = loadTwoFactorState();
  if (!state || state.recoveryCodes.length === 0) {
    throw new Error("No unused E2E recovery codes available");
  }
  const [next, ...rest] = state.recoveryCodes;
  if (!next) {
    throw new Error("No unused E2E recovery codes available");
  }
  saveTwoFactorState({ ...state, recoveryCodes: rest });
  return next;
}

export async function submitPassword(page: Page, email = devAdmin.email, password = devAdmin.password): Promise<void> {
  await page.goto(`${adminUrl}/login`);
  await page.getByLabel("E-mail", { exact: true }).fill(email);
  await page.getByLabel("Senha", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Entrar" }).click();
}

export async function enrollTwoFactor(page: Page): Promise<TwoFactorState> {
  await expect(page).toHaveURL(/\/2fa\/setup$/);
  const manualKey = page.getByTestId("totp-manual-key");
  await expect(manualKey).toBeVisible();
  const secret = await manualKey.getAttribute("data-secret");
  if (!secret) throw new Error("Missing TOTP secret attribute");

  const step = currentTotpStep();
  const code = generateTotpCode(secret, step);
  await page.getByLabel("Código de 6 dígitos").fill(code);
  await page.getByRole("button", { name: "Ativar 2FA" }).click();

  const codesList = page.getByTestId("recovery-codes");
  await expect(codesList).toBeVisible();
  const recoveryCodes = await codesList.locator("li").allTextContents();
  expect(recoveryCodes).toHaveLength(8);

  const state: TwoFactorState = { secret, lastStep: step, recoveryCodes };
  saveTwoFactorState(state);

  await page.getByLabel(/Guardei meus códigos/i).check();
  await page.getByRole("button", { name: "Continuar para o painel" }).click();
  await expect(page).toHaveURL(/\/store$/);
  await expect(page.getByText(devAdmin.name)).toBeVisible();
  await expect(page.getByRole("button", { name: "Sair" })).toBeVisible();
  await expect(page.locator("h1")).toHaveText("open-commerce");
  return state;
}

export async function verifyTwoFactor(page: Page): Promise<void> {
  await expect(page).toHaveURL(/\/2fa\/verify$/);
  const state = loadTwoFactorState();
  if (!state) {
    throw new Error("Admin requires 2FA verification, but no E2E 2FA state was recorded");
  }

  const step = currentTotpStep();
  if (step > state.lastStep) {
    const code = generateTotpCode(state.secret, step);
    await page.getByLabel("Código de 6 dígitos").fill(code);
    await page.getByRole("button", { name: "Verificar" }).click();
    saveTwoFactorState({ ...state, lastStep: step });
  } else {
    const recoveryCode = popRecoveryCode();
    await page.getByRole("button", { name: /Usar código de recuperação/i }).click();
    await page.getByLabel("Código de recuperação").fill(recoveryCode);
    await page.getByRole("button", { name: "Verificar" }).click();
  }

  await expect(page).toHaveURL(/\/store$/);
  await expect(page.getByText(devAdmin.name)).toBeVisible();
  await expect(page.getByRole("button", { name: "Sair" })).toBeVisible();
  await expect(page.locator("h1")).toHaveText("open-commerce");
}

export async function loginAsDevAdmin(page: Page): Promise<void> {
  await submitPassword(page);
  await page.waitForURL(/\/2fa\/(setup|verify)$/);
  if (page.url().endsWith("/2fa/setup")) {
    await enrollTwoFactor(page);
  } else {
    await verifyTwoFactor(page);
  }
}
