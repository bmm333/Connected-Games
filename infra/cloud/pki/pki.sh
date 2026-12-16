#!/bin/sh
#certificates of the cloud broker and of hubs, signed by one authority of the platform.
#
# sh pki.sh ca once
# sh pki.sh broker <name> the broker for the name or ip addr the hub connect to 
# sh pki.sh hub <venueId> one hub its cert says which venue it is
#
set -eu

DIR=${PKI_DIR:-./pki-out}
mkdir -p "$DIR"
cd "$DIR"

DAYS=825

# authority signs a req , cert can be checked with ca.crt alone
sign(){
    name=$1
    extensions=$2
    openssl x509 -req -in "$name.csr" -CA ca.crt -CAkey ca.key -CAcreateserial -days "$DAYS" \
        -extfile "$extensions" -out "$name.crt" 2> /dev/null
    rm -f "$name.csr" "$extensions"
}

case "${1:-}" in
    ca)
        if [ -e ca.key ]; then
            echo "ca.key exists: a new authority would make every cert already given useless" >&2
            exit 1
        fi
        openssl req -x509 -newkey rsa:3072 -nodes -days 1825 -subj "/CN=Connected Games authority" \
            -addext "basicConstraints=critical,CA:TRUE" -addext "keyUsage=critical,keyCertSign,cRLSign" \
            -keyout ca.key -out ca.crt 2> /dev/null
        chmod 600 ca.key
        ;;
    broker)
    name=${2:?"the name or the IP address of the broker, as the hubs write it in CG_CLOUD_HOST"}
    #hub checks cert is for the addr it dialled.
    if echo "$name" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$'; then
            alternative="IP:$name"
        else
            alternative="DNS:$name"
        fi
        openssl req -newkey rsa:2048 -nodes -subj "/CN=$name" -keyout broker.key -out broker.csr 2> /dev/null
        # serverAuth: this certificate may only be used by a server.
        printf 'subjectAltName=%s\nextendedKeyUsage=serverAuth\n' "$alternative" > broker.ext
        sign broker broker.ext
        ;;
    hub)
        venue=${2:?"the venueId of the hub"}
    if ! echo "$venue" | grep -Eq '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'; then
            echo "not a venueId (a lowercase UUID): $venue" >&2
            exit 1
        fi
        openssl req -newkey rsa:2048 -nodes -subj "/CN=$venue" -keyout "hub-$venue.key" -out "hub-$venue.csr" 2> /dev/null
        # clientAuth: this certificate may only be used by a client, it cannot pretend to be the broker.
        printf 'extendedKeyUsage=clientAuth\n' > "hub-$venue.ext"
        sign "hub-$venue" "hub-$venue.ext"
        chmod 600 "hub-$venue.key"
        ;;
    *)
        echo "use: pki.sh ca | broker <name> | hub <venueId>" >&2
        exit 1
        ;;
esac
