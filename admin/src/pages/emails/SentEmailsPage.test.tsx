import { createApiClient } from "@open-commerce/api-client";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useAuth } from "../../auth/AuthProvider";
import type { AdminRole } from "../../auth/roles";
import { getApi } from "../../lib/api";
import { SentEmailsPage } from "./SentEmailsPage";

vi.mock("../../auth/AuthProvider");
vi.mock("../../lib/api");

type EmailLogView = {
  id: string;
  createdAt: string;
  updatedAt: string;
  recipient: string;
  template: string;
  status: "QUEUED" | "SENT" | "DELIVERED" | "BOUNCED" | "COMPLAINED" | "FAILED";
  subject?: string;
  errorMessage?: string;
};

function emailLog(overrides: Partial<EmailLogView> = {}): EmailLogView {
  return {
    id: "email-1",
    createdAt: "2026-12-22T10:30:00Z",
    updatedAt: "2026-12-22T10:30:00Z",
    recipient: "cliente@example.com",
    template: "TEST",
    status: "SENT",
    subject: "Olá",
    ...overrides,
  };
}

function page(items: EmailLogView[], totalElements = items.length) {
  return Response.json({ items, page: 0, size: 20, totalElements });
}

interface RecordedRequest {
  method: string;
  url: string;
  body: string;
}

function useFetch(handler: (request: Request) => Promise<Response> | Response) {
  const recordedRequests: RecordedRequest[] = [];
  const fetchStub = vi.fn<typeof fetch>(async (input, init) => {
    const request = new Request(input, init);
    recordedRequests.push({ method: request.method, url: request.url, body: await request.clone().text() });
    return handler(request);
  });
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
  return recordedRequests;
}

function requestsTo(recordedRequests: RecordedRequest[], method: string) {
  return recordedRequests.filter((request) => request.method === method);
}

function mockSignedIn(role: AdminRole) {
  vi.mocked(useAuth).mockReturnValue({
    state: {
      status: "authenticated",
      user: { id: "admin-1", name: "Atual", email: "atual@loja.com", role, modules: ["EMAILS"] },
    },
    reload: vi.fn(),
    login: vi.fn(),
    startTwoFactorSetup: vi.fn(),
    enrollTwoFactor: vi.fn(),
    completeEnrollment: vi.fn(),
    verifyTwoFactor: vi.fn(),
    logout: vi.fn(),
  });
}

function submitTestEmail(recipient: string) {
  fireEvent.click(screen.getByRole("button", { name: "Enviar e-mail de teste" }));
  const dialog = screen.getByRole("dialog", { name: "Enviar e-mail de teste" });
  fireEvent.change(within(dialog).getByLabelText("Destinatário"), { target: { value: recipient } });
  fireEvent.click(within(dialog).getByRole("button", { name: "Enviar" }));
}

describe("SentEmailsPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    mockSignedIn("ADMIN");
  });

  it("listsEmailsWithPtBrLabels", async () => {
    useFetch(() => page([emailLog({ subject: undefined })]));

    render(<SentEmailsPage />);

    const row = (await screen.findByText("cliente@example.com")).closest("tr") as HTMLElement;
    expect(within(row).getByText("Enviado")).toBeInTheDocument();
    expect(within(row).getByText("E-mail de teste")).toBeInTheDocument();
    expect(within(row).getAllByText("—")).toHaveLength(2);
    expect(screen.getByText("Página 1 de 1")).toBeInTheDocument();
  });

  it("resendCallsApiAndReloadsList", async () => {
    let releaseResend: (response: Response) => void = () => {};
    const fetchStub = useFetch((request) => {
      if (request.method === "POST") {
        return new Promise<Response>((resolve) => {
          releaseResend = resolve;
        });
      }
      return page([emailLog()]);
    });

    render(<SentEmailsPage />);
    const button = await screen.findByRole("button", { name: "Reenviar" });

    fireEvent.click(button);

    await waitFor(() => expect(button).toBeDisabled());
    expect(new URL(requestsTo(fetchStub, "POST")[0].url).pathname).toBe("/api/admin/emails/email-1/resend");

    releaseResend(Response.json(emailLog({ id: "email-2" }), { status: 201 }));

    await waitFor(() => expect(requestsTo(fetchStub, "GET")).toHaveLength(2));
    await waitFor(() => expect(screen.getByRole("button", { name: "Reenviar" })).toBeEnabled());
  });

  it("showsMessageWhenResendFails", async () => {
    useFetch((request) =>
      request.method === "POST" ? Response.json({}, { status: 500 }) : page([emailLog()]),
    );

    render(<SentEmailsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Reenviar" }));

    expect(await screen.findByText("Não foi possível reenviar o e-mail.")).toBeInTheDocument();
  });

  it("sendsTestEmailAndReloads", async () => {
    const fetchStub = useFetch((request) =>
      request.method === "POST" ? Response.json(emailLog(), { status: 201 }) : page([emailLog()]),
    );

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    submitTestEmail("novo@example.com");

    await waitFor(() => expect(requestsTo(fetchStub, "GET")).toHaveLength(2));
    expect(JSON.parse(requestsTo(fetchStub, "POST")[0].body)).toEqual({ recipient: "novo@example.com" });
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("showsValidationErrorForInvalidTestRecipient", async () => {
    useFetch((request) =>
      request.method === "POST" ? Response.json({ title: "Bad Request" }, { status: 400 }) : page([emailLog()]),
    );

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    submitTestEmail("invalido");

    expect(await screen.findByText("Informe um e-mail válido.")).toBeInTheDocument();
  });

  it("filtersByStatus", async () => {
    const fetchStub = useFetch(() => page([emailLog()]));

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "FAILED" } });

    await waitFor(() => expect(requestsTo(fetchStub, "GET")).toHaveLength(2));
    const searchParams = new URL(requestsTo(fetchStub, "GET")[1].url).searchParams;
    expect(searchParams.get("status")).toBe("FAILED");
    expect(searchParams.get("page")).toBe("0");
  });

  it("filtersByRecipientOnEnter", async () => {
    const fetchStub = useFetch(() => page([emailLog()]));

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    const input = screen.getByLabelText("Buscar destinatário");
    fireEvent.change(input, { target: { value: "ana" } });
    expect(requestsTo(fetchStub, "GET")).toHaveLength(1);
    fireEvent.keyDown(input, { key: "Enter" });

    await waitFor(() => expect(requestsTo(fetchStub, "GET")).toHaveLength(2));
    expect(new URL(requestsTo(fetchStub, "GET")[1].url).searchParams.get("recipient")).toBe("ana");
  });

  it("showsEmptyState", async () => {
    useFetch(() => page([]));

    render(<SentEmailsPage />);

    expect(await screen.findByText("Nenhum e-mail enviado ainda.")).toBeInTheDocument();
  });

  it("showsErrorStateAndRetries", async () => {
    let attempts = 0;
    useFetch(() => (++attempts === 1 ? Response.json({}, { status: 500 }) : page([emailLog()])));

    render(<SentEmailsPage />);

    expect(await screen.findByText("Não foi possível carregar os e-mails.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByText("cliente@example.com")).toBeInTheDocument();
  });

  it("longErrorIsTruncatedWithFullTextInTitle", async () => {
    const longMessage = "Falha de entrega ".repeat(30).trim();
    useFetch(() => page([emailLog({ status: "FAILED", errorMessage: longMessage })]));

    render(<SentEmailsPage />);

    const errorCell = await screen.findByTitle(longMessage);
    expect(errorCell).toHaveClass("truncate");
  });

  it("paginatesWithPreviousAndNext", async () => {
    const fetchStub = useFetch(() => page([emailLog()], 45));

    render(<SentEmailsPage />);
    await screen.findByText("Página 1 de 3");
    expect(screen.getByRole("button", { name: "Anterior" })).toBeDisabled();

    fireEvent.click(screen.getByRole("button", { name: "Próxima" }));

    await screen.findByText("Página 2 de 3");
    const searchParams = new URL(requestsTo(fetchStub, "GET")[1].url).searchParams;
    expect(searchParams.get("page")).toBe("1");
    expect(searchParams.get("size")).toBe("20");
  });

  it("confirmsResendWithReturnedStatusAndClearsItOnNextAction", async () => {
    useFetch((request) =>
      request.method === "POST"
        ? Response.json(emailLog({ id: "email-2", status: "SENT" }), { status: 201 })
        : page([emailLog({ status: "FAILED", errorMessage: "boom" })]),
    );

    render(<SentEmailsPage />);
    await screen.findByText("Falhou");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "FAILED" } });
    fireEvent.click(await screen.findByRole("button", { name: "Reenviar" }));

    expect(await screen.findByRole("status")).toHaveTextContent("Reenvio registrado: Enviado.");

    submitTestEmail("novo@example.com");

    expect(await screen.findByText("E-mail de teste registrado: Enviado.")).toBeInTheDocument();
    expect(screen.queryByText("Reenvio registrado: Enviado.")).not.toBeInTheDocument();
  });

  it("confirmsTestSendWithReturnedStatus", async () => {
    useFetch((request) =>
      request.method === "POST" ? Response.json(emailLog(), { status: 201 }) : page([emailLog()]),
    );

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");
    submitTestEmail("novo@example.com");

    expect(await screen.findByRole("status")).toHaveTextContent("E-mail de teste registrado: Enviado.");
  });

  it("recipientAndSubjectCellsCarryFullTextInTitle", async () => {
    useFetch(() => page([emailLog({ recipient: "longo@example.com", subject: "Assunto completo" })]));

    render(<SentEmailsPage />);

    expect(await screen.findByTitle("longo@example.com")).toHaveClass("truncate");
    expect(screen.getByTitle("Assunto completo")).toHaveClass("truncate");
  });

  it("showsLoadingInsteadOfStaleRowsWhenFilterChanges", async () => {
    let releaseFilteredList: (response: Response) => void = () => {};
    let requestCount = 0;
    useFetch(() =>
      ++requestCount === 1
        ? page([emailLog()])
        : new Promise<Response>((resolve) => {
            releaseFilteredList = resolve;
          }),
    );

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "FAILED" } });

    expect(screen.getByText("Carregando…")).toBeInTheDocument();
    expect(screen.queryByText("cliente@example.com")).not.toBeInTheDocument();
    await waitFor(() => expect(requestCount).toBe(2));
    releaseFilteredList(page([]));
    expect(await screen.findByText("Nenhum e-mail encontrado para os filtros aplicados.")).toBeInTheDocument();
  });

  it("showsDatesInStoreTimeZone", async () => {
    useFetch(() => page([emailLog({ createdAt: "2026-12-28T23:30:00Z" })]));

    render(<SentEmailsPage />);

    const date = await screen.findByText("28/12/2026, 20:30:00");
    expect(date).toHaveAttribute("datetime", "2026-12-28T23:30:00Z");
  });

  it("disablesEveryResendWhileOneIsInFlight", async () => {
    let releaseResend: (response: Response) => void = () => {};
    const fetchStub = useFetch((request) => {
      if (request.method === "POST") {
        return new Promise<Response>((resolve) => {
          releaseResend = resolve;
        });
      }
      return page([emailLog(), emailLog({ id: "email-2", recipient: "outra@example.com" })]);
    });

    render(<SentEmailsPage />);
    const [firstButton, secondButton] = await screen.findAllByRole("button", { name: "Reenviar" });

    fireEvent.click(firstButton);

    await waitFor(() => expect(secondButton).toBeDisabled());
    expect(firstButton).toBeDisabled();
    fireEvent.click(secondButton);
    await waitFor(() => expect(requestsTo(fetchStub, "POST")).toHaveLength(1));
    releaseResend(Response.json(emailLog({ id: "email-3" }), { status: 201 }));
    await waitFor(() => {
      for (const button of screen.getAllByRole("button", { name: "Reenviar" })) {
        expect(button).toBeEnabled();
      }
    });
  });

  it("goesBackToFirstPageAfterResend", async () => {
    const fetchStub = useFetch((request) =>
      request.method === "POST" ? Response.json(emailLog({ id: "email-2" }), { status: 201 }) : page([emailLog()], 45),
    );

    render(<SentEmailsPage />);
    await screen.findByText("Página 1 de 3");
    fireEvent.click(screen.getByRole("button", { name: "Próxima" }));
    await screen.findByText("Página 2 de 3");

    fireEvent.click(screen.getByRole("button", { name: "Reenviar" }));

    expect(await screen.findByText("Página 1 de 3")).toBeInTheDocument();
    expect(requestsTo(fetchStub, "GET")).toHaveLength(3);
    expect(new URL(requestsTo(fetchStub, "GET")[2].url).searchParams.get("page")).toBe("0");
  });

  it("clearingSearchRemovesRecipientFilter", async () => {
    const fetchStub = useFetch(() => page([emailLog()]));

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");
    const input = screen.getByLabelText("Buscar destinatário");
    fireEvent.change(input, { target: { value: "ana" } });
    fireEvent.keyDown(input, { key: "Enter" });
    await screen.findByText("cliente@example.com");

    fireEvent.change(input, { target: { value: "" } });

    expect(await screen.findByText("cliente@example.com")).toBeInTheDocument();
    expect(requestsTo(fetchStub, "GET")).toHaveLength(3);
    const searchParams = new URL(requestsTo(fetchStub, "GET")[2].url).searchParams;
    expect(searchParams.has("recipient")).toBe(false);
    expect(searchParams.get("page")).toBe("0");
  });

  it("showsFilteredEmptyStateWithoutPagination", async () => {
    useFetch((request) => (new URL(request.url).searchParams.has("status") ? page([]) : page([emailLog()])));

    render(<SentEmailsPage />);
    await screen.findByText("Página 1 de 1");

    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "FAILED" } });

    expect(await screen.findByText("Nenhum e-mail encontrado para os filtros aplicados.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Próxima" })).not.toBeInTheDocument();
    expect(screen.queryByText("Página 1 de 1")).not.toBeInTheDocument();
  });

  it("hidesTestEmailButtonForNonAdmin", async () => {
    mockSignedIn("MANAGER");
    useFetch(() => page([emailLog()]));

    render(<SentEmailsPage />);

    expect(await screen.findByRole("button", { name: "Reenviar" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Enviar e-mail de teste" })).not.toBeInTheDocument();
  });

  it("testEmailModalClosesOnSuccess", async () => {
    useFetch((request) =>
      request.method === "POST" ? Response.json(emailLog(), { status: 201 }) : page([emailLog()]),
    );

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    submitTestEmail("novo@example.com");

    expect(await screen.findByRole("status")).toHaveTextContent("E-mail de teste registrado: Enviado.");
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Enviar e-mail de teste" }));
    expect(screen.getByLabelText("Destinatário")).toHaveValue("");
  });

  it("testEmailErrorStaysInsideModal", async () => {
    useFetch((request) =>
      request.method === "POST" ? Response.json({}, { status: 500 }) : page([emailLog()]),
    );

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");

    submitTestEmail("novo@example.com");

    const dialog = screen.getByRole("dialog");
    expect(await within(dialog).findByRole("alert")).toHaveTextContent("Não foi possível enviar o e-mail de teste.");
    expect(within(dialog).getByLabelText("Destinatário")).toHaveValue("novo@example.com");
  });

  it("escapeDoesNotCloseTestModalWhileSending", async () => {
    let releaseSend: (response: Response) => void = () => {};
    useFetch((request) => {
      if (request.method === "POST") {
        return new Promise<Response>((resolve) => {
          releaseSend = resolve;
        });
      }
      return page([emailLog()]);
    });

    render(<SentEmailsPage />);
    await screen.findByText("cliente@example.com");
    submitTestEmail("novo@example.com");
    const dialog = screen.getByRole("dialog");
    await waitFor(() => expect(within(dialog).getByRole("button", { name: "Enviar" })).toBeDisabled());

    fireEvent.keyDown(window, { key: "Escape" });

    expect(screen.getByRole("dialog")).toBeInTheDocument();
    releaseSend(Response.json({}, { status: 500 }));
    expect(await within(dialog).findByRole("alert")).toBeInTheDocument();
    fireEvent.keyDown(window, { key: "Escape" });
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("emptyPageAfterFirstKeepsPagination", async () => {
    useFetch((request) =>
      new URL(request.url).searchParams.get("page") === "0" ? page([emailLog()], 45) : page([], 20),
    );

    render(<SentEmailsPage />);
    await screen.findByText("Página 1 de 3");
    fireEvent.click(screen.getByRole("button", { name: "Próxima" }));

    expect(await screen.findByText("Nenhum e-mail enviado ainda.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Anterior" })).toBeEnabled();
  });
});
