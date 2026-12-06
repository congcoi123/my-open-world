package com.tenio.myworld.web;

import com.github.xpenatan.gdx.teavm.backends.web.WebApplication;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplicationConfiguration;
import com.tenio.myworld.client.WorldGame;
import org.teavm.jso.JSBody;

/**
 * TeaVM browser entry point for the My Open World.
 */
public final class WebLauncher {

  private WebLauncher() {
  }

  public static void main(String[] args) {
    WebApplicationConfiguration config = new WebApplicationConfiguration("canvas");
    // 0x0 tells gdx-teavm to fill the browser viewport and resize dynamically.
    config.width = 0;
    config.height = 0;
    config.usePhysicalPixels = true;
    config.showDownloadLogs = false;
    new WebApplication(new WorldGame(new WebNetworkTransport(), new WebNetworkTransport(),
        gatewayHost(), gatewayPort(), identity()), config);
  }
  @JSBody(script = "return new URLSearchParams(location.search).get('host') || location.hostname;")
  private static native String gatewayHost();

  @JSBody(script = "return Number(new URLSearchParams(location.search).get('port') || 8033);")
  private static native int gatewayPort();

  @JSBody(script = "let k = 'my-open-world.' + (new URLSearchParams(location.search).get('profile') || 'default');"
      + "let id = localStorage.getItem(k);"
      + "if (!id) { id = crypto.randomUUID(); localStorage.setItem(k, id); } return id;")
  private static native String identity();
}
