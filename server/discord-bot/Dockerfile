# Build from the repository's root (the bot imports the website's docs search):
#   docker build -f server/discord-bot/Dockerfile -t pokedaisy-discord-bot .
FROM node:22-alpine
WORKDIR /app/server/discord-bot
COPY server/discord-bot/package.json server/discord-bot/package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force
COPY server/discord-bot/config.json ./
COPY server/discord-bot/src ./src
COPY website/src/lib/docsearch.js /app/website/src/lib/docsearch.js
RUN mkdir /data && chown node:node /data
USER node
ENV DATA_DIR=/data NODE_ENV=production
CMD ["node", "src/index.js"]
