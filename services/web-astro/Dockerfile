# Build context: repo root.  docker build -f services/web-astro/Dockerfile -t web-astro:local .
FROM node:22-alpine AS build
WORKDIR /src
ENV NEXT_TELEMETRY_DISABLED=1
# npm workspace (root package.json): the root lockfile and every workspace manifest (npm ci checks them all), then
# only this app's dependency tree, the shared core (packages/web-core) included.
COPY package.json package-lock.json ./
COPY packages/web-core/package.json packages/web-core/
COPY services/web/package.json services/web/
COPY services/web-astro/package.json services/web-astro/
# The npm cache survives a registry reset between retries; npm also retries a dropped download itself.
RUN --mount=type=cache,target=/root/.npm npm ci --workspace services/web-astro --include-workspace-root=false --fetch-retries=5 --fetch-retry-mintimeout=20000 --no-audit --no-fund
COPY packages/web-core/ packages/web-core/
COPY services/web-astro/ services/web-astro/
RUN npm run build --workspace services/web-astro

FROM node:22-alpine
# The base image lags behind Alpine security fixes (Trivy 2026-12-20: busybox CVE-2026-124747): apply them. Bump
# OS_PATCH_DATE to pull in newer fixes when Trivy reports one (the layer is cached).
ARG OS_PATCH_DATE=2026-12-20
RUN echo "os patches as of ${OS_PATCH_DATE}" && apk upgrade --no-cache
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3002 HOSTNAME=0.0.0.0
# The standalone output keeps the workspace layout (outputFileTracingRoot = repo root): server.js is under services/web-astro.
COPY --from=build --chown=node:node /src/services/web-astro/.next/standalone ./
COPY --from=build --chown=node:node /src/services/web-astro/.next/static ./services/web-astro/.next/static
COPY --from=build --chown=node:node /src/services/web-astro/public ./services/web-astro/public
COPY --from=build --chown=node:node /src/services/web-astro/data ./services/web-astro/data
# Runtime only runs `node server.js`: the package managers bundled in the base image (npm, npx, corepack, yarn) are
# never used here and their own dependencies carry CVEs (Trivy image scan), so they are removed.
RUN rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack /opt/yarn-v* \
    /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn /usr/local/bin/yarnpkg
USER node
EXPOSE 3002
CMD ["node", "services/web-astro/server.js"]
