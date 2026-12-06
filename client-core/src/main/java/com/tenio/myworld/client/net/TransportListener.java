package com.tenio.myworld.client.net;

import com.tenio.client.data.DataMap;

/**
 * Low-level transport callback interface implemented by the world client.
 */
public interface TransportListener {

    void onConnected();

    void onMessage(DataMap message, boolean fromUdp);

    void onDisconnected(String reason);

    void onError(String message);
}
