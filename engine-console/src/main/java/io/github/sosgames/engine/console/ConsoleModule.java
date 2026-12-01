package io.github.sosgames.engine.console;

/**
 * A module's debug commands. List the class in
 * {@code META-INF/services/io.github.sosgames.engine.console.ConsoleModule}.
 */
public interface ConsoleModule {
    String id();

    /** Lower runs first. Ties break by {@link #id()}. */
    int order();

    void register(CommandRegistry registry);
}
