import { NextResponse } from "next/server";
import type { NextRequest } from "next/server";
import { buildRedirectDestination, recordRedirectHit, resolveRedirect } from "./lib/redirects";

export async function proxy(request: NextRequest): Promise<NextResponse> {
  if (request.method !== "GET" && request.method !== "HEAD") {
    return NextResponse.next();
  }

  const match = await resolveRedirect(request.nextUrl.pathname);
  if (!match) {
    return NextResponse.next();
  }

  const destination = buildRedirectDestination(request.nextUrl, match.targetPath);
  if (!destination) {
    return NextResponse.next();
  }

  recordRedirectHit(match.id);
  return NextResponse.redirect(destination, 301);
}

export const config = {
  matcher: [
    "/((?!_next/static|_next/image|api/|media/|favicon\\.ico|robots\\.txt|sitemap\\.xml).*)",
  ],
};
