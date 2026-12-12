# Build context: repo root.  docker build -f services/web-find/Dockerfile -t web-find:local .
FROM node:22-alpine AS build
WORKDIR /src
ENV NEXT_TELEMETRY_DISABLED=1
# npm workspace (root package.json): the root lockfile and every workspace manifest (npm ci checks them all), then
# only this app's dependency tree.
COPY package.json package-lock.json ./
COPY packages/web-core/package.json packages/web-core/
COPY services/web/package.json services/web/
COPY services/web-astro/package.json services/web-astro/
COPY services/web-find/package.json services/web-find/
# The npm cache survives a registry reset between retries; npm also retries a dropped download itself.
RUN --mount=type=cache,target=/root/.npm npm ci --workspace services/web-find --include-workspace-root=false --fetch-retries=5 --fetch-retry-mintimeout=20000 --no-audit --no-fund
COPY services/web-find/ services/web-find/
RUN npm run build --workspace services/web-find

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 PORT=3003 HOSTNAME=0.0.0.0
# The standalone output keeps the workspace layout (outputFileTracingRoot = repo root): server.js is under services/web-find.
COPY --from=build --chown=node:node /src/services/web-find/.next/standalone ./
COPY --from=build --chown=node:node /src/services/web-find/.next/static ./services/web-find/.next/static
COPY --from=build --chown=node:node /src/services/web-find/public ./services/web-find/public
# Runtime only runs `node server.js`: the package managers bundled in the base image (npm, npx, corepack, yarn) are
# never used here and their own dependencies carry CVEs (Trivy image scan), so they are removed.
RUN rm -rf /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/corepack /opt/yarn-v* \
    /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn /usr/local/bin/yarnpkg
USER node
EXPOSE 3003
CMD ["node", "services/web-find/server.js"]
