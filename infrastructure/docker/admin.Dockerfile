FROM node:22-alpine AS builder
WORKDIR /app

ARG VITE_API_URL=http://localhost:4000/api
ENV VITE_API_URL=$VITE_API_URL
ENV NODE_ENV=production

COPY package.json tsconfig.base.json ./
COPY packages/shared-types/package.json ./packages/shared-types/
COPY packages/validation/package.json ./packages/validation/
COPY packages/ui/package.json ./packages/ui/
COPY apps/admin/package.json ./apps/admin/

RUN npm install --workspaces --include-workspace-root=true

COPY packages/shared-types ./packages/shared-types
COPY packages/validation ./packages/validation
COPY packages/ui ./packages/ui
COPY apps/admin ./apps/admin

RUN npm run build --workspace=@duel-arena/shared-types \
 && npm run build --workspace=@duel-arena/validation \
 && npm run build --workspace=@duel-arena/ui \
 && npm run build --workspace=@duel-arena/admin

FROM nginx:1.27-alpine
COPY infrastructure/docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/apps/admin/dist /usr/share/nginx/html
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
