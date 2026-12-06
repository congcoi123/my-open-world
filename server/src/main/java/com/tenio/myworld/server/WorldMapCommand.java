package com.tenio.myworld.server;

import com.tenio.common.data.DataCollection;
import com.tenio.core.command.client.AbstractClientCommandHandler;
import com.tenio.core.command.client.ExecutionMode;
import com.tenio.core.entity.Player;
import com.tenio.myworld.shared.Protocol;
import com.tenio.spring.boot.annotation.ClientCommand;

/** Publishes zone availability independently of the gameplay session. */
@ClientCommand(value = Protocol.MAP, name = "World map", execution = ExecutionMode.INLINE,
        requestsPerSecond = 4, burst = 2)
public final class WorldMapCommand extends AbstractClientCommandHandler<Player, DataCollection> {

    private final ZoneDirectory directory;

    /**
     * Creates a status handler for the dedicated map connection.
     * @param directory current worker routes
     */
    public WorldMapCommand(ZoneDirectory directory) {
        this.directory = directory;
    }

    @Override
    public void execute(Player player, DataCollection message) {
        player.getSession().ifPresent(session -> response()
                .setContent(WorldMessages.status(session.isWebSocket(), directory.mask()))
                .setRecipientSession(session).write());
    }
}
