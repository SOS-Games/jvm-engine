package io.github.sosgames.engine.core;

import com.badlogic.gdx.Version;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Name and version baked in at build time, plus the libGDX version on the classpath. */
public final class EngineInfo {
    private static final String NAME;
    private static final String VERSION;

    static {
        Properties properties = new Properties();
        try (InputStream in = EngineInfo.class.getResourceAsStream("build.properties")) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException ignored) {
            // Fall back to the defaults below. A missing resource is a bad build, not a crash.
        }
        NAME = properties.getProperty("name", "jvm-engine");
        VERSION = properties.getProperty("version", "0.0.0");
    }

    private EngineInfo() {
    }

    public static String name() {
        return NAME;
    }

    public static String version() {
        return VERSION;
    }

    public static String gdxVersion() {
        return Version.VERSION;
    }
}
