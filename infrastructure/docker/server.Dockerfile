FROM node:22-alpine AS base
WORKDIR /app
RUN apk add --no-cache openssl wget

COPY package.json tsconfig.base.json ./
COPY packages/shared-types/package.json ./packages/shared-types/
COPY packages/validation/package.json ./packages/validation/
COPY packages/game-engine/package.json ./packages/game-engine/
COPY packages/computer-ai/package.json ./packages/computer-ai/
COPY apps/server/package.json ./apps/server/
COPY database ./database

RUN npm install --workspaces --include-workspace-root=true

COPY packages/shared-types ./packages/shared-types
COPY packages/validation ./packages/validation
COPY packages/game-engine ./packages/game-engine
COPY packages/computer-ai ./packages/computer-ai
COPY apps/server ./apps/server

RUN npx prisma generate --schema=database/prisma/schema.prisma
RUN npm run build --workspace=@duel-arena/shared-types \
 && npm run build --workspace=@duel-arena/validation \
 && npm run build --workspace=@duel-arena/game-engine \
 && npm run build --workspace=@duel-arena/computer-ai \
 && npm run build --workspace=@duel-arena/server

ENV NODE_ENV=production
EXPOSE 4000

CMD ["sh", "-c", "npx prisma db push --schema=database/prisma/schema.prisma --skip-generate && ( [ \"$SEED_ON_BOOT\" = \"true\" ] && npx tsx database/seeds/seed.ts || true ) && node apps/server/dist/index.js"]
