import { createApiClient } from "@open-commerce/api-client";
import { act, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { getApi, SESSION_EXPIRED_EVENT } from "../lib/api";
import { ALL_ADMIN_MODULES } from "./roles";
import { AuthProvider, useAuth } from "./AuthProvider";

vi.mock("../lib/api");

function Probe() {
  const { state } = useAuth();
  return <p>{state.status}</p>;
}

function stubSession(respond: () => Response | Promise<Response>) {
  const fetchStub = vi.fn(async () => respond());
  vi.mocked(getApi).mockImplementation(() => createApiClient("http://test", { fetch: fetchStub }));
}

function renderProbe() {
  render(
    <AuthProvider>
      <Probe />
    </AuthProvider>,
  );
}

describe("AuthProvider", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });

  it("isAuthenticatedWhenSessionHasAuthenticatedStatusAndUser", async () => {
    stubSession(() =>
      Response.json({
        status: "AUTHENTICATED",
        user: { id: "1", name: "Ana", email: "a@b.c", role: "ADMIN", modules: [...ALL_ADMIN_MODULES] },
      }),
    );
    renderProbe();
    expect(await screen.findByText("authenticated")).toBeInTheDocument();
  });

  it("isTwoFactorEnrollmentWhenSessionRequiresEnrollment", async () => {
    stubSession(() =>
      Response.json({ status: "TWO_FACTOR_ENROLLMENT_REQUIRED", pendingEmail: "a@b.c" }),
    );
    renderProbe();
    expect(await screen.findByText("two_factor_enrollment")).toBeInTheDocument();
  });

  it("isTwoFactorVerificationWhenSessionRequiresVerification", async () => {
    stubSession(() =>
      Response.json({ status: "TWO_FACTOR_VERIFICATION_REQUIRED", pendingEmail: "a@b.c" }),
    );
    renderProbe();
    expect(await screen.findByText("two_factor_verification")).toBeInTheDocument();
  });

  it("isAnonymousWhenSessionStatusIsAnonymous", async () => {
    stubSession(() => Response.json({ status: "ANONYMOUS" }));
    renderProbe();
    expect(await screen.findByText("anonymous")).toBeInTheDocument();
  });

  it("isErrorOnServerFailureOrNetworkError", async () => {
    stubSession(() => new Response(null, { status: 500 }));
    renderProbe();
    expect(await screen.findByText("error")).toBeInTheDocument();
  });

  it("isErrorWhenFetchRejects", async () => {
    stubSession(() => Promise.reject(new TypeError("network")));
    renderProbe();
    expect(await screen.findByText("error")).toBeInTheDocument();
  });

  it("becomesAnonymousOnSessionExpiredEvent", async () => {
    stubSession(() =>
      Response.json({
        status: "AUTHENTICATED",
        user: { id: "1", name: "Ana", email: "a@b.c", role: "ADMIN", modules: [...ALL_ADMIN_MODULES] },
      }),
    );
    renderProbe();
    await screen.findByText("authenticated");

    act(() => {
      window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
    });

    expect(screen.getByText("anonymous")).toBeInTheDocument();
  });
});
