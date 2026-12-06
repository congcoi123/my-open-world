package com.tenio.myworld.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.tenio.client.data.DataMap;
import com.tenio.myworld.client.net.NetworkTransport;
import com.tenio.myworld.client.net.TransportListener;
import com.tenio.myworld.shared.Protocol;
import com.tenio.myworld.shared.WorldLayout;

import java.util.UUID;

/** Shared pixel-art explorer and status map for desktop and web. */
public final class WorldGame extends ApplicationAdapter {

    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1080;
    private static final float SCALE = 4;
    private static final float STEP_SECONDS = 0.065f;
    private static final float RETRY_SECONDS = 2f;
    private static final int TILE = 16;
    private static final Color PAPER = Color.valueOf("fae9b9");
    private static final Color MINT = Color.valueOf("e8ff7c");
    private static final Peer[] NO_PEERS = new Peer[0];
    private final NetworkTransport gameplay;
    private final NetworkTransport map;
    private final String host;
    private final int port;
    private final String identity;
    private final String mapKey = UUID.randomUUID().toString();
    private FitViewport viewport;
    private SpriteBatch batch;
    private BitmapFont font;
    private Texture pixel;
    private boolean mapOpen = true;
    private boolean online;
    private boolean hasPosition;
    private boolean mapReady;
    private boolean action;
    private float x = WorldLayout.SPAWN;
    private float y = WorldLayout.SPAWN;
    private float cameraX = x;
    private float cameraY = y;
    private float inputTimer;
    private float mapTimer;
    private float retryTimer;
    private float mapRetry;
    private float silence;
    private float noteTimer;
    private int mask;
    private int lights;
    private String note = "Connecting to Elderheart";
    private final Color playerColor = new Color(PAPER);
    private Peer[] peers = NO_PEERS;

    /**
     * Creates a shared game with separate gameplay and status connections.
     * @param gameplay primary platform transport
     * @param map independent minimap platform transport
     * @param host gateway host
     * @param port gateway port on this platform
     * @param identity persistent guest capability
     */
    public WorldGame(NetworkTransport gameplay, NetworkTransport map, String host, int port, String identity) {
        this.gameplay = gameplay;
        this.map = map;
        this.host = host;
        this.port = port;
        this.identity = identity;
    }

    @Override
    public void create() {
        viewport = new FitViewport(WIDTH, HEIGHT);
        batch = new SpriteBatch();
        font = new BitmapFont();
        var image = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        image.setColor(Color.WHITE);
        image.fill();
        pixel = new Texture(image);
        image.dispose();
    }

    @Override
    public void resize(int width, int height) {
        viewport.update(width, height, true);
    }

    @Override
    public void render() {
        float delta = Math.min(0.1f, Gdx.graphics.getDeltaTime());
        gameplay.update(64);
        map.update(32);
        controls(delta);
        cameraX += (x - cameraX) * Math.min(1, delta * 16);
        cameraY += (y - cameraY) * Math.min(1, delta * 16);
        Gdx.gl.glClearColor(0.025f, 0.033f, 0.05f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        viewport.apply();
        batch.setProjectionMatrix(viewport.getCamera().combined);
        batch.begin();
        drawWorld();
        drawHud();
        batch.end();
    }

    private void controls(float delta) {
        if (Gdx.input.isKeyJustPressed(Input.Keys.M)) {
            mapOpen = !mapOpen;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F11) || Gdx.input.isKeyJustPressed(Input.Keys.F)) {
            if (Gdx.graphics.isFullscreen()) {
                Gdx.graphics.setWindowedMode(1280, 720);
            } else {
                Gdx.graphics.setFullscreenMode(Gdx.graphics.getDisplayMode());
            }
        }
        retryTimer -= delta;
        mapRetry -= delta;
        noteTimer -= delta;
        silence += delta;
        if (online && silence > 4f) {
            online = false;
            peers = NO_PEERS;
            note = "Reconnecting to your zone";
        }
        if (!mapReady && mapRetry <= 0) {
            mapRetry = RETRY_SECONDS;
            map.connect(host, port, listener(map, mapKey, true));
        }
        if (!online && retryTimer <= 0
                && (!hasPosition || available(WorldLayout.zone(x, y)))) {
            retryTimer = RETRY_SECONDS;
            gameplay.connect(host, port, listener(gameplay, identity, false));
        }
        mapTimer += delta;
        if (mapTimer >= 0.7f && mapReady) {
            mapTimer = 0;
            if (!map.sendReliable(new DataMap().putByte("op", Protocol.MAP))) {
                mapReady = false;
            }
        }
        action |= Gdx.input.isKeyJustPressed(Input.Keys.E);
        inputTimer += delta;
        if (inputTimer >= STEP_SECONDS && (online || retryTimer > RETRY_SECONDS - 0.8f)) {
            inputTimer = 0;
            int dx = (pressed(Input.Keys.D, Input.Keys.RIGHT) ? 1 : 0)
                    - (pressed(Input.Keys.A, Input.Keys.LEFT) ? 1 : 0);
            int dy = (pressed(Input.Keys.W, Input.Keys.UP) ? 1 : 0)
                    - (pressed(Input.Keys.S, Input.Keys.DOWN) ? 1 : 0);
            if (gameplay.sendReliable(new DataMap().putByte("op", Protocol.INPUT).putInteger("dx", dx)
                    .putInteger("dy", dy).putBoolean("act", action))) {
                action = false;
            }
        }
    }

    private TransportListener listener(NetworkTransport transport, String key, boolean statusFeed) {
        return new TransportListener() {
            @Override
            public void onConnected() {
                transport.sendReliable(new DataMap().putByte("op", Protocol.LOGIN).putString("key", key));
                if (statusFeed) {
                    mapReady = true;
                } else {
                    retryTimer = RETRY_SECONDS;
                }
            }

            @Override
            public void onMessage(DataMap message, boolean fromUdp) {
                mask = message.getInteger("mask");
                if (!statusFeed) {
                    silence = 0;
                    online = message.getBoolean("ready");
                    if (message.getFloat("x") >= 0) {
                        x = message.getFloat("x");
                        y = message.getFloat("y");
                        if (!hasPosition) {
                            cameraX = x;
                            cameraY = y;
                        }
                        hasPosition = true;
                    }
                    int color = message.getInteger("color");
                    if (color > 0) {
                        setRgb(playerColor, color);
                    }
                    lights = message.getInteger("lights");
                    String next = message.getString("note");
                    if (!next.isEmpty()) {
                        note = next;
                        noteTimer = 3;
                    }
                    peers = parsePeers(message.getString("peers"));
                }
            }

            @Override
            public void onDisconnected(String reason) {
                if (statusFeed) {
                    mapReady = false;
                    mask = 0;
                } else {
                    online = false;
                    retryTimer = RETRY_SECONDS;
                    peers = NO_PEERS;
                }
            }

            @Override
            public void onError(String message) {
                onDisconnected(message);
            }
        };
    }

    private static Peer[] parsePeers(String encoded) {
        if (encoded.isEmpty()) {
            return NO_PEERS;
        }
        String[] rows = encoded.split(";");
        var result = new Peer[rows.length];
        for (int index = 0; index < rows.length; index++) {
            String[] fields = rows[index].split(",");
            result[index] = new Peer(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]),
                    "1".equals(fields[2]), rgb(Integer.parseInt(fields[3])));
        }
        return result;
    }

    private record Peer(int x, int y, boolean waving, Color color) {
    }

    private static boolean pressed(int first, int second) {
        return Gdx.input.isKeyPressed(first) || Gdx.input.isKeyPressed(second);
    }

    private boolean available(int index) {
        return (mask & 1 << index) != 0;
    }

    private float screenX(float worldX) {
        return WIDTH / 2f + Math.round((worldX - cameraX) * SCALE);
    }

    private float screenY(float worldY) {
        return HEIGHT / 2f + Math.round((worldY - cameraY) * SCALE);
    }

    private void drawWorld() {
        int left = (int) (cameraX - WIDTH / (2 * SCALE)) / TILE * TILE - TILE;
        int bottom = (int) (cameraY - HEIGHT / (2 * SCALE)) / TILE * TILE - TILE;
        for (int tileY = bottom; screenY(tileY) < HEIGHT; tileY += TILE) {
            for (int tileX = left; screenX(tileX) < WIDTH; tileX += TILE) {
                if (tileX < 0 || tileY < 0 || tileX >= WorldLayout.EXTENT || tileY >= WorldLayout.EXTENT) {
                    continue;
                }
                int zone = WorldLayout.zone(tileX, tileY);
                int noise = (tileX * 131 ^ tileY * 67 ^ (tileX * tileY)) >>> 4;
                float px = screenX(tileX);
                float py = screenY(tileY);
                Color shade = rgb(WorldLayout.color(zone)).mul(0.66f + (noise & 7) * 0.029f);
                boolean corridor = isCorridor(tileX) || isCorridor(tileY);
                if (corridor) {
                    shade.lerp(PAPER, 0.22f);
                }
                if (!available(zone)) {
                    shade.lerp(Color.DARK_GRAY, 0.77f);
                }
                rect(px, py, TILE * SCALE, TILE * SCALE, shade);
                if ((noise & 15) == 1 && !corridor) {
                    tree(px + 18, py + 18, shade);
                } else {
                    rect(px + 8, py + 12, 8, 4, shade.cpy().mul(0.8f));
                    rect(px + 40, py + 40, 4, 4, shade.cpy().mul(1.13f));
                }
            }
        }
        for (int zone = 0; zone < WorldLayout.COUNT; zone++) {
            float px = screenX(zone % WorldLayout.GRID * WorldLayout.SIZE + WorldLayout.SIZE / 2f);
            float py = screenY(zone / WorldLayout.GRID * WorldLayout.SIZE + WorldLayout.SIZE / 2f);
            lantern(px, py, (lights & 1 << zone) != 0);
        }
        for (Peer peer : peers) {
            character(screenX(peer.x()), screenY(peer.y()), peer.color());
            if (peer.waving()) {
                text("HELLO!", screenX(peer.x()) - 28, screenY(peer.y()) + 90, 1.7f, PAPER);
            }
        }
        if (hasPosition) {
            character(screenX(x), screenY(y), playerColor);
        }
    }

    private static boolean isCorridor(int coordinate) {
        return Math.abs(coordinate - WorldLayout.SIZE) < WorldLayout.HANDOFF
                || Math.abs(coordinate - WorldLayout.SIZE * 2) < WorldLayout.HANDOFF;
    }

    private void tree(float x, float y, Color shade) {
        rect(x + 2, y - 10, 36, 12, new Color(0.05f, 0.11f, 0.10f, 0.30f));
        rect(x + 14, y, 10, 26, Color.valueOf("4f352d"));
        rect(x, y + 14, 38, 24, shade.cpy().mul(0.62f));
        rect(x + 6, y + 36, 26, 13, shade.cpy().mul(0.86f));
        rect(x + 8, y + 32, 23, 8, shade.cpy().mul(1.17f));
    }

    private void lantern(float x, float y, boolean lit) {
        rect(x - 16, y - 8, 32, 12, Color.valueOf("232636"));
        rect(x - 5, y, 10, 22, Color.valueOf("483b35"));
        rect(x - 14, y + 21, 28, 30, Color.valueOf("292434"));
        rect(x - 10, y + 26, 20, 20, lit ? MINT : PAPER);
        rect(x - 4, y + 30, 8, 13, Color.WHITE);
    }

    private void character(float x, float y, Color color) {
        rect(x - 17, y - 5, 34, 10, Color.valueOf("212837"));
        rect(x - 13, y, 26, 36, Color.valueOf("292638"));
        rect(x - 10, y + 4, 20, 17, color);
        rect(x - 9, y + 24, 18, 12, PAPER);
        rect(x - 13, y + 32, 26, 8, color);
        rect(x - 13, y + 38, 8, 9, color);
        rect(x - 5, y + 26, 3, 4, Color.BLACK);
        rect(x + 4, y + 26, 3, 4, Color.BLACK);
    }

    private void drawHud() {
        int zone = WorldLayout.zone(x, y);
        rect(44, 897, 550, 139, Color.valueOf("1d2737"));
        rect(44, 1031, 550, 5, PAPER);
        text("MY OPEN WORLD", 70, 1000, 3.2f, PAPER);
        text(WorldLayout.name(zone).toUpperCase() + "   /   " + (online ? "CONNECTED" : "RECONNECTING"),
                73, 944, 1.8f, online ? MINT : Color.SALMON);
        rect(44, 38, WIDTH - 88, 85, Color.valueOf("1d2737"));
        text("WASD / ARROWS  MOVE     E  INTERACT     M  WORLD MAP     F  FULLSCREEN", 68, 94, 1.9f, PAPER);
        String line = online ? (noteTimer > 0 ? note : "Lanterns discovered  " + Integer.bitCount(lights) + " / 9")
                : (available(zone) ? "Restoring your explorer..." : "Zone unavailable. Waiting to reconnect...");
        text(line, 68, 61, 1.5f, online ? MINT : Color.SALMON);
        if (mapOpen) {
            drawMap();
        }
    }

    private void drawMap() {
        int originX = 1298;
        int originY = 485;
        int cell = 172;
        rect(originX - 18, originY - 103, 552, 689, Color.valueOf("1d2737"));
        text("THE NINE REALMS", originX, originY + 562, 2.4f, PAPER);
        for (int zone = 0; zone < WorldLayout.COUNT; zone++) {
            float px = originX + zone % WorldLayout.GRID * cell;
            float py = originY + zone / WorldLayout.GRID * cell;
            rect(px + 1, py + 1, cell - 2, cell - 2, available(zone)
                    ? rgb(WorldLayout.color(zone)) : Color.valueOf("373342"));
            text(WorldLayout.name(zone), px + 9, py + cell - 15, 1.45f, PAPER);
            if (!available(zone)) {
                text("UNAVAILABLE", px + 9, py + 41, 1.2f, Color.SALMON);
                for (int stripe = 0; stripe < 3; stripe++) {
                    rect(px + 15, py + 53 + stripe * 12, cell - 30, 3, Color.valueOf("645262"));
                }
            }
        }
        Color corridor = new Color(PAPER.r, PAPER.g, PAPER.b, 0.52f);
        for (int line = 1; line < WorldLayout.GRID; line++) {
            rect(originX + line * cell - 5, originY, 10, cell * WorldLayout.GRID, corridor);
            rect(originX, originY + line * cell - 5, cell * WorldLayout.GRID, 10, corridor);
        }
        if (hasPosition) {
            for (Peer peer : peers) {
                marker(originX + peer.x() * (float) cell / WorldLayout.SIZE,
                        originY + peer.y() * (float) cell / WorldLayout.SIZE, peer.color());
            }
            float markerX = originX + x * cell / WorldLayout.SIZE;
            float markerY = originY + y * cell / WorldLayout.SIZE;
            rect(markerX - 9, markerY - 9, 18, 18, PAPER);
            marker(markerX, markerY, playerColor);
        }
        text("YOU", originX, originY - 15, 1.5f, playerColor);
        text("NEARBY", originX + 80, originY - 15, 1.5f, PAPER);
        text("HANDOFF CORRIDOR", originX + 192, originY - 15, 1.5f, PAPER);
        text("Move and interact across marked borders.", originX, originY - 53, 1.4f, PAPER);
    }

    private void marker(float x, float y, Color color) {
        rect(x - 7, y - 7, 14, 14, Color.BLACK);
        rect(x - 4, y - 4, 8, 8, color);
    }

    private void text(String content, float x, float y, float scale, Color color) {
        font.getData().setScale(scale);
        font.setColor(color);
        font.draw(batch, content, x, y);
    }

    private void rect(float x, float y, float width, float height, Color color) {
        batch.setColor(color);
        batch.draw(pixel, x, y, width, height);
    }

    private static Color rgb(int color) {
        var result = new Color();
        setRgb(result, color);
        return result;
    }

    private static void setRgb(Color target, int color) {
        Color.rgb888ToColor(target, color);
        target.a = 1f;
    }

    @Override
    public void dispose() {
        gameplay.disconnect();
        map.disconnect();
        pixel.dispose();
        font.dispose();
        batch.dispose();
    }
}
