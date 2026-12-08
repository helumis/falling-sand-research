package com.fallingsand.visualizer;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.GL20;
import org.lwjgl.Version;

/** Desktop entry point for the interactive LibGDX Falling Sand visualizer. */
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
        config.setTitle("Falling Sand - Interactive Visualizer");
        config.setWindowedMode(1280, 720);
        config.setResizable(true);
        config.useVsync(true);
        if (smokeTest) config.setInitialVisible(false);

        ApplicationListener app = smokeTest
                ? smokeApplication()
                : new FallingSandAppV2();
        new Lwjgl3Application(app, config);
    }

    private static ApplicationListener smokeApplication() {
        return new com.badlogic.gdx.ApplicationAdapter() {
            @Override
            public void create() {
                System.out.printf(
                        "LibGDX=%s LWJGL=%s GL=%s OS=%s Arch=%s Java=%s%n",
                        com.badlogic.gdx.Version.VERSION,
                        Version.getVersion(),
                        Gdx.gl.glGetString(GL20.GL_VERSION),
                        System.getProperty("os.name"),
                        System.getProperty("os.arch"),
                        System.getProperty("java.version")
                );
                Gdx.app.exit();
            }
        };
    }
}
