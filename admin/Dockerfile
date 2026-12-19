# syntax=docker/dockerfile:1
# Build context is the repository root: docker build -f admin/Dockerfile .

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
RUN --mount=type=cache,target=/root/.yarn/berry/cache yarn workspaces focus admin

COPY admin admin
COPY packages/api-client packages/api-client
RUN yarn workspace admin build

# ---- runtime ----
FROM nginx:1.30.9-alpine3.24
COPY admin/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/admin/dist /usr/share/nginx/html
EXPOSE 80
