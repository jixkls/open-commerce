import path from "node:path";
import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  transpilePackages: ["@open-commerce/api-client"],
  // Standalone image for Docker. The tracing root is the monorepo root, so workspace packages are traced too.
  output: "standalone",
  outputFileTracingRoot: path.join(import.meta.dirname, ".."),
  async rewrites() {
    const apiBaseUrl = (process.env.API_INTERNAL_URL ?? "http://localhost:8080").replace(/\/+$/, "");
    return [
      {
        source: "/media/:path*",
        destination: `${apiBaseUrl}/media/:path*`,
      },
    ];
  },
};

export default nextConfig;
