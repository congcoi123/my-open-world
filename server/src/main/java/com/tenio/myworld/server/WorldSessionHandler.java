package com.tenio.myworld.server;

import com.tenio.common.data.DataCollection;
import com.tenio.core.entity.Player;
import com.tenio.core.entity.define.result.ConnectionEstablishedResult;
import com.tenio.core.exception.AddedDuplicatedPlayerException;
import com.tenio.core.handler.AbstractHandler;
import com.tenio.core.handler.event.EventConnectionEstablishedResult;
import com.tenio.core.handler.event.EventPlayerConnectionRetry;
import com.tenio.core.handler.event.EventPlayerConnectionResumed;
import com.tenio.core.network.entity.session.Session;
import com.tenio.myworld.shared.Protocol;
import com.tenio.spring.boot.annotation.EventHandler;

import java.util.Optional;
import java.util.UUID;

/** Creates capability-based guest sessions and resumes retained Core players. */
@EventHandler
public final class WorldSessionHandler extends AbstractHandler
        implements EventConnectionEstablishedResult<DataCollection>,
        EventPlayerConnectionRetry<Player, DataCollection>, EventPlayerConnectionResumed<Player> {

    @Override
    public Optional<Player> onPlayerConnectionRetry(Session session, DataCollection message) {
        String identity = identity(message);
        return identity == null ? Optional.empty() : api().getPlayerByIdentity(identity)
                .filter(player -> player.getSession().isEmpty());
    }

    @Override
    public void onConnectionEstablishedResult(Session session, DataCollection message,
                                               ConnectionEstablishedResult result) {
        String identity = identity(message);
        if (identity == null || result != ConnectionEstablishedResult.SUCCESS) {
            close(session);
            return;
        }
        try {
            api().login(identity, session);
        } catch (AddedDuplicatedPlayerException duplicate) {
            close(session);
        }
    }

    @Override
    public void onPlayerConnectionResumed(Player player, Session session) {
        // The next input pulls an authoritative snapshot after Core attaches the replacement session.
    }

    private static String identity(DataCollection message) {
        if (!(WorldMessages.value(message, "op") instanceof Number opcode)
                || opcode.intValue() != Protocol.LOGIN
                || !(WorldMessages.value(message, "key") instanceof String key)
                || key.length() != 36) {
            return null;
        }
        try {
            String canonical = UUID.fromString(key).toString();
            return canonical.equals(key) ? canonical : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private void close(Session session) {
        try {
            session.close();
        } catch (java.io.IOException failure) {
            error(failure, "Failed to close rejected guest");
        }
    }
}
