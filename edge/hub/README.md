# Hub Statistics screen

`edge_hub_statistics` is a full-screen ANSI terminal view. It reads venue totals
from the Stats REST API and displays the MQTT broker connection state separately.
It does not subscribe to a statistics topic: the current AsyncAPI contract has no
Stats snapshot/history channel.

The code follows Clean Architecture: `domain/` holds statistics models,
`application/` holds use-case ports and services, `adapters/in/` renders the
screen, `adapters/out/` implements Stats HTTP and MQTT connectivity, and `main.cpp`
composes the adapters.

Build and test from `edge/` with the repository's CMake preset:

```sh
export VCPKG_ROOT="/path/to/vcpkg"
cmake --preset dev -DVCPKG_INSTALLED_DIR=/tmp/connected-games-vcpkg-installed
cmake --build --preset dev
ctest --preset dev
```

The explicit installed directory avoids a vcpkg/OpenSSL path parsing failure when
the repository checkout path contains spaces. The executable is written to
`build/dev/hub/edge_hub_statistics`.

The venue summary is configured with environment variables:

```sh
export CG_VENUE_ID="<venue UUID>"
export CG_STATS_TOKEN="<bearer token>"
export CG_STATS_BASE_URL="http://127.0.0.1:8105/api/stats"
export CG_MQTT_URL="tcp://127.0.0.1:1883"
export CG_MQTT_CLIENT_ID="<unique hub client id>"
./build/dev/hub/edge_hub_statistics
```

`CG_STATS_BASE_URL` defaults to the local Stats service URL; `CG_MQTT_URL`
defaults to the local Mosquitto broker. `CG_MQTT_CLIENT_ID` must be unique per
Hub. Do not put credentials in the source or commit them.

Venue-level match history is not available in the current Stats REST contract,
and MQTT has no historical snapshot. The screen keeps this limitation visible
instead of treating future-only events as past history. Device token provisioning,
Catalog name resolution, and a graphical display toolkit also remain to be
defined before deploying this executable as a production Hub UI.
