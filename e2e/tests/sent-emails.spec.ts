import { expect, test } from "@playwright/test";
import { loginAsDevAdmin } from "../fixtures/adminLogin";
import { collectApiResponses } from "../fixtures/apiResponses";
import { adminUrl, mailpitUrl } from "../fixtures/urls";

test("admin sends a test e-mail and resends it", async ({ page, request }) => {
  const apiResponses = collectApiResponses(page);
  const consoleErrors: string[] = [];
  page.on("console", (message) => {
    if (message.type() === "error") consoleErrors.push(message.text());
  });
  page.on("pageerror", (error) => consoleErrors.push(error.message));

  const recipient = `e2e-${Date.now()}@example.com`;

  await loginAsDevAdmin(page);
  await page.goto(`${adminUrl}/store/emails`);
  await page.getByRole("button", { name: "Enviar e-mail de teste" }).click();
  const testEmailDialog = page.getByRole("dialog", { name: "Enviar e-mail de teste" });
  await testEmailDialog.getByRole("textbox", { name: "Destinatário", exact: true }).fill(recipient);
  await testEmailDialog.getByRole("button", { name: "Enviar", exact: true }).click();

  const recipientRows = page.getByRole("row").filter({ hasText: recipient });
  await expect(recipientRows).toHaveCount(1);
  await expect(recipientRows.first()).toContainText("Enviado");

  await recipientRows.first().getByRole("button", { name: "Reenviar" }).click();
  await expect(recipientRows).toHaveCount(2);

  await expect
    .poll(
      async () => {
        const response = await request.get(
          `${mailpitUrl}/api/v1/search?query=${encodeURIComponent(`to:"${recipient}"`)}`,
        );
        return (await response.json()).messages_count;
      },
      { message: "messages delivered to Mailpit", timeout: 15_000 },
    )
    .toBe(2);

  expect(apiResponses.serverErrors(), "API responses with status >= 500").toEqual([]);
  expect(apiResponses.statusesOf("/api/admin/emails/test"), "statuses seen for /api/admin/emails/test").toContain(201);
  expect(consoleErrors, "console errors").toEqual([]);
});
