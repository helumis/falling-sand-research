package com.fallingsand.visualizer;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import org.lwjgl.Version;

/**
 * Desktop entry point for the LibGDX visualizer (LWJGL3 backend).
 */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    public static void main(String[] args) {
        boolean smokeTest = false;
        for (String arg : args) {
            if ("--smoke-test".equals(arg)) {
                smokeTest = true;
                break;
            }
        }

        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("FallingSandResearch");
        config.setWindowedMode(1280, 720);
        config.useVsync(true);
        if (smokeTest) {
            config.setInitialVisible(false);
        }

        final boolean exitAfterInit = smokeTest;
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override
            public void create() {
                if (exitAfterInit) {
                    System.out.printf(
                            "LibGDX=%s LWJGL=%s GL=%s OS=%s Arch=%s Java=%s%n",
                            com.badlogic.gdx.Version.VERSION,
                            Version.getVersion(),
                            Gdx.gl.glGetString(Gdx.gl.GL_VERSION),
                            System.getProperty("os.name"),
                            System.getProperty("os.arch"),
                            System.getProperty("java.version")
                    );
                    Gdx.app.exit();
                }
            }
        }, config);
    }
}
