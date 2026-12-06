package com.tenio.myworld.server;

import com.tenio.common.data.DataCollection;
import com.tenio.common.data.msgpack.element.MsgPackMap;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.core.command.client.ClientCommandPolicy;
import com.tenio.spring.boot.annotation.Component;

/** Routes both desktop Zero and browser MessagePack commands. */
@Component
public final class WorldCommandPolicy implements ClientCommandPolicy {

    @Override
    public CommandRequest applyPolicy(DataCollection message) {
        Object opcode = null;
        if (message instanceof ZeroMap map && map.containsKey("op")) {
            opcode = map.getZeroElement("op").getData();
        } else if (message instanceof MsgPackMap map) {
            opcode = map.get("op");
        }
        if (opcode instanceof Number number && number.intValue() == number.shortValue()) {
            return new CommandRequest(number.shortValue(), message);
        }
        return null;
    }
}
