# My Open World

**Walk across nine fantasy realms in one shared world.** My Open World is a 2D pixel-art
multiplayer demo for desktop and web, built with TenIO and LibGDX. Explore connected zones,
discover lanterns, and meet other players. Stop and restart individual zone workers to see
how players reconnect and recover their saved positions.

## Demo

![My Open World running in a browser and on desktop alongside its Docker zone containers](docs/my-open-world-demo.png)

[Watch the My Open World demo on YouTube](https://youtu.be/ryV9NlVoxPs)

The screenshot shows two players in Elderheart, one on the web client and one on desktop.
Both clients show the same player colors and the nine-realm map. Docker Desktop shows the
gateway, web client and nine zone workers running together.

## TenIO projects

| Project | Description |
| --- | --- |
| [TenIO](https://github.com/congcoi123/tenio) | Multiplayer game server framework. |
| [TenIO Core](https://github.com/congcoi123/tenio-core) | Server networking and player sessions. |
| [TenIO Engine](https://github.com/congcoi123/tenio-engine) | World simulation and spatial indexing. |
| [TenIO Draw](https://github.com/tengames/tenio-draw) | Companion demo with real-time collaborative drawing on desktop and web. |

[Watch the TenIO Draw demo on YouTube](https://youtu.be/_4BLv9Fzpa4)

## Play

| Control | Action |
| --- | --- |
| WASD or arrow keys | Walk |
| E | Discover a lantern or wave to a nearby explorer |
| M | Toggle the world map |
| F or F11 | Fullscreen |

Every explorer has a stable color that appears on their sprite and minimap marker for all players.
A pale outer border identifies your marker. The map shows nine named,
color-coded (512 × 512) zones. Pale bands mark the handoff corridors. Walk and interact across a
border when both zones are online. A dimmed tile with **UNAVAILABLE** shows an unreachable worker.
The 1920 × 1080 layout uses a fixed aspect ratio with letterboxing on other displays.

## Start with Docker

From the repository root, use Docker Compose v2.

```sh
docker compose up --build -d
docker compose ps
```

Open [the web client](http://localhost:8080). Open a second tab with
`?profile=second` to play as a separate explorer. The browser uses its local profile to remember
its guest identity. For desktop, build with Java 21 and Maven.

```sh
./install-vendor.sh
mvn clean install
java -jar client-desktop/target/my-open-world-desktop.jar
```

Run the vendor script from a POSIX shell with `unzip`, such as Git Bash or WSL on Windows.
Run the same desktop command in a second terminal to join as another explorer. Each launch creates
its own guest and keeps that identity through automatic reconnects. To reuse a saved explorer across
launches, pass `127.0.0.1 8032 desktop-one` after the JAR. Use a distinct profile for each
simultaneously running instance.

## Demonstrate a zone outage

1. Open two players. Start both in Elderheart. Move one east into Sunspire and verify that the
   players can still see and wave to each other on either side of the border.
2. Run `docker compose stop zone-6`. The Sunspire tile should turn unavailable after the probe
   detects the outage. The explorer inside Sunspire loses its gameplay session, keeps its stored
   position and can still see the status map. Elderheart continues playing.
3. Run `docker compose start zone-6`. The gateway publishes a fresh lease. The Sunspire explorer
   automatically reconnects at the saved position. Core retains the logical player for its configured
   idle timeout. After that, the same guest capability can start a new session and reload durable state.
4. Run `docker compose down` when done. The H2 volume persists across normal Compose shutdowns.

| North | | |
| --- | --- | --- |
| zone-7 Frostgrove | zone-8 Starhollow | zone-9 Violetmoor |
| zone-4 Moonmere | zone-5 Elderheart | zone-6 Sunspire |
| zone-1 Mossfen | zone-2 Amberreach | zone-3 Emberfall |

## Architecture

- [TenIO Core](https://github.com/congcoi123/tenio-core) and Spring Boot starter **1.3.0** own TCP
  sessions for the Java SDK and WebSocket sessions for the browser.
- [TenIO Engine](https://github.com/congcoi123/tenio-engine) **1.1.0** executes movement in each worker.
  A worker runs a 20 Hz simulation clock and executes input on its writer. The gateway uses Engine's
  spatial index to provide nearby player snapshots and interactions across zone boundaries.
- `tenio-open-world` allocates zone leases and records checkpoint and handoff transactions. H2
  runs in the gateway process, so the zone workers never open its file directly.
- [LibGDX](https://libgdx.com/) **1.14.2** shares rendering and controls between LWJGL3 desktop and
  TeaVM web. The desktop uses SDK Zero and the browser uses WebSocket MessagePack.
- The gateway's JDBC URL, username and password are configurable through `WORLD_JDBC_URL`,
  `WORLD_DB_USER` and `WORLD_DB_PASSWORD`. See [MySQL configuration](#mysql-configuration).

This is a local demonstration. The gateway is a single point of failure, workers process movement commands on fixed ticks,
and checkpointing accepted movement favors repeatable recovery over throughput. The topology represents
nine zones in one world. Cross-region latency and production authentication are outside this demo.

## MySQL configuration

Create an empty MySQL 8.4 database and an application database user. The profile includes Connector/J
and selects a MySQL schema when the JDBC URL starts with `jdbc:mysql:`. The vendor setup package uses
a portable capacity ratio expression for both databases.

```sh
mvn -Pmysql -pl server -am package
WORLD_JDBC_URL='jdbc:mysql://127.0.0.1:3306/my_open_world' \
WORLD_DB_USER='world_app' WORLD_DB_PASSWORD='your-password' \
java -jar server/target/my-open-world-server.jar
```

With Compose, set the three database variables on the gateway service and run
`SERVER_PROFILE=mysql docker compose up --build -d gateway`. Use a database address reachable from the gateway container.
MySQL data starts in the selected database. Moving existing H2 data requires a separate migration.
The acceptance run below uses H2.

## Verify locally

Build the reactor with `mvn clean install`, then run `python3 scripts/smoke.py`. The test uses an
isolated H2 file, the real Core gateway, nine worker JVMs and independent Java SDK sessions. It checks
lantern discovery, boundary crossing, interaction across the border, status after shutdown, isolation
of the unaffected zone, and reconnection with the previous position and lantern state.

To build and serve the browser without Docker, run from the project root.

```sh
mvn -pl client-web compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
  -Dexec.mainClass=com.tenio.myworld.web.WebBuildTool
python3 -m http.server 8080 --directory client-web/target/webapp/webapp
```

The packaged server accepts `worker PORT INDEX` for direct JVM testing. Set
`WORLD_WORKERS=local` on the gateway when workers listen on local ports 8101 through 8109.
The browser's MessagePack adapter uses the SDK's map representation and a bounded flat-map codec
because the general SDK codec reaches a JVM-only API in TeaVM.

> Happy Coding
