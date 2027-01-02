#!/usr/bin/env bash
set -euo pipefail

DOMAIN=${1:?"use: seed.sh <domain of the player site> [live]"}
API="https://api.$DOMAIN"
HERE=$(cd "$(dirname "$0")" && pwd)
PKI="$HERE/pki/pki-out"

ORG=a0000000-0000-4000-8000-000000000001
VENUE=b0000000-0000-4000-8000-000000000001
VENUE2=b0000000-0000-4000-8000-000000000003
FOOSBALL=c0000000-0000-4000-8000-000000000001
TABLE1=d0000000-0000-4000-8000-000000000001
TABLE2=d0000000-0000-4000-8000-000000000002
TABLE3=d0000000-0000-4000-8000-000000000003
TABLE6=d0000000-0000-4000-8000-000000000006

declare -A NAME=(
  [f0000000-0000-4000-8000-000000000001]="Gestore Belvedere"
  [f0000000-0000-4000-8000-000000000002]="Giulia Ferri"
  [f0000000-0000-4000-8000-000000000011]="Marco Rossi"
  [f0000000-0000-4000-8000-000000000012]="Luca Bianchi"
  [f0000000-0000-4000-8000-000000000013]="Sara Conti"
  [f0000000-0000-4000-8000-000000000014]="Paolo Greco"
  [f0000000-0000-4000-8000-000000000015]="Elena Romano"
  [f0000000-0000-4000-8000-000000000016]="Davide Costa"
)
P() { printf 'f0000000-0000-4000-8000-0000000000%02d' "$1"; }
K() { printf '5eed%04d-0000-4000-8000-%012d' "$1" "$2"; }

for bar in "$VENUE" "$VENUE2"; do
  [ -e "$PKI/hub-$bar.crt" ] || (cd "$HERE/pki" && sh pki.sh hub "$bar")
done

at() { date -u -d "@$1" +%Y-%m-%dT%H:%M:%SZ; }

event() {
  local match=$1 table=$2 seq=$3 type=$4 time=$5 payload=$6 venue=${7:-$VENUE}
  jq -cn --arg id "$(printf '%s-0000-4000-8000-%012d' "${match:0:8}" "$seq")" --arg tenant "$ORG" \
    --arg venue "$venue" --arg table "$table" --arg match "$match" --argjson seq "$seq" --arg type "$type" \
    --arg at "$(at "$time")" --argjson payload "$payload" \
    '{eventId: $id, tenantId: $tenant, venueId: $venue, tableId: $table, matchId: $match, seq: $seq,
      type: $type, occurredAt: $at, source: "EMULATED", payload: $payload}'
}

send() {
  local venue=${3:-$VENUE}
  docker run --rm -i -v "$PKI:/pki:ro" eclipse-mosquitto:2.0.22 mosquitto_pub -h "mqtt.$DOMAIN" -p 8883 \
    --cafile /pki/ca.crt --cert "/pki/hub-$venue.crt" --key "/pki/hub-$venue.key" -q 1 \
    -t "venues/$venue/tables/$1/matches/$2/events" -l
}

started() {
  jq -cn --arg game "$FOOSBALL" --arg red "$1" --arg redName "${NAME[$1]}" --arg blue "$2" --arg blueName "${NAME[$2]}" \
    --arg bracket "${3:-}" \
    '{gameTypeId: $game, mode: "INDIVIDUAL", pointsToWin: 10, sides: [
       {side: "RED", participantId: $red, displayName: $redName},
       {side: "BLUE", participantId: $blue, displayName: $blueName}]}
     + (if $bracket == "" then {} else {tournamentMatchId: $bracket} end)'
}

live() {
  local match seq=1 red=0 blue=0 side
  match=$(cat /proc/sys/kernel/random/uuid)
  event "$match" "$TABLE2" $seq MatchStarted "$(date +%s)" "$(started "$(P 1)" "$(P 13)")" | send "$TABLE2" "$match"
  echo "match started on table 2: ${NAME[$(P 1)]} - ${NAME[$(P 13)]}"
  while [ $red -lt 10 ] && [ $blue -lt 10 ]; do
    sleep 4
    if [ $((RANDOM % 3)) -eq 0 ]; then side=BLUE; blue=$((blue + 1)); else side=RED; red=$((red + 1)); fi
    seq=$((seq + 1))
    event "$match" "$TABLE2" $seq GoalScored "$(date +%s)" "{\"side\":\"$side\"}" | send "$TABLE2" "$match"
    echo "goal $side: $red - $blue"
  done
  seq=$((seq + 1))
  event "$match" "$TABLE2" $seq MatchEnded "$(date +%s)" "$(jq -cn --argjson r $red --argjson b $blue \
    '{reason: "SCORE_REACHED", finalScore: [{side: "RED", score: $r}, {side: "BLUE", score: $b}],
      winnerSide: (if $r > $b then "RED" else "BLUE" end)}')" | send "$TABLE2" "$match"
  echo "match ended: $red - $blue"
}

play() {
  local n=$1 table=$2 red=$3 blue=$4 redScore=$5 blueScore=$6 minutesAgo=$7 venue=${8:-$VENUE} bracket=${9:-}
  local match time seq=1 r=0 b=0 i winner=""
  match=$(printf '9e0000%02d-0000-4000-8000-000000000000' "$n")
  time=$(( $(date +%s) - minutesAgo * 60 ))
  {
    event "$match" "$table" $seq MatchStarted $time "$(started "$red" "$blue" "$bracket")" "$venue"
    [ "$redScore" -ge 10 ] && winner=RED
    [ "$blueScore" -ge 10 ] && winner=BLUE
    local reds=$redScore blues=$blueScore
    [ "$winner" = RED ] && reds=$((reds - 1))
    [ "$winner" = BLUE ] && blues=$((blues - 1))
    for ((i = 0; i < 10; i++)); do
      if [ $i -lt $reds ]; then seq=$((seq + 1)); time=$((time + 47)); event "$match" "$table" $seq GoalScored $time '{"side":"RED"}' "$venue"; fi
      if [ $i -lt $blues ]; then seq=$((seq + 1)); time=$((time + 53)); event "$match" "$table" $seq GoalScored $time '{"side":"BLUE"}' "$venue"; fi
    done
    if [ -n "$winner" ]; then
      seq=$((seq + 1)); time=$((time + 41)); event "$match" "$table" $seq GoalScored $time "{\"side\":\"$winner\"}" "$venue"
      seq=$((seq + 1)); time=$((time + 5))
      event "$match" "$table" $seq MatchEnded $time "$(jq -cn --arg w "$winner" --argjson r "$redScore" --argjson b "$blueScore" \
        '{reason: "SCORE_REACHED", finalScore: [{side: "RED", score: $r}, {side: "BLUE", score: $b}], winnerSide: $w}')" "$venue"
    fi
  } | send "$table" "$match" "$venue"
  echo "match $n: ${NAME[$red]} $redScore - $blueScore ${NAME[$blue]}"
}

if [ "${2:-}" = live ]; then
  live
  exit
fi

play 1 $TABLE1 "$(P 1)" "$(P 2)" 10 7 2900
play 2 $TABLE1 "$(P 2)" "$(P 11)" 10 8 2800
play 3 $TABLE3 "$(P 13)" "$(P 1)" 6 10 1500
play 4 $TABLE3 "$(P 12)" "$(P 14)" 10 4 1400
play 5 $TABLE1 "$(P 15)" "$(P 2)" 9 10 300
play 6 $TABLE3 "$(P 16)" "$(P 11)" 10 9 200
play 7 $TABLE1 "$(P 1)" "$(P 16)" 10 5 120
play 8 $TABLE3 "$(P 2)" "$(P 13)" 10 6 90
play 9 $TABLE2 "$(P 1)" "$(P 13)" 5 4 4

PASSWORD=$(terraform -chdir="$HERE/../terraform/bootstrap" output -raw demo_password)
TOKEN=$(curl -sf -X POST "$API/api/identity/sessions" -H 'Content-Type: application/json' \
  -d "$(jq -cn --arg p "$PASSWORD" '{email: "gestore@belvedere.example", password: $p}')" | jq -r .accessToken)

call() {
  local method=$1 path=$2 body=${3:-} key=${4:-}
  curl -sf -X "$method" "$API/api/tournament$path" -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' ${key:+-H "Idempotency-Key: $key"} ${body:+-d "$body"}
}

player() {
  jq -cn --arg a "$1" --arg an "${NAME[$1]}" '{displayName: $an, members: [{playerId: $a, displayName: $an}]}'
}

tournament() {
  local key=$1 name=$2 format=$3 venues=${4:-"[\"$VENUE\"]"}
  call POST /tournaments "$(jq -cn --arg org "$ORG" --argjson venues "$venues" --arg game "$FOOSBALL" --arg name "$name" \
    --argjson format "$format" '{organizationId: $org, venueIds: $venues, gameTypeId: $game, name: $name,
      format: $format, minParticipants: 3, maxParticipants: 8}')" "$key" | jq -r .id
}

on_table() {
  local id=$1 match=$2 venue=$3 table=$4
  call PUT "/tournaments/$id/matches/$match/table" \
    "$(jq -cn --arg venue "$venue" --arg table "$table" '{venueId: $venue, tableId: $table}')" > /dev/null
}

played() {
  local id=$1 match=$2 tries=0
  until [ "$(call GET "/tournaments/$id/matches/$match" | jq -r .status)" = COMPLETED ]; do
    tries=$((tries + 1))
    [ "$tries" -lt 30 ] || { echo "the result of $match did not arrive" >&2; return 1; }
    sleep 2
  done
}

register() {
  local id=$1 key=$2
  shift 2
  call POST "/tournaments/$id/registrations" "$(player "$1")" "$key" > /dev/null
}

results() {
  local id=$1 limit=$2 done=0 match
  while [ "$done" -lt "$limit" ]; do
    match=$(call GET "/tournaments/$id/matches" | jq -r '[.[] | select(.status == "READY")][0].id // empty')
    [ -n "$match" ] || break
    call PUT "/tournaments/$id/matches/$match/result" \
      "$(jq -cn --argjson n "$done" 'if $n % 2 == 0 then {winnerSide: "RED", redScore: 10, blueScore: (4 + $n)} else {winnerSide: "BLUE", redScore: (5 + $n), blueScore: 10} end')" > /dev/null
    done=$((done + 1))
  done
}

cup=$(tournament "$(K 1 0)" "Coppa di Natale" '{"type":"SINGLE_ELIMINATION"}')
call POST "/tournaments/$cup/publish" > /dev/null
register "$cup" "$(K 1 1)" "$(P 1)"
register "$cup" "$(K 1 2)" "$(P 2)"
register "$cup" "$(K 1 3)" "$(P 13)"
register "$cup" "$(K 1 4)" "$(P 15)"
call POST "/tournaments/$cup/start" > /dev/null
results "$cup" 10
echo "tournament Coppa di Natale: $(call GET "/tournaments/$cup" | jq -r .status)"

league=$(tournament "$(K 2 0)" "Campionato d'inverno" '{"type":"ROUND_ROBIN"}')
call POST "/tournaments/$league/publish" > /dev/null
register "$league" "$(K 2 1)" "$(P 1)"
register "$league" "$(K 2 2)" "$(P 2)"
register "$league" "$(K 2 3)" "$(P 13)"
register "$league" "$(K 2 4)" "$(P 15)"
call POST "/tournaments/$league/start" > /dev/null
results "$league" 3
echo "tournament Campionato d'inverno: $(call GET "/tournaments/$league" | jq -r .status)"

open=$(tournament "$(K 3 0)" "Torneo di Capodanno" '{"type":"SINGLE_ELIMINATION"}')
call POST "/tournaments/$open/publish" > /dev/null
register "$open" "$(K 3 1)" "$(P 1)"
register "$open" "$(K 3 2)" "$(P 2)"
echo "tournament Torneo di Capodanno: $(call GET "/tournaments/$open" | jq -r .status)"

bars=$(tournament "$(K 4 0)" "Coppa dei due bar" '{"type":"SINGLE_ELIMINATION"}' "[\"$VENUE\",\"$VENUE2\"]")
call POST "/tournaments/$bars/publish" > /dev/null
register "$bars" "$(K 4 1)" "$(P 11)"
register "$bars" "$(K 4 2)" "$(P 12)"
register "$bars" "$(K 4 3)" "$(P 14)"
register "$bars" "$(K 4 4)" "$(P 16)"
call POST "/tournaments/$bars/start" > /dev/null
ready=$(call GET "/tournaments/$bars/matches?status=READY")
first=$(jq -r '.[0].id' <<< "$ready")
second=$(jq -r '.[1].id' <<< "$ready")
on_table "$bars" "$first" "$VENUE" "$TABLE1"
on_table "$bars" "$second" "$VENUE2" "$TABLE6"
play 21 "$TABLE1" "$(jq -r '.[0].sides[0].participantId' <<< "$ready")" "$(jq -r '.[0].sides[1].participantId' <<< "$ready")" \
  10 6 30 "$VENUE" "$first"
play 22 "$TABLE6" "$(jq -r '.[1].sides[0].participantId' <<< "$ready")" "$(jq -r '.[1].sides[1].participantId' <<< "$ready")" \
  8 10 25 "$VENUE2" "$second"
played "$bars" "$first"
played "$bars" "$second"
echo "tournament Coppa dei due bar: $(call GET "/tournaments/$bars/matches" | jq -r '[.[] | select(.status == "COMPLETED")] | length') matches played, one at each bar"
