package com.tenio.myworld.server;

import com.tenio.engine.world.SpatialHash;
import com.tenio.engine.world.WorldEntity;
import com.tenio.myworld.shared.PlayerColor;
import com.tenio.myworld.shared.WorldLayout;
import com.tenio.openworld.TransferRequest;
import com.tenio.openworld.WorldStore;
import com.tenio.openworld.ZoneLease;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Owns durable explorer state and nearby shared-world interactions. */
@Service
public final class WorldState {

    private static final int CHECKPOINT_BYTES = Long.BYTES * 2 + Float.BYTES * 2 + Integer.BYTES * 2;
    private static final long RETAIN_MILLIS = 120_000L;
    private static final long INPUT_MILLIS = 45L;
    private static final float SIGHT_RADIUS = 155f;
    private static final float ACTION_RADIUS = 26f;
    private static final int MAX_NEARBY = 32;
    private final WorldStore store;
    private final ZoneDirectory directory;
    private final AtomicLong lastSweep = new AtomicLong();
    private final SpatialHash presence = new SpatialHash(64);
    private final ConcurrentMap<Long, Explorer> byId = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Explorer> explorers = new ConcurrentHashMap<>();

    /**
     * Creates the authoritative gateway state.
     * @param store persistent world storage
     * @param directory current worker routes
     */
    public WorldState(WorldStore store, ZoneDirectory directory) {
        this.store = store;
        this.directory = directory;
    }

    Snapshot update(String identity, int dx, int dy, boolean interact)
            throws SQLException, IOException, InterruptedException {
        long now = System.currentTimeMillis();
        sweep(now);
        var explorer = explorers.computeIfAbsent(identity, Explorer::new);
        synchronized (explorer) {
            if (explorer.position == null && !restore(explorer)) {
                return new Snapshot(null, directory.mask(), "Waiting for your zone", "", explorer.color);
            }
            Position position = explorer.position;
            int index = WorldLayout.zone(position.x(), position.y());
            ZoneLease from = directory.route(index);
            if (from == null) {
                return new Snapshot(position, directory.mask(), WorldLayout.name(index) + " is unavailable",
                        "", explorer.color);
            }
            boolean accepted = now - explorer.lastInput >= INPUT_MILLIS;
            explorer.lastSeen = now;
            if (accepted) {
                explorer.lastInput = now;
            }
            String message = "";
            if (accepted && (dx != 0 || dy != 0)) {
                float[] next = directory.step(index, position.x(), position.y(), dx, dy);
                int destination = WorldLayout.zone(next[0], next[1]);
                ZoneLease into = directory.route(destination);
                if (into == null) {
                    message = WorldLayout.name(destination) + " is unavailable";
                } else {
                    position = new Position(next[0], next[1], position.lights(), position.waveUntil());
                    save(explorer, position, from, into);
                }
            }
            if (accepted && interact) {
                String peer = nearby(position, identity, ACTION_RADIUS, now);
                int current = WorldLayout.zone(position.x(), position.y());
                float centerX = current % WorldLayout.GRID * WorldLayout.SIZE + WorldLayout.SIZE / 2f;
                float centerY = current / WorldLayout.GRID * WorldLayout.SIZE + WorldLayout.SIZE / 2f;
                ZoneLease lease = directory.route(current);
                if (near(position, new Position(centerX, centerY, 0, 0), ACTION_RADIUS)
                        && (position.lights() & 1 << current) == 0 && lease != null) {
                    position = new Position(position.x(), position.y(), position.lights() | 1 << current, 0);
                    save(explorer, position, lease, lease);
                    message = "Lantern discovered in " + WorldLayout.name(current);
                } else if (!peer.isEmpty()) {
                    position = new Position(position.x(), position.y(), position.lights(), now + 2500);
                    explorer.position = position;
                    message = "You waved to an explorer";
                } else {
                    message = "Approach a lantern or another explorer";
                }
            }
            synchronized (presence) {
                byId.put(explorer.id, explorer);
                presence.put(new WorldEntity(explorer.id, 1, position.x(), position.y(), 0, 0, 0));
            }
            return new Snapshot(position, directory.mask(), message,
                    nearby(position, identity, SIGHT_RADIUS, now), explorer.color);
        }
    }

    private boolean restore(Explorer explorer) throws SQLException {
        var owner = store.owner(explorer.id);
        int index = 4;
        if (owner.isPresent()) {
            index = Integer.parseInt(owner.get().substring("zone-".length())) - 1;
        }
        ZoneLease lease = directory.route(index);
        if (lease == null) {
            return false;
        }
        if (owner.isEmpty()) {
            var position = new Position(WorldLayout.SPAWN + 16, WorldLayout.SPAWN, 0, 0);
            explorer.revision = store.checkpoint(lease, explorer.id, 0, encode(explorer, position));
            explorer.position = position;
        } else {
            var saved = store.load(lease, explorer.id).orElseThrow();
            var data = ByteBuffer.wrap(saved.payload());
            if (data.getLong() != explorer.key.getMostSignificantBits()
                    || data.getLong() != explorer.key.getLeastSignificantBits()) {
                throw new IllegalStateException("Explorer identifier collision");
            }
            explorer.revision = saved.revision();
            for (var arrival : store.arrivals(lease, explorer.id - 1, 1)) {
                if (arrival.entity().entityId() == explorer.id) {
                    store.acknowledgeArrival(lease, arrival);
                }
            }
            var position = new Position(data.getFloat(), data.getFloat(), data.getInt(), 0);
            if (data.remaining() >= Integer.BYTES) {
                explorer.color = data.getInt();
            }
            explorer.position = position;
        }
        return true;
    }

    private void save(Explorer explorer, Position position, ZoneLease from, ZoneLease into) throws SQLException {
        byte[] payload = encode(explorer, position);
        try {
            if (from.zoneId().equals(into.zoneId())) {
                explorer.revision = store.checkpoint(from, explorer.id, explorer.revision, payload);
            } else {
                var request = new TransferRequest(UUID.randomUUID(), from, into.zoneId(),
                        explorer.id, explorer.revision, payload);
                explorer.revision = store.transfer(request).revision();
                for (var arrival : store.arrivals(into, explorer.id - 1, 1)) {
                    if (arrival.requestId().equals(request.requestId())) {
                        store.acknowledgeArrival(into, arrival);
                    }
                }
            }
        } catch (SQLException | IllegalStateException failure) {
            explorer.position = null;
            throw failure;
        }
        explorer.position = position;
    }

    private String nearby(Position origin, String self, float radius, long now) {
        var result = new StringBuilder();
        int count = 0;
        synchronized (presence) {
            for (var entity : presence.query(origin.x(), origin.y(), radius)) {
                var other = byId.get(entity.id());
                if (other == null || other.identity.equals(self)) {
                    continue;
                }
                Position state = other.position;
                if (state != null && other.lastSeen + 1400 > now
                        && directory.route(WorldLayout.zone(state.x(), state.y())) != null
                        && near(origin, state, radius)) {
                    result.append((int) state.x()).append(',').append((int) state.y()).append(',')
                            .append(state.waveUntil() > now ? 1 : 0).append(',')
                            .append(other.color).append(';');
                    count++;
                    if (count == MAX_NEARBY) {
                        break;
                    }
                }
            }
        }
        return result.toString();
    }

    private void sweep(long now) {
        long previous = lastSweep.get();
        if (now - previous < TimeUnit.SECONDS.toMillis(10) || !lastSweep.compareAndSet(previous, now)) {
            return;
        }
        for (var entry : explorers.entrySet()) {
            var explorer = entry.getValue();
            if (explorer.lastSeen + RETAIN_MILLIS < now) {
                synchronized (explorer) {
                    if (explorer.lastSeen + RETAIN_MILLIS < now && explorers.remove(entry.getKey(), explorer)) {
                        synchronized (presence) {
                            byId.remove(explorer.id, explorer);
                            presence.remove(explorer.id);
                        }
                    }
                }
            }
        }
    }

    private static boolean near(Position first, Position second, float radius) {
        float x = first.x() - second.x();
        float y = first.y() - second.y();
        return x * x + y * y <= radius * radius;
    }

    private static byte[] encode(Explorer explorer, Position position) {
        return ByteBuffer.allocate(CHECKPOINT_BYTES)
                .putLong(explorer.key.getMostSignificantBits()).putLong(explorer.key.getLeastSignificantBits())
                .putFloat(position.x()).putFloat(position.y()).putInt(position.lights()).putInt(explorer.color).array();
    }

    record Position(float x, float y, int lights, long waveUntil) {
    }

    record Snapshot(Position position, int mask, String message, String nearby, int color) {
    }

    private static final class Explorer {

        private final String identity;
        private final UUID key;
        private final long id;
        private volatile int color;
        private volatile Position position;
        private volatile long lastSeen = System.currentTimeMillis() - INPUT_MILLIS;
        private long lastInput;
        private long revision;

        private Explorer(String identity) {
            this.identity = identity;
            this.key = UUID.fromString(identity);
            this.color = PlayerColor.fromIdentity(key);
            this.id = (key.getLeastSignificantBits() & Long.MAX_VALUE) | 1L;
        }
    }
}
