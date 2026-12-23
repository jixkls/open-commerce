import { expect, type Page } from "@playwright/test";
import { adminUrl } from "./urls";

// Public development-only defaults, created by the dev profile bootstrap.
export const devOwner = {
  email: process.env.ADMIN_EMAIL ?? "owner@example.com",
  password: process.env.ADMIN_PASSWORD ?? "dev-owner-password",
  name: "Dono (dev)",
};

export async function loginAsDevOwner(page: Page): Promise<void> {
  await page.goto(`${adminUrl}/login`);
  await page.getByLabel("E-mail").fill(devOwner.email);
  await page.getByLabel("Senha").fill(devOwner.password);
  await page.getByRole("button", { name: "Entrar" }).click();
  // The login page also renders the store name in an h1, so first wait for the signed-in shell.
  await expect(page.getByRole("button", { name: "Sair" })).toBeVisible();
  await expect(page.locator("h1")).toHaveText("open-commerce");
}
