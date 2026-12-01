package io.github.sosgames.engine.console;

import java.util.List;

/** One console command. {@code args} is every token after the name. */
public interface Command {
    String name();

    String description();

    CommandResult execute(List<String> args);
}
