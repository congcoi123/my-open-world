package com.tenio.myworld.server;

import com.tenio.common.data.DataCollection;
import com.tenio.common.data.msgpack.element.MsgPackMap;
import com.tenio.common.data.zero.utility.ZeroUtility;
import com.tenio.common.data.zero.ZeroMap;
import com.tenio.myworld.shared.Protocol;

final class WorldMessages {

    private WorldMessages() {
    }

    static Object value(DataCollection message, String key) {
        if (message instanceof ZeroMap zero && zero.containsKey(key)) {
            return zero.getZeroElement(key).getData();
        }
        if (message instanceof MsgPackMap packed) {
            return packed.get(key);
        }
        return null;
    }

    static int direction(DataCollection message, String key) {
        if (value(message, key) instanceof Number number) {
            return Integer.signum(number.intValue());
        }
        return 0;
    }

    static DataCollection status(boolean browser, int mask) {
        if (browser) {
            return MsgPackMap.newInstance().putByte("op", Protocol.STATUS).putInteger("mask", mask);
        }
        return ZeroUtility.newZeroMap().putByte("op", Protocol.STATUS).putInteger("mask", mask);
    }

    static DataCollection state(boolean browser, WorldState.Snapshot state, boolean ready) {
        WorldState.Position position = state.position();
        float x = position == null ? -1 : position.x();
        float y = position == null ? -1 : position.y();
        int lights = position == null ? 0 : position.lights();
        if (browser) {
            return MsgPackMap.newInstance().putByte("op", Protocol.STATE).putInteger("mask", state.mask())
                    .putBoolean("ready", ready).putFloat("x", x).putFloat("y", y).putInteger("lights", lights)
                    .putInteger("color", state.color()).putString("note", state.message())
                    .putString("peers", state.nearby());
        }
        return ZeroUtility.newZeroMap().putByte("op", Protocol.STATE).putInteger("mask", state.mask())
                .putBoolean("ready", ready).putFloat("x", x).putFloat("y", y).putInteger("lights", lights)
                .putInteger("color", state.color()).putString("note", state.message())
                    .putString("peers", state.nearby());
    }
}
