package com.tenio.myworld.web;

import com.badlogic.gdx.Files.FileType;
import com.github.xpenatan.gdx.teavm.backends.shared.config.AssetFileHandle;
import com.github.xpenatan.gdx.teavm.backends.shared.config.builder.TeaBuilder;
import com.github.xpenatan.gdx.teavm.backends.web.config.backend.WebBackend;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import org.teavm.vm.TeaVMOptimizationLevel;

/**
 * Compiles the shared LibGDX + TeaVM Web client into a static browser bundle under
 * {@code client-web/target/webapp/}.
 */
public final class WebBuildTool {

  private WebBuildTool() {
  }

  /**
   * Builds the web client and its browser backend scripts.
   * @param args optional output directory
   * @throws IOException if a runtime script cannot be copied
   */
  public static void main(String[] args) throws IOException {
    String outPath = (args != null && args.length > 0) ? args[0] : "client-web/target/webapp";
    File outDir = new File(outPath);

    WebBackend webBackend = new WebBackend()
        .setHtmlTitle("My Open World (Web)")
        .setGenerateIndexHtml(true)
        .setWebAssembly(false)
        .setStartJettyAfterBuild(false);

    new TeaBuilder(webBackend)
        .setMainClass(WebLauncher.class.getName())
        .addAssets(new AssetFileHandle("com/badlogic/gdx/utils/lsans-15.fnt", FileType.Classpath))
        .addAssets(new AssetFileHandle("com/badlogic/gdx/utils/lsans-15.png", FileType.Classpath))
        .setObfuscated(false)
        .setOptimizationLevel(TeaVMOptimizationLevel.SIMPLE)
        .build(outDir);

    var scripts = outDir.toPath().resolve("webapp/scripts");
    Files.createDirectories(scripts);
    for (String filename : new String[] {"gdx.wasm.js", "howler.js"}) {
      try (var stream = WebBuildTool.class.getResourceAsStream("/" + filename)) {
        if (stream == null) {
          throw new IOException("Missing TeaVM runtime script " + filename);
        }
        Files.copy(stream, scripts.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
      }
    }
  }
}
