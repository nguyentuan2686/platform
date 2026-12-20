# Build context: repo root.  docker build -f services/web/Dockerfile -t web:local .
FROM node:22-alpine AS build
WORKDIR /src
ENV NEXT_TELEMETRY_DISABLED=1
# SEO knowledge pages are generated at build time from the approved corpus.
COPY knowledge/tuvi /knowledge/tuvi
ENV KNOWLEDGE_DIR=/knowledge/tuvi
# Canonical URLs of the static pages are baked at build time: pass the public origin (empty = localhost default).
ARG WEB_ORIGIN=
ENV WEB_ORIGIN=${WEB_ORIGIN}
# npm workspace (root package.json): the root lockfile and every workspace manifest (npm ci checks them all), then
# only this app's dependency tree, the shared core (packages/web-core) included.
COPY package.json package-lock.json ./
COPY packages/web-core/package.json packages/web-core/
COPY services/web/package.json services/web/
COPY services/web-astro/package.json services/web-astro/
# The npm cache survives a registry reset between retries; npm also retries a dropped download itself.
RUN --mount=type=cache,target=/root/.npm npm ci --workspace services/web --include-workspace-root=false --fetch-retries=5 --fetch-retry-mintimeout=20000 --no-audit --no-fund
COPY packages/web-core/ packages/web-core/
COPY services/web/ services/web/
RUN npm run build --workspace services/web

FROM node:22-alpine
# The base image lags behind Alpine security fixes (Trivy 2026-12-20: busybox CVE-2026-124747): apply them. Bump
# OS_PATCH_DATE to pull in newer fixes when Trivy reports one (the layer is cached).
ARG OS_PATCH_DATE=2026-12-20
RUN echo "os patches as of ${OS_PATCH_DATE}" && apk upgrade --no-cache
# NEXT_MANUAL_SIG_HANDLE: Next installs no SIGTERM handler; src/instrumentation.ts -> lib/shutdown.ts closes the server,
# flushes the counted page views to identity-svc (<= 3 s), then exits.
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0 \
    NEXT_MANUAL_SIG_HANDLE=true
# The standalone output keeps the workspace layout (outputFileTracingRoot = repo root): server.js is under services/web.
COPY --from=build --chown=node:node /src/services/web/.next/standalone ./
COPY --from=build --chown=node:node /src/services/web/.next/static ./services/web/.next/static
# Runtime only runs `node server.js`: the package managers bundled in the base image (npm, npx, corepack, yarn) are
# never used here and their own dependencies carry CVEs (Trivy image scan), so they are removed.
RUN rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack /opt/yarn-v* \
    /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn /usr/local/bin/yarnpkg
USER node
EXPOSE 3000
# No HEALTHCHECK: orchestrator probes /health/live and /health/ready.
CMD ["node", "services/web/server.js"]
