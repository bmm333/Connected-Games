# Connected Games Web

Applicazione React + TypeScript + Vite con superfici Player, Kiosk e Console.
L’accesso a Catalog, Match, Stats, Tournament e MQTT è configurato da un unico
factory in `src/shared/communication`; le viste usano interfacce e non importano
i mock.

## Avvio in modalità mock

In sviluppo la modalità mock è attiva per default (`VITE_USE_MOCKS=true`) e usa fixture
locali per Catalog e Match, adapter Stats e Tournament con dati inizialmente vuoti
(le modifiche Tournament restano in memoria), uno stream SSE simulato e un
publisher MQTT in memoria. Identity e autenticazione restano servizi reali. Per
renderla esplicita, crea `web/.env.local` partendo da `.env.example`:

```dotenv
VITE_USE_MOCKS=true
```

Avvia la superficie richiesta:

```sh
npm run dev:player
npm run dev:kiosk
npm run dev:console
```

La fixture demo del catalogo contiene il codice `DEMO01` e il tavolo
`018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13`. Per visualizzarne il punteggio live:

```text
http://localhost:5174/#/live?tableId=018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13
```

## Avvio in modalità reale

Imposta gli URL nel file `.env.local` (non inserire credenziali o segreti nelle
variabili `VITE_*`: sono incluse nel bundle client):

```dotenv
VITE_USE_MOCKS=false
VITE_API_BASE_URL=https://api.example.test
VITE_SSE_URL=https://api.example.test
VITE_MQTT_URL=wss://broker.example.test/mqtt
```

In produzione, se `VITE_USE_MOCKS` non è impostata vengono usati i servizi reali;
impostarla esplicitamente a `true` interrompe la configurazione invece di
distribuire accidentalmente i mock.

### Servizi locali del repository

Per lo sviluppo locale, Vite può inoltrare le richieste API direttamente ai
servizi Spring sia nel dev server sia nel production preview, evitando il gateway:

```dotenv
VITE_USE_MOCKS=false
VITE_API_BASE_URL=
VITE_SSE_URL=
VITE_MQTT_URL=ws://127.0.0.1:9001
CATALOG_PROXY_TARGET=http://127.0.0.1:8102
MATCH_PROXY_TARGET=http://127.0.0.1:8103
IDENTITY_PROXY_TARGET=http://127.0.0.1:8101
STATS_PROXY_TARGET=http://127.0.0.1:8105
TOURNAMENT_PROXY_TARGET=http://127.0.0.1:8104
```

Le variabili `*_PROXY_TARGET` sono lette solo dalla configurazione server-side
di Vite; non vengono esposte al bundle. Se non hai ancora un `.env` nella root
del repository, crealo da `.env.example` e imposta `POSTGRES_HOST_PORT` su una
porta libera. Avvia database e broker dal root:

```powershell
Copy-Item .env.example .env
docker compose up -d
```

Avvia i servizi Spring dalla directory `services/` (un terminale per processo):

```powershell
.\gradlew.bat :catalog:bootRun --args="--spring.profiles.active=local"
```

```powershell
.\gradlew.bat :match:bootRun
```

```powershell
.\gradlew.bat :identity:bootRun
```

```powershell
.\gradlew.bat :stats:bootRun
```

```powershell
.\gradlew.bat :tournament:bootRun
```

Il profilo `local` del Catalog carica i dati demo persistiti nel database. Questo
è un backend reale, ma i record sono dati dimostrativi, non dati di produzione.
Il servizio Match non pre-semina partite attive.

Il Kiosk apre il pairing Identity su `/#/` e, dopo l’associazione, passa ad
`/#/attract`; da lì sono disponibili `/queue` e `/leaderboard`. `/queue`
segnala esplicitamente che il backend non espone ancora API per la coda. Il board live è
raggiungibile con `/#/live?tableId=…`: carica lo snapshot corrente via REST e,
se esiste una partita, riceve gli eventi MQTT sul topic definito da AsyncAPI.
In modalità reale il broker WebSocket deve essere raggiungibile e
`VITE_MQTT_URL` configurato. La shell Kiosk mostra lo stato della rete; il board
mostra separatamente la connessione MQTT e mantiene visibile l’ultimo snapshot
durante una disconnessione. Le route `/final` e `/offline` condividono la vista
board: la conclusione deriva dallo stato della partita, mentre offline/reconnect
deriva dalle connessioni browser e MQTT.

- `VITE_API_BASE_URL`: origine/prefisso REST per Catalog, Match, Stats e
  Tournament; vuoto usa l’origine della pagina. I path dei servizi derivano
  dai contratti.
- `VITE_SSE_URL`: origine/prefisso del servizio Match SSE; se omesso si usa
  `VITE_API_BASE_URL`. Il client compone `/api/match/tables/{tableId}/live`.
- `VITE_IDENTITY_API_URL`: origine/prefisso Identity; il default è
  `/api/identity`, come nel contratto OpenAPI.
- `VITE_MQTT_URL`: URL WebSocket del broker, necessario per il board Kiosk live
  e per il simulatore Console in modalità reale.
- `VITE_USE_MOCKS`: `true` seleziona gli adattatori locali; `false` seleziona i
  client REST, SSE e MQTT. In sviluppo il valore predefinito è `true`; in
  produzione è `false` e `true` è rifiutato. Valori diversi generano un errore
  di configurazione.
- `CATALOG_PROXY_TARGET`, `MATCH_PROXY_TARGET`, `IDENTITY_PROXY_TARGET`,
  `STATS_PROXY_TARGET` e `TOURNAMENT_PROXY_TARGET`:
  target opzionali per il dev server Vite quando si eseguono i servizi Spring
  locali senza gateway. Tournament usa il prefisso `/api/tournament` e il
  servizio locale ascolta sulla porta `8104`.

Player e Console usano i GET disponibili di Catalog, Match, Stats e Tournament;
la Console consulta tornei, iscrizioni, partite e classifiche e supporta i comandi
Tournament esposti dal backend: creazione e modifica bozze, pubblicazione,
avvio/annullamento, iscrizioni, seed/ritiro e risultato manuale. Questi comandi
richiedono il permesso Console `tournaments:write`, assegnato ai ruoli venue manager
(con ulteriore autorizzazione per organizzazione verificata dal backend); la voce
Tornei compare nella navigazione solo per le sessioni con tale permesso.
L'iscrizione manuale invia i dati dei membri richiesti dal tipo di partecipante.
Il Profilo Player
usa `users/me` per le sessioni utente e `sessions/current` per uscire. Tournament
supporta la creazione di tornei a eliminazione singola e Round Robin (da una o
due partite per ogni coppia); il Round Robin è limitato a 32 partecipanti. Swiss
è descritto dal contratto ma non è ancora supportato dal controller corrente.

La Console espone `/game-types` e `/venues` per consultare i tipi di gioco e i
locali (inclusi i dettagli del locale), e `/users/me` per il profilo dell’utente
Console autenticato. L’accesso alle prime due route richiede `tables:read`, quello
al profilo richiede `overview:view`. Catalog è read-only e Identity non offre un
endpoint per elencare o amministrare altri utenti: non sono disponibili operazioni
CRUD sui game types/locali né una directory utenti amministrativa.

Le letture REST Catalog, Match e Stats hanno timeout e un retry limitato per
errori di rete, HTTP 5xx e 429. Gli endpoint protetti usano il fetch autenticato
della rispettiva sessione; in caso di 401 tentano il refresh con rotazione del
refresh token e ritentano la richiesta.
Le richieste di posto a un tavolo (ADR026) non hanno retry automatico: una seconda
richiesta sarebbe rifiutata con `ALREADY_SEATED`.
La risoluzione del codice QR Catalog resta pubblica come da contratto. Le sessioni
vengono persistite; i dati Stats Player usano `user.playerId` o `guest.playerId`,
mai l'ID della sessione. Il Player crea
una sessione guest Identity con nickname; il pairing previsto da Identity è usato
solo dal Kiosk. Gli stream Match Player/Console usano `fetch` con `Authorization`
e riconnessione applicativa; il board Kiosk usa MQTT over WebSocket per i match
attivi dopo aver caricato lo snapshot REST. Stats implementa leaderboard,
riepilogo partecipante, partite del partecipante, risultato partita e riepilogo
venue. MQTT usa QoS/topic definiti dai contratti e segnala errori di connessione.
Payload non validi vengono scartati e registrati in console.

La panoramica, i tavoli, le partite live e le statistiche Console derivano ora
da Catalog, Match e Stats, senza chiamare `/api/console/*`. Il backend non espone
ancora API per inventario/stato/comandi dispositivi né per pubblicare contenuti
sugli schermi; la Console segnala questi limiti. La generazione dei codici di
pairing Kiosk è invece collegata a Identity.

## Test e build

```sh
npm test
npm run lint
npm run build
npm run build:surfaces
```

## Limiti noti

- I mock configurabili coprono Catalog, Match REST/SSE/MQTT display, Stats,
  Tournament e il publisher MQTT. Identity/autenticazione restano reali, quindi
  `VITE_USE_MOCKS=true` non rende i flussi autenticati completamente offline.
- La schermata Player `/match/:id` conserva il suo punteggio locale: il route
  fornisce un `id` non qualificato e l’API Match è read-only. Non viene trattato
  come `tableId` né usato per pubblicare comandi non previsti dai contratti.
- `VITE_SSE_URL` è un’origine/prefisso, non un URL completo con `tableId`; il
  board Kiosk riceve invece gli eventi via MQTT/WebSocket.
- Il broker MQTT deve essere accessibile dal browser via WebSocket. Non vengono
  configurate credenziali client nel frontend; l’autenticazione basata su
  certificati per hub/cloud va gestita da un client/broker adatto e non è
  implementata qui.
- SSE usa uno stream `fetch` autenticabile; la riconnessione applicativa per i
  consumer SSE è a intervallo fisso e non offre backoff configurabile.
