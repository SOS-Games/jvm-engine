package io.github.sosgames.engine.console;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.ServiceLoader;

/**
 * Boots every {@link ConsoleModule} on the classpath, runs one command, prints JSON, and exits.
 * No GL context.
 */
public final class HeadlessCli {
    private HeadlessCli() {
    }

    public static void main(String[] args) {
        int code = run(args, System.out);
        System.exit(code);
    }

    public static CommandRegistry boot() {
        CommandRegistry registry = new CommandRegistry();
        ArrayList<ConsoleModule> modules = new ArrayList<>();
        ServiceLoader.load(ConsoleModule.class).forEach(modules::add);
        modules.sort(Comparator.comparingInt(ConsoleModule::order).thenComparing(ConsoleModule::id));
        for (int i = 0; i < modules.size(); i++) {
            modules.get(i).register(registry);
        }
        return registry;
    }

    /** @return 0 when the command succeeded, 1 otherwise */
    public static int run(String[] args, PrintStream out) {
        if (out == null) {
            throw new IllegalArgumentException("out");
        }
        CommandRegistry registry = boot();
        String line = join(args);
        if (line.isEmpty()) {
            line = "help";
        }
        CommandRegistry.Response response = registry.execute(line);
        out.println(response.json());
        return response.ok() ? 0 : 1;
    }

    static String join(String[] args) {
        if (args == null || args.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            if (args[i] != null) {
                sb.append(args[i]);
            }
        }
        return sb.toString().trim();
    }
}
