# syntax=docker/dockerfile:1
# Build context is the repository root: docker build -f storefront/Dockerfile .

# ---- build ----
FROM node:26.15.1-alpine3.25 AS build
# Node 26 no longer bundles corepack. Keep the versions in sync with mise.toml.
RUN npm i -g corepack@0.37.0 && corepack enable
WORKDIR /workspace

# Manifests first, so the install layer is cached while only sources change.
COPY package.json yarn.lock .yarnrc.yml ./
COPY admin/package.json admin/
COPY storefront/package.json storefront/
COPY e2e/package.json e2e/
COPY packages/api-client/package.json packages/api-client/
RUN --mount=type=cache,target=/root/.yarn/berry/cache yarn workspaces focus storefront

COPY storefront storefront
COPY packages/api-client packages/api-client
RUN yarn workspace storefront build

# ---- runtime ----
FROM node:26.15.1-alpine3.25
ENV NODE_ENV=production HOSTNAME=0.0.0.0 PORT=3000
WORKDIR /app

# The standalone output keeps the monorepo layout, so the server is at storefront/server.js.
COPY --from=build --chown=node:node /workspace/storefront/.next/standalone ./
COPY --from=build --chown=node:node /workspace/storefront/.next/static ./storefront/.next/static
# The storefront has no public/ folder yet: add `COPY ... storefront/public ./storefront/public` when it does.

USER node
EXPOSE 3000
CMD ["node", "storefront/server.js"]
