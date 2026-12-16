# Paperless-ngx stand-in for development and tests (requirement 163, ADR-050); not for production.
FROM node:26-alpine
WORKDIR /app
COPY server.mjs .
USER node
EXPOSE 8010
HEALTHCHECK --interval=5s --timeout=3s --retries=10 CMD wget -q -O /dev/null http://127.0.0.1:8010/health || exit 1
CMD ["node", "server.mjs"]
