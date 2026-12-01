# syntax=docker/dockerfile:1

# ---- Build: type-check against the API contract, then bundle ----
FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY openapi.yaml /openapi.yaml
COPY frontend/ ./
# The build checks that src/api/schema.ts still matches the backend's openapi.yaml.
RUN sed -i 's#\.\./openapi\.yaml#/openapi.yaml#g' package.json && npm run build

# ---- Runtime: unprivileged nginx serving the SPA and proxying /api to the backend ----
FROM nginxinc/nginx-unprivileged:1.31-alpine
COPY frontend/nginx/default.conf /etc/nginx/conf.d/default.conf
COPY frontend/nginx/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz > /dev/null || exit 1
