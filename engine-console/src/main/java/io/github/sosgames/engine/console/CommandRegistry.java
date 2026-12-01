package io.github.sosgames.engine.console;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** Name → command map. Execution always returns a JSON-ready response. */
public final class CommandRegistry {
    private final LinkedHashMap<String, Command> byName = new LinkedHashMap<>();

    public void register(Command command) {
        if (command == null) {
            throw new IllegalArgumentException("command");
        }
        String name = command.name();
        if (name == null || name.isBlank() || containsSpace(name)) {
            throw new IllegalArgumentException("invalid command name");
        }
        if (byName.containsKey(name)) {
            throw new IllegalArgumentException("duplicate command: " + name);
        }
        byName.put(name, command);
    }

    public Command get(String name) {
        return byName.get(name);
    }

    public List<Command> commands() {
        ArrayList<Command> list = new ArrayList<>(byName.values());
        list.sort(Comparator.comparing(Command::name));
        return List.copyOf(list);
    }

    public Response execute(String line) {
        final List<String> tokens;
        try {
            tokens = tokenize(line == null ? "" : line);
        } catch (IllegalArgumentException ex) {
            return new Response("", CommandResult.fail(ex.getMessage()));
        }
        if (tokens.isEmpty()) {
            return new Response("", CommandResult.fail("empty command"));
        }
        String name = tokens.get(0);
        Command command = byName.get(name);
        if (command == null) {
            return new Response(name, CommandResult.fail("unknown command: " + name));
        }
        List<String> args = List.copyOf(tokens.subList(1, tokens.size()));
        try {
            CommandResult result = command.execute(args);
            if (result == null) {
                return new Response(name, CommandResult.fail("command returned null"));
            }
            return new Response(name, result);
        } catch (RuntimeException ex) {
            String message = ex.getMessage();
            if (message == null || message.isEmpty()) {
                message = ex.getClass().getSimpleName();
            }
            return new Response(name, CommandResult.fail(message));
        }
    }

    public static List<String> tokenize(String line) {
        ArrayList<String> tokens = new ArrayList<>();
        int n = line.length();
        int i = 0;
        while (i < n) {
            while (i < n && line.charAt(i) <= ' ') {
                i++;
            }
            if (i >= n) {
                break;
            }
            if (line.charAt(i) == '"') {
                i++;
                StringBuilder sb = new StringBuilder();
                boolean closed = false;
                while (i < n) {
                    char c = line.charAt(i);
                    if (c == '"') {
                        closed = true;
                        i++;
                        break;
                    }
                    if (c == '\\' && i + 1 < n) {
                        sb.append(line.charAt(i + 1));
                        i += 2;
                    } else {
                        sb.append(c);
                        i++;
                    }
                }
                if (!closed) {
                    throw new IllegalArgumentException("unterminated quote");
                }
                tokens.add(sb.toString());
            } else {
                int start = i;
                while (i < n && line.charAt(i) > ' ') {
                    i++;
                }
                tokens.add(line.substring(start, i));
            }
        }
        return List.copyOf(tokens);
    }

    private static boolean containsSpace(String name) {
        for (int i = 0; i < name.length(); i++) {
            if (name.charAt(i) <= ' ' || name.charAt(i) == '"') {
                return true;
            }
        }
        return false;
    }

    public record Response(String command, CommandResult result) {
        public boolean ok() {
            return result.ok();
        }

        public String json() {
            return result.json(command);
        }
    }
}
