import com.tenio.client.ClientEvent;
import com.tenio.client.ClientOptions;
import com.tenio.client.TenioClient;
import com.tenio.client.data.DataMap;

import java.util.UUID;

/** Live Java SDK scenario used by smoke.py. */
class WireSmoke {

    /** Runs the fixed topology, crossing, outage and resume scenario. */
    public static void main(String[] args) throws Exception {
        String identity = UUID.randomUUID().toString();
        try (Guest map = new Guest(UUID.randomUUID().toString()); Guest traveller = new Guest(identity)) {
            long deadline = System.currentTimeMillis() + 20_000;
            do {
                Thread.sleep(350);
                map.request(4, 0, false);
            } while (map.mask() != 511 && System.currentTimeMillis() < deadline);
            require(map.mask() == 511, "All nine zones should be available");
            traveller.request(2, 0, true);
            require(traveller.state.getInteger("lights") == 16, "Elderheart lantern was not recorded");
            int travellerColor = traveller.state.getInteger("color");
            require(travellerColor > 0, "Missing traveller color");
            moveEast(traveller, 1026);
            require(traveller.state.getInteger("color") == travellerColor, "Color changed during handoff");
            float saved = traveller.state.getFloat("x");
            try (Guest neighbour = new Guest(UUID.randomUUID().toString())) {
                neighbour.request(2, 0, false);
                int neighbourColor = neighbour.state.getInteger("color");
                moveEast(neighbour, 1007);
                Thread.sleep(65);
                traveller.request(2, 0, true);
                require(traveller.state.getString("note").contains("waved"), "Cross-border wave failed");
                require(peerColor(traveller) == neighbourColor, "Traveller received a different neighbour color");
                neighbour.request(2, 0, false);
                require(peerColor(neighbour) == travellerColor, "Neighbour received a different traveller color");
                System.out.println("STOP_ZONE");
                deadline = System.currentTimeMillis() + 12_000;
                do {
                    Thread.sleep(360);
                    map.request(4, 0, false);
                } while ((map.mask() & 32) != 0 && System.currentTimeMillis() < deadline);
                require((map.mask() & 32) == 0, "Sunspire outage was not published");
                traveller.send(2, 0, false);
                traveller.until(() -> traveller.closed, 5000);
                neighbour.request(2, 0, false);
                require(neighbour.state.getBoolean("ready"), "Elderheart was affected");
                System.out.println("START_ZONE");
                deadline = System.currentTimeMillis() + 12_000;
                do {
                    Thread.sleep(360);
                    map.request(4, 0, false);
                } while (map.mask() != 511 && System.currentTimeMillis() < deadline);
                require(map.mask() == 511, "Sunspire restart was not published");
                try (Guest resumed = new Guest(identity)) {
                    resumed.request(2, 0, false);
                    require(resumed.state.getBoolean("ready"), "Session did not resume");
                    require(resumed.state.getInteger("color") == travellerColor, "Color changed after recovery");
                    require(resumed.state.getFloat("x") == saved, "Position did not survive the restart");
                    require(resumed.state.getInteger("lights") == 16, "Lantern discovery did not survive");
                }
            }
        }
        System.out.println("PASS: nine zones, lantern, cross-border wave, outage, isolated recovery, consistent player colors");
    }

    private static int peerColor(Guest observer) {
        String nearby = observer.state.getString("peers");
        require(!nearby.isEmpty(), "Expected an explorer in the corridor");
        return Integer.parseInt(nearby.split(";")[0].split(",")[3]);
    }

    private static void moveEast(Guest guest, float target) throws Exception {
        for (int attempt = 0; attempt < 80 && guest.state.getFloat("x") < target; attempt++) {
            Thread.sleep(65);
            guest.request(2, 1, false);
        }
        require(guest.state.getFloat("x") >= target, "Movement did not reach the requested checkpoint");
    }

    private static void require(boolean value, String message) {
        if (!value) {
            throw new IllegalStateException(message);
        }
    }

    private static final class Guest implements AutoCloseable {

        private final TenioClient client = new TenioClient(128);
        private DataMap state;
        private boolean closed;
        private boolean connected;

        private Guest(String key) throws Exception {
            client.addEventListener(ClientEvent.Type.CONNECTED, ignored -> connected = true);
            client.addEventListener(ClientEvent.Type.DISCONNECTED, ignored -> closed = true);
            client.addEventListener(ClientEvent.Type.MESSAGE, event -> state = (DataMap) event.getMessage().getData());
            client.connect(ClientOptions.Builder.newInstance("tcp://127.0.0.1:8032").build());
            until(() -> connected, 8000);
            client.send(new DataMap().putByte("op", (byte) 1).putString("key", key));
            Thread.sleep(150);
        }

        private void until(java.util.function.BooleanSupplier condition, long milliseconds) throws Exception {
            long deadline = System.currentTimeMillis() + milliseconds;
            while (!condition.getAsBoolean() && System.currentTimeMillis() < deadline) {
                client.pollEvents(32);
                Thread.sleep(10);
            }
            require(condition.getAsBoolean(), "Timed out waiting for SDK event");
        }

        private void send(int op, int dx, boolean action) throws Exception {
            require(client.send(new DataMap().putByte("op", (byte) op).putInteger("dx", dx)
                    .putInteger("dy", 0).putBoolean("act", action)), "SDK rejected the request");
        }

        private void request(int op, int dx, boolean action) throws Exception {
            state = null;
            send(op, dx, action);
            until(() -> state != null, 8000);
        }

        private int mask() {
            return state.getInteger("mask");
        }

        @Override
        public void close() {
            client.close();
        }
    }
}
