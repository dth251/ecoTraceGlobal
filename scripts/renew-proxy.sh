#!/bin/sh
# Certbot deploy hook. Invoke with an absolute checkout path.
set -eu
cd "${1:?Expected absolute EcoTrace deployment directory}"
compose() {
    docker compose --env-file .env.production -f docker-compose.prod.yml "$@"
}
compose exec -T proxy nginx -t
compose exec -T proxy nginx -s reload
