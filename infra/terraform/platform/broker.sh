#!/bin/bash
set -euo pipefail

until dnf install -y docker; do sleep 5; done
systemctl enable --now docker

mkdir -p /opt/mosquitto/config /opt/mosquitto/certs /opt/mosquitto/data

cat > /opt/mosquitto/config/mosquitto.conf <<'CONF'
${mosquitto_conf}
CONF

cat > /opt/mosquitto/config/hubs.acl <<'ACL'
${hubs_acl}
ACL

for file in ca.crt broker.crt broker.key; do
  aws ssm get-parameter --region eu-central-1 --name "/connected-games/broker/$file" --with-decryption \
    --query Parameter.Value --output text > "/opt/mosquitto/certs/$file"
done

chown -R 1883:1883 /opt/mosquitto
chmod 600 /opt/mosquitto/certs/broker.key

until docker pull eclipse-mosquitto:2.0.22; do sleep 5; done
docker run -d --name broker --restart unless-stopped -p 1883:1883 -p 8883:8883 \
  -v /opt/mosquitto/config:/mosquitto/config:ro \
  -v /opt/mosquitto/certs:/mosquitto/certs:ro \
  -v /opt/mosquitto/data:/mosquitto/data \
  eclipse-mosquitto:2.0.22
