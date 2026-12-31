# 1. aşama: derleme
FROM node:20 AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --fetch-retries=5 --fetch-retry-mintimeout=2000 --fetch-retry-maxtimeout=30000
COPY . .
# Vite değişkenleri derleme anında gömülür. /api: nginx üzerinden aynı origin.
ARG VITE_API_BASE_URL=/api
ARG VITE_FORMSPREE_FORM_ID=
ARG VITE_CONTACT_EMAIL=
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL \
    VITE_FORMSPREE_FORM_ID=$VITE_FORMSPREE_FORM_ID \
    VITE_CONTACT_EMAIL=$VITE_CONTACT_EMAIL
RUN npm run build

# 2. aşama: sunum
FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
# Deploy edilen commit: imaj etiketi ve http://<adres>/version.json
ARG APP_VERSION=bilinmiyor
LABEL org.opencontainers.image.revision=$APP_VERSION
RUN printf '{"commit":"%s"}' "$APP_VERSION" > /usr/share/nginx/html/version.json
EXPOSE 80
