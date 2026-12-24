import { getServerApi } from "./api";

export interface StoreRedirect {
  id: string;
  sourcePath: string;
  targetPath: string;
}

const DEFAULT_CACHE_TTL_MS = 30_000;

let cachedMap: Map<string, StoreRedirect> | null = null;
let cacheExpiresAt = 0;
let inFlightRefresh: Promise<Map<string, StoreRedirect>> | null = null;

function getCacheTtlMs(): number {
  const raw = process.env.REDIRECTS_CACHE_TTL_MS;
  if (!raw) return DEFAULT_CACHE_TTL_MS;
  const parsed = Number.parseInt(raw, 10);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : DEFAULT_CACHE_TTL_MS;
}

export function normalizeRequestPathname(pathname: string): string {
  if (pathname.length > 1 && pathname.endsWith("/")) {
    return pathname.slice(0, -1);
  }
  return pathname;
}

export function isSafeInternalTarget(targetPath: string): boolean {
  if (!targetPath.startsWith("/") || targetPath.startsWith("//")) return false;
  if (targetPath.includes("\\")) return false;
  return true;
}

export function buildRedirectDestination(requestUrl: URL, targetPath: string): URL | null {
  if (!isSafeInternalTarget(targetPath)) return null;
  let destination: URL;
  try {
    destination = new URL(targetPath, requestUrl.origin);
  } catch {
    return null;
  }
  if (destination.origin !== requestUrl.origin) return null;

  requestUrl.searchParams.forEach((value, key) => {
    if (!destination.searchParams.has(key)) {
      destination.searchParams.append(key, value);
    }
  });
  return destination;
}

async function fetchRedirectMap(): Promise<Map<string, StoreRedirect>> {
  const { data, error } = await getServerApi().GET("/api/store/redirects");
  if (error || !data) {
    throw new Error("Failed to load store redirects");
  }
  const map = new Map<string, StoreRedirect>();
  for (const entry of data) {
    if (!entry.id || !entry.sourcePath || !entry.targetPath) continue;
    if (!isSafeInternalTarget(entry.targetPath)) continue;
    map.set(normalizeRequestPathname(entry.sourcePath), {
      id: entry.id,
      sourcePath: entry.sourcePath,
      targetPath: entry.targetPath,
    });
  }
  return map;
}

async function loadRedirectMap(now: number): Promise<Map<string, StoreRedirect>> {
  if (cachedMap !== null && now < cacheExpiresAt) {
    return cachedMap;
  }
  if (inFlightRefresh) {
    return inFlightRefresh;
  }

  inFlightRefresh = fetchRedirectMap()
    .then((fresh) => {
      cachedMap = fresh;
      cacheExpiresAt = Date.now() + getCacheTtlMs();
      return fresh;
    })
    .catch(() => {
      // Fail open: keep the last known map (or empty on cold start) so storefront traffic is never blocked.
      return cachedMap ?? new Map<string, StoreRedirect>();
    })
    .finally(() => {
      inFlightRefresh = null;
    });

  return inFlightRefresh;
}

export async function resolveRedirect(
  pathname: string,
  now: number = Date.now(),
): Promise<StoreRedirect | undefined> {
  const map = await loadRedirectMap(now);
  return map.get(normalizeRequestPathname(pathname));
}

export function recordRedirectHit(id: string): void {
  void getServerApi()
    .POST("/api/store/redirects/{id}/hit", { params: { path: { id } } })
    .catch(() => {
      // Fire-and-forget: never fail or delay the 301 response.
    });
}

export function clearRedirectCache(): void {
  cachedMap = null;
  cacheExpiresAt = 0;
  inFlightRefresh = null;
}
