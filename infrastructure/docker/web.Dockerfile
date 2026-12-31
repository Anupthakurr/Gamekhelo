FROM node:22-alpine AS builder
WORKDIR /app

ARG VITE_API_URL=http://localhost:4000/api
ARG VITE_SOCKET_URL=http://localhost:4000
ARG VITE_GOOGLE_CLIENT_ID=
ENV VITE_API_URL=$VITE_API_URL
ENV VITE_SOCKET_URL=$VITE_SOCKET_URL
ENV VITE_GOOGLE_CLIENT_ID=$VITE_GOOGLE_CLIENT_ID
ENV NODE_ENV=production

COPY package.json tsconfig.base.json ./
COPY packages/shared-types/package.json ./packages/shared-types/
COPY packages/validation/package.json ./packages/validation/
COPY packages/game-engine/package.json ./packages/game-engine/
COPY packages/computer-ai/package.json ./packages/computer-ai/
COPY packages/ui/package.json ./packages/ui/
COPY apps/web/package.json ./apps/web/

RUN npm install --workspaces --include-workspace-root=true

COPY packages/shared-types ./packages/shared-types
COPY packages/validation ./packages/validation
COPY packages/game-engine ./packages/game-engine
COPY packages/computer-ai ./packages/computer-ai
COPY packages/ui ./packages/ui
COPY apps/web ./apps/web

RUN npm run build --workspace=@duel-arena/shared-types \
 && npm run build --workspace=@duel-arena/validation \
 && npm run build --workspace=@duel-arena/game-engine \
 && npm run build --workspace=@duel-arena/computer-ai \
 && npm run build --workspace=@duel-arena/ui \
 && npm run build --workspace=@duel-arena/web

FROM nginx:1.27-alpine
COPY infrastructure/docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/apps/web/dist /usr/share/nginx/html
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
