package com.tenio.myworld.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tenio.engine.world.WorldEntity;
import com.tenio.engine.world.WorldZone;
import com.tenio.engine.world.ZoneConfig;
import com.tenio.myworld.shared.WorldLayout;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Internal zone process. Each accepted step runs on its single Engine simulation writer. */
public final class ZoneWorker {

    private static final long TICK = 50_000_000L;
    private static final float STEP = 7f;

    private ZoneWorker() {
    }

    /**
     * Starts one Engine zone behind a private HTTP endpoint.
     * @param args port and zero-based zone index
     * @throws IOException if the listener cannot bind
     */
    public static void main(String[] args) throws IOException {
        int index = Integer.parseInt(args[1]);
        var config = new ZoneConfig(TICK, 1, 16, 16, 1, 1, 32, 64);
        var zone = new WorldZone(WorldLayout.service(index), config, delta -> { }, current -> { });
        var simulation = Executors.newSingleThreadScheduledExecutor();
        zone.schedule(simulation);
        var server = HttpServer.create(new InetSocketAddress(Integer.parseInt(args[0])), 32);
        server.createContext("/health", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(204, -1);
            }
        });
        server.createContext("/step", exchange -> step(exchange, zone, index));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            simulation.shutdownNow();
            zone.close();
        }));
        server.start();
    }

    private static void step(HttpExchange exchange, WorldZone zone, int index) throws IOException {
        try (exchange; var input = new DataInputStream(exchange.getRequestBody())) {
            float x = input.readFloat();
            float y = input.readFloat();
            int dx = input.readByte();
            int dy = input.readByte();
            if (!Float.isFinite(x) || !Float.isFinite(y) || WorldLayout.zone(x, y) != index
                    || Math.abs(dx) > 1 || Math.abs(dy) > 1) {
                exchange.sendResponseHeaders(400, -1);
                return;
            }
            float distance = dx != 0 && dy != 0 ? STEP * 0.7071068f : STEP;
            var result = new CompletableFuture<WorldEntity>();
            if (!zone.submit(current -> {
                var entity = new WorldEntity(1, 1, x, y, 0, 0, 0);
                current.spawn(entity);
                current.update(entity.at(WorldLayout.clamp(x + dx * distance),
                        WorldLayout.clamp(y + dy * distance)));
                result.complete(current.despawn(entity.id()));
            })) {
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            WorldEntity entity;
            try {
                entity = result.get(400, TimeUnit.MILLISECONDS);
            } catch (ExecutionException | TimeoutException failure) {
                exchange.sendResponseHeaders(503, -1);
                return;
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
            exchange.sendResponseHeaders(200, 8);
            try (var output = new DataOutputStream(exchange.getResponseBody())) {
                output.writeFloat(entity.x());
                output.writeFloat(entity.y());
            }
        }
    }
}
