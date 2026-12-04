FROM node:20-bookworm-slim

WORKDIR /app

ENV NODE_ENV=production \
    PORT=3001 \
    SESSION_DIR=/app/session

COPY package.json package-lock.json* ./
RUN npm install --omit=dev && npm cache clean --force

COPY src/ ./src/

RUN mkdir -p /app/session && chown -R node:node /app
USER node

VOLUME ["/app/session"]
EXPOSE 3001

CMD ["node", "src/index.js"]
