#!/bin/sh
set -eu
cd "$(dirname "$0")"
origins=${1:?"the addresses of the web pages allowed to call the gateway, comma separated"}
if [ -e .env ]; then
    echo ".env exists: new passwords would not match the users already in the database" >&2
    exit 1
fi
umask 077
{
    echo "GATEWAY_ALLOWED_ORIGINS=$origins"
    for name in POSTGRES IDENTITY_DB CATALOG_DB MATCH_DB TOURNAMENT_DB STATS_DB; do
        echo "${name}_PASSWORD=$(openssl rand -hex 24)"
    done
    echo "IDENTITY_JWT_PRIVATE_KEY=$(openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 2> /dev/null | grep -v -- ----- | tr -d '\n')"
} > .env
