package com.tenio.myworld.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.tenio.myworld.client.WorldGame;

import java.util.UUID;
import java.util.prefs.Preferences;

/**
 * Desktop LWJGL3 entry point for My Open World.
 */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    /**
     * Starts a desktop explorer. Without a profile, each launch creates an independent guest.
     *
     * @param args optional host, port and persistent profile name
     */
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("My Open World (Desktop)");
        config.setWindowedMode(1280, 720);
        config.setWindowSizeLimits(960, 540, -1, -1);
        config.useVsync(true);
        config.setForegroundFPS(60);

        new Lwjgl3Application(new WorldGame(new DesktopNetworkTransport(), new DesktopNetworkTransport(),
                args.length > 0 ? args[0] : "127.0.0.1", args.length > 1 ? Integer.parseInt(args[1]) : 8032,
                args.length > 2 ? identity(args[2]) : UUID.randomUUID().toString()), config);
    }

    private static String identity(String profile) {
        Preferences preferences = Preferences.userNodeForPackage(DesktopLauncher.class);
        String key = preferences.get(profile, "");
        if (key.isEmpty()) {
            key = UUID.randomUUID().toString();
            preferences.put(profile, key);
        }
        return key;
    }
}
