# syntax=docker/dockerfile:1.7

# Stage 1: Deterministic production dependency install (supports sharp native binaries)
FROM node:20-bookworm-slim AS deps
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force

# Stage 2: Minimal Non-Root Runtime with persistent /app/session volume
FROM node:20-bookworm-slim AS runtime
LABEL org.opencontainers.image.title="criticando-whatsapp-gateway" \
      org.opencontainers.image.description="Criticando WhatsApp Gateway (Baileys + WebP 512x512 Stickers)"

WORKDIR /app

ENV NODE_ENV=production \
    PORT=3001 \
    SESSION_DIR=/app/session \
    LOG_LEVEL=info

COPY --from=deps --chown=node:node /app/node_modules ./node_modules
COPY --chown=node:node package.json ./
COPY --chown=node:node src/ ./src/

RUN mkdir -p /app/session && chown -R node:node /app/session

USER node

VOLUME ["/app/session"]
EXPOSE 3001

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:' + (process.env.PORT || 3001) + '/livez').then(r => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))"

CMD ["node", "src/index.js"]
