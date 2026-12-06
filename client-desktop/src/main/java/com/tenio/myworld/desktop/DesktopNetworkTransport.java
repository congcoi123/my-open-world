package com.tenio.myworld.desktop;

import com.tenio.client.ClientEvent;
import com.tenio.client.ClientOptions;
import com.tenio.client.TenioClient;
import com.tenio.client.data.DataMap;
import com.tenio.myworld.client.net.NetworkTransport;
import com.tenio.myworld.client.net.TransportListener;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

/**
 * Official SDK transport; socket I/O runs on SDK workers and events run on the render thread.
 */
public final class DesktopNetworkTransport implements NetworkTransport {

    public static final int DEFAULT_TCP_PORT = 8032;
    private static final int EVENT_CAPACITY = 1024;
    private static final int OUTBOUND_MESSAGE_CAPACITY = 512;
    private static final int OUTBOUND_BYTE_CAPACITY = 2 * 1024 * 1024;

    private TenioClient client;
    private TransportListener listener;

    @Override
    public void connect(String host, int port, TransportListener listener) {
        disconnect();
        this.listener = listener;
        TenioClient connection = new TenioClient(EVENT_CAPACITY);
        client = connection;
        for (ClientEvent.Type type : ClientEvent.Type.values()) {
            connection.addEventListener(type, event -> handleEvent(connection, event));
        }
        try {
            String address = new URI("tcp", null, host, port, null, null, null).toASCIIString();
            connection.connect(ClientOptions.Builder.newInstance(address)
                    .setOutboundLimits(OUTBOUND_MESSAGE_CAPACITY, OUTBOUND_BYTE_CAPACITY).build());
        } catch (IllegalArgumentException | URISyntaxException exception) {
            connection.close();
            listener.onDisconnected("Invalid server address: " + exception.getMessage());
        }
    }

    @Override
    public void update(int maximumEvents) {
        if (client != null) {
            client.pollEvents(maximumEvents);
        }
    }

    private void handleEvent(TenioClient connection, ClientEvent event) {
        if (client != connection || listener == null) {
            return;
        }
        switch (event.getType()) {
            case CONNECTED -> listener.onConnected();
            case MESSAGE -> {
                if (event.getMessage().getData() instanceof DataMap message) {
                    listener.onMessage(message, event.getTransport() == ClientEvent.Transport.UDP);
                }
            }
            case DISCONNECTED -> {
                listener.onDisconnected(event.getReason());
            }
            case CONNECT_FAILED -> listener.onDisconnected(event.getError() == null
                    ? event.getReason() : event.getError().getMessage());
            case ERROR -> listener.onError(event.getError() == null
                    ? event.getReason() : event.getError().getMessage());
            default -> {
                // UDP_OPENED precedes authenticated registration and is not readiness.
            }
        }
    }

    @Override
    public boolean sendReliable(DataMap message) {
        TenioClient connection = client;
        if (connection == null || !connection.isConnected()) {
            return false;
        }
        try {
            return connection.send(message);
        } catch (IOException | IllegalStateException exception) {
            listener.onError("Cannot send request: " + exception.getMessage());
            connection.disconnect();
            return false;
        }
    }

    @Override
    public void enableUdp(String host, int port, String playerName, String token) {
        // Demo movement and interactions use the reliable channel.
    }

    @Override
    public int getDefaultPort() {
        return DEFAULT_TCP_PORT;
    }

    @Override
    public String getTransportLabel() {
        return "TCP";
    }

    @Override
    public void disconnect() {
        TenioClient connection = client;
        client = null;
        listener = null;
        if (connection != null) {
            connection.close();
        }
    }
}
