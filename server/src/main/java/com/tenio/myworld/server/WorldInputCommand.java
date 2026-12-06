package com.tenio.myworld.server;

import com.tenio.common.data.DataCollection;
import com.tenio.core.command.client.AbstractClientCommandHandler;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.myworld.shared.PlayerColor;
import com.tenio.myworld.shared.Protocol;
import com.tenio.myworld.shared.WorldLayout;
import com.tenio.spring.boot.annotation.ClientCommand;

import java.io.IOException;
import java.sql.SQLException;
import java.util.UUID;

/** Runs movement and world interactions in Core's session execution lane. */
@ClientCommand(value = Protocol.INPUT, name = "World input", execution = ExecutionMode.SESSION,
        requestsPerSecond = 20, burst = 5)
public final class WorldInputCommand extends AbstractClientCommandHandler<Player, DataCollection> {

    private final WorldState world;
    private final ZoneDirectory directory;

    /**
     * Creates the main application command.
     * @param world authoritative player state
     * @param directory current zone availability
     */
    public WorldInputCommand(WorldState world, ZoneDirectory directory) {
        this.world = world;
        this.directory = directory;
    }

    @Override
    public void execute(Player player, DataCollection message) {
        player.getSession().ifPresent(session -> {
            boolean ready = false;
            WorldState.Snapshot state;
            try {
                state = world.update(player.getIdentity(), WorldMessages.direction(message, "dx"),
                        WorldMessages.direction(message, "dy"),
                        Boolean.TRUE.equals(WorldMessages.value(message, "act")));
                var position = state.position();
                ready = position != null && directory.route(WorldLayout.zone(position.x(), position.y())) != null;
            } catch (IOException | SQLException | IllegalStateException failure) {
                state = new WorldState.Snapshot(null, directory.mask(), "Zone connection interrupted", "");
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
            int color = PlayerColor.fromIdentity(UUID.fromString(player.getIdentity()));
            var packet = WorldMessages.state(session.isWebSocket(), state, ready, color);
            var outgoing = response().setContent(packet).setRecipientSession(session);
            if (ready) {
                outgoing.write();
            } else {
                outgoing.write();
                try {
                    session.close(com.tenio.core.entity.define.mode.ConnectionDisconnectMode.EXCEPTION,
                            com.tenio.core.entity.define.mode.PlayerDisconnectMode.CONNECTION_LOST);
                } catch (IOException failure) {
                    // The client also recovers when its next authoritative response times out.
                }
            }
        });
    }
}
