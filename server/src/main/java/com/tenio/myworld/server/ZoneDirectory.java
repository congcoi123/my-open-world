package com.tenio.myworld.server;

import com.tenio.myworld.shared.WorldLayout;
import com.tenio.openworld.WorldStore;
import com.tenio.openworld.ZoneLease;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Probes private workers and publishes their fenced storage routes. */
@Service
public final class ZoneDirectory implements InitializingBean, DisposableBean {

    private static final Duration LEASE = Duration.ofSeconds(8);
    private static final Duration REQUEST_TIMEOUT = Duration.ofMillis(600);
    private final WorldStore store;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build();
    private final AtomicReferenceArray<ZoneLease> routes = new AtomicReferenceArray<>(WorldLayout.COUNT);
    private final String[] workers = new String[WorldLayout.COUNT];
    private final ScheduledExecutorService probes =
            Executors.newScheduledThreadPool(WorldLayout.COUNT);
    private final boolean local = "local".equals(System.getenv("WORLD_WORKERS"));

    /**
     * Creates a directory backed by the common world store.
     * @param store durable route authority
     */
    public ZoneDirectory(WorldStore store) {
        this.store = store;
    }

    /** Starts one independent probe per worker. */
    @Override
    public void afterPropertiesSet() {
        for (int index = 0; index < WorldLayout.COUNT; index++) {
            int zone = index;
            probes.scheduleWithFixedDelay(() -> probe(zone), 0, 1, TimeUnit.SECONDS);
        }
    }

    /** Stops all outstanding probes. */
    @Override
    public void destroy() {
        probes.shutdownNow();
    }

    /**
     * Returns the latest healthy assignment.
     * @param index zone index
     * @return current lease or null
     */
    public ZoneLease route(int index) {
        return routes.get(index);
    }

    /**
     * Returns the availability bits used by the minimap.
     * @return online-zone bitmask
     */
    public int mask() {
        int result = 0;
        for (int index = 0; index < WorldLayout.COUNT; index++) {
            if (route(index) != null) {
                result |= 1 << index;
            }
        }
        return result;
    }

    /**
     * Requests one authoritative movement step from the owning zone.
     * @param index zone index
     * @param x current horizontal position
     * @param y current vertical position
     * @param dx horizontal intent
     * @param dy vertical intent
     * @return next coordinates
     * @throws IOException if the worker is unavailable
     * @throws InterruptedException if the request is interrupted
     */
    public float[] step(int index, float x, float y, int dx, int dy) throws IOException, InterruptedException {
        var input = ByteBuffer.allocate(10).putFloat(x).putFloat(y).put((byte) dx).put((byte) dy).array();
        var request = HttpRequest.newBuilder(endpoint(index, "/step")).timeout(REQUEST_TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofByteArray(input)).build();
        var result = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (result.statusCode() != 200 || result.body().length != 8) {
            throw new IOException("Zone movement rejected");
        }
        var output = ByteBuffer.wrap(result.body());
        return new float[] {output.getFloat(), output.getFloat()};
    }

    private void probe(int index) {
        try {
            var request = HttpRequest.newBuilder(endpoint(index, "/health")).timeout(REQUEST_TIMEOUT).build();
            if (http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() != 204) {
                withdraw(index);
                return;
            }
            if (workers[index] == null) {
                workers[index] = "worker-" + UUID.randomUUID();
            }
            // Only the matching zone should acquire this worker. Serialize heartbeat and placement.
            synchronized (workers) {
                String service = WorldLayout.service(index);
                var existing = store.allocate(service, LEASE);
                if (existing.isEmpty()) {
                    store.heartbeat(workers[index], 1, LEASE);
                    existing = store.allocate(service, LEASE);
                }
                var lease = existing.orElseThrow();
                store.heartbeat(lease.workerId(), 1, LEASE);
                lease = store.renew(lease, LEASE);
                store.setReady(lease, true);
                routes.set(index, lease);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | SQLException | IllegalStateException | java.util.NoSuchElementException failure) {
            withdraw(index);
        }
    }

    private void withdraw(int index) {
        var previous = routes.getAndSet(index, null);
        if (previous != null) {
            try {
                store.setReady(previous, false);
                store.release(previous);
            } catch (SQLException | IllegalStateException ignored) {
                // Storage lease expiry fences the route if explicit withdrawal fails.
            }
        }
        workers[index] = null;
    }

    private URI endpoint(int index, String path) {
        String address = local ? "127.0.0.1:" + (8101 + index) : WorldLayout.service(index) + ":8090";
        return URI.create("http://" + address + path);
    }
}
