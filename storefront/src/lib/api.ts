import { createApiClient } from "@open-commerce/api-client";

export function getServerApi() {
  return createApiClient(process.env.API_INTERNAL_URL ?? "http://localhost:8080");
}
