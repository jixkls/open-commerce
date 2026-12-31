import type { NextRequest } from "next/server";

export const dynamic = "force-dynamic";

const FORWARDED_RESPONSE_HEADERS = [
  "content-type",
  "cache-control",
  "etag",
  "last-modified",
  "content-length",
] as const;

interface MediaRouteContext {
  params: Promise<{ path: string[] }>;
}

function isSafeSegment(segment: string): boolean {
  if (!segment || segment === "." || segment === "..") {
    return false;
  }
  if (segment.includes("/") || segment.includes("\\") || segment.includes("\0")) {
    return false;
  }
  let decoded: string;
  try {
    decoded = decodeURIComponent(segment);
  } catch {
    return false;
  }
  if (!decoded || decoded === "." || decoded === "..") {
    return false;
  }
  if (decoded.includes("/") || decoded.includes("\\") || decoded.includes("\0")) {
    return false;
  }
  return true;
}

async function proxyMedia(
  _request: NextRequest,
  context: MediaRouteContext,
  method: "GET" | "HEAD",
): Promise<Response> {
  const { path } = await context.params;
  if (!Array.isArray(path) || path.length === 0 || !path.every(isSafeSegment)) {
    return new Response("Invalid media path", { status: 400 });
  }

  const apiBaseUrl = (process.env.API_INTERNAL_URL ?? "http://localhost:8080")
    .trim()
    .replace(/\/+$/, "");
  const encodedPath = path.map((segment) => encodeURIComponent(segment)).join("/");
  const targetUrl = `${apiBaseUrl}/media/${encodedPath}`;

  try {
    const parsed = new URL(targetUrl);
    if (!parsed.pathname.startsWith("/media/")) {
      return new Response("Invalid media path", { status: 400 });
    }
  } catch {
    return new Response("Invalid upstream URL", { status: 502 });
  }

  let upstream: Response;
  try {
    upstream = await fetch(targetUrl, {
      method,
      redirect: "manual",
    });
  } catch {
    return new Response("Media upstream unavailable", { status: 502 });
  }

  const headers = new Headers();
  for (const headerName of FORWARDED_RESPONSE_HEADERS) {
    const value = upstream.headers.get(headerName);
    if (value !== null) {
      headers.set(headerName, value);
    }
  }

  return new Response(method === "HEAD" ? null : upstream.body, {
    status: upstream.status,
    headers,
  });
}

export async function GET(
  request: NextRequest,
  context: MediaRouteContext,
): Promise<Response> {
  return proxyMedia(request, context, "GET");
}

export async function HEAD(
  request: NextRequest,
  context: MediaRouteContext,
): Promise<Response> {
  return proxyMedia(request, context, "HEAD");
}
