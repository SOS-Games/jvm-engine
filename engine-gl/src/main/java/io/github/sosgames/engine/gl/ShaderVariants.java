package io.github.sosgames.engine.gl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Strips disabled uber-shader branches and injects {@code #define FLAG 1} for each
 * enabled flag. The text that leaves here is the variant to compile.
 * {@link #injectDefines} instead inserts the same define lines and leaves
 * every other byte of the source untouched, conditionals included.
 */
public final class ShaderVariants {
    private ShaderVariants() {
    }

    public static String preprocess(String source, String... enabledFlags) {
        HashSet<String> enabled = new HashSet<>();
        if (enabledFlags != null) {
            for (String flag : enabledFlags) {
                enabled.add(requireIdent(flag));
            }
        }
        return preprocess(source, enabled);
    }

    public static String preprocess(String source, Set<String> enabledFlags) {
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        Set<String> enabled = new HashSet<>();
        if (enabledFlags != null) {
            for (String flag : enabledFlags) {
                enabled.add(requireIdent(flag));
            }
        }
        String normalized = source.replace("\r\n", "\n").replace('\r', '\n');
        boolean trailingNewline = normalized.endsWith("\n");
        String[] lines = normalized.split("\n", -1);
        int lineCount = lines.length;
        if (trailingNewline && lineCount > 0 && lines[lineCount - 1].isEmpty()) {
            lineCount--;
        }

        ArrayList<String> body = new ArrayList<>();
        String versionLine = null;
        ArrayList<Frame> stack = new ArrayList<>();
        boolean emitting = true;

        for (int lineNo = 1; lineNo <= lineCount; lineNo++) {
            String line = lines[lineNo - 1];
            String trimmed = line.trim();
            if (trimmed.startsWith("#")) {
                Directive directive = directive(trimmed, enabled, lineNo);
                if (directive != null) {
                    switch (directive.kind) {
                        case BRANCH -> {
                            stack.add(new Frame(emitting, directive.pass));
                            emitting = emitting && directive.pass;
                        }
                        case ELSE -> {
                            if (stack.isEmpty()) {
                                fail(lineNo, "#else without #if");
                            }
                            Frame frame = stack.get(stack.size() - 1);
                            if (frame.seenElse) {
                                fail(lineNo, "duplicate #else");
                            }
                            frame.seenElse = true;
                            emitting = frame.parentEmitting && !frame.condition;
                        }
                        case ENDIF -> {
                            if (stack.isEmpty()) {
                                fail(lineNo, "#endif without #if");
                            }
                            stack.remove(stack.size() - 1);
                            emitting = stack.isEmpty() || stack.get(stack.size() - 1).emitting();
                        }
                    }
                    continue;
                }
            }
            if (!emitting) {
                continue;
            }
            if (versionLine == null && trimmed.startsWith("#version")) {
                versionLine = line;
            } else {
                body.add(line);
            }
        }
        if (!stack.isEmpty()) {
            fail(lineCount == 0 ? 1 : lineCount, "unclosed conditional");
        }

        StringBuilder out = new StringBuilder(source.length() + enabled.size() * 16);
        if (versionLine != null) {
            out.append(versionLine).append('\n');
        }
        ArrayList<String> flags = new ArrayList<>(enabled);
        Collections.sort(flags);
        for (int i = 0; i < flags.size(); i++) {
            out.append("#define ").append(flags.get(i)).append(" 1\n");
        }
        for (int i = 0; i < body.size(); i++) {
            out.append(body.get(i)).append('\n');
        }
        return out.toString();
    }

    public static String injectDefines(String source, String... enabledFlags) {
        HashSet<String> enabled = new HashSet<>();
        if (enabledFlags != null) {
            for (String flag : enabledFlags) {
                enabled.add(requireIdent(flag));
            }
        }
        return injectDefines(source, enabled);
    }

    public static String injectDefines(String source, Set<String> enabledFlags) {
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        HashSet<String> enabled = new HashSet<>();
        if (enabledFlags != null) {
            for (String flag : enabledFlags) {
                enabled.add(requireIdent(flag));
            }
        }
        if (enabled.isEmpty()) {
            return source;
        }
        ArrayList<String> flags = new ArrayList<>(enabled);
        Collections.sort(flags);
        StringBuilder defines = new StringBuilder(flags.size() * 16);
        for (int i = 0; i < flags.size(); i++) {
            defines.append("#define ").append(flags.get(i)).append(" 1\n");
        }
        int newline = source.indexOf('\n');
        String firstLine = newline < 0 ? source : source.substring(0, newline);
        if (!firstLine.trim().startsWith("#version")) {
            return defines + source;
        }
        if (newline < 0) {
            return source + "\n" + defines;
        }
        int insert = newline + 1;
        return source.substring(0, insert) + defines + source.substring(insert);
    }

    private static Directive directive(String trimmed, Set<String> enabled, int lineNo) {
        int i = 1;
        while (i < trimmed.length() && trimmed.charAt(i) <= ' ') {
            i++;
        }
        int start = i;
        while (i < trimmed.length() && isIdentChar(trimmed.charAt(i))) {
            i++;
        }
        if (start == i) {
            return null;
        }
        String word = trimmed.substring(start, i);
        String rest = stripComment(trimmed.substring(i)).trim();
        return switch (word) {
            case "ifdef" -> Directive.branch(evalIdent(rest, enabled, lineNo));
            case "ifndef" -> Directive.branch(!evalIdent(rest, enabled, lineNo));
            case "if" -> Directive.branch(evalIf(rest, enabled, lineNo));
            case "else" -> Directive.ELSE;
            case "endif" -> Directive.ENDIF;
            default -> null;
        };
    }

    private static boolean evalIf(String rest, Set<String> enabled, int lineNo) {
        if (rest.startsWith("defined")) {
            String arg = rest.substring("defined".length()).trim();
            if (arg.startsWith("(") && arg.endsWith(")") && arg.length() >= 2) {
                arg = arg.substring(1, arg.length() - 1).trim();
            }
            return evalIdent(arg, enabled, lineNo);
        }
        if (rest.startsWith("!")) {
            return !evalIdent(rest.substring(1).trim(), enabled, lineNo);
        }
        if (rest.indexOf(' ') >= 0 || rest.indexOf('&') >= 0 || rest.indexOf('|') >= 0) {
            fail(lineNo, "unsupported #if expression");
        }
        return evalIdent(rest, enabled, lineNo);
    }

    private static boolean evalIdent(String token, Set<String> enabled, int lineNo) {
        requireIdent(token, lineNo);
        return enabled.contains(token);
    }

    private static String requireIdent(String token) {
        if (token == null) {
            throw new IllegalArgumentException("empty flag");
        }
        requireIdent(token, 0);
        return token;
    }

    private static void requireIdent(String token, int lineNo) {
        if (token == null || token.isEmpty() || !isIdentStart(token.charAt(0))) {
            fail(lineNo, "expected an identifier");
        }
        for (int i = 1; i < token.length(); i++) {
            if (!isIdentChar(token.charAt(i))) {
                fail(lineNo, "expected an identifier");
            }
        }
    }

    private static String stripComment(String text) {
        int comment = text.indexOf("//");
        return comment < 0 ? text : text.substring(0, comment);
    }

    private static boolean isIdentStart(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == '_';
    }

    private static boolean isIdentChar(char c) {
        return isIdentStart(c) || (c >= '0' && c <= '9');
    }

    private static void fail(int lineNo, String message) {
        if (lineNo <= 0) {
            throw new IllegalArgumentException(message);
        }
        throw new IllegalArgumentException("line " + lineNo + ": " + message);
    }

    private static final class Frame {
        final boolean parentEmitting;
        final boolean condition;
        boolean seenElse;

        Frame(boolean parentEmitting, boolean condition) {
            this.parentEmitting = parentEmitting;
            this.condition = condition;
        }

        boolean emitting() {
            boolean branch = seenElse ? !condition : condition;
            return parentEmitting && branch;
        }
    }

    private enum Kind {
        BRANCH, ELSE, ENDIF
    }

    private static final class Directive {
        static final Directive ELSE = new Directive(Kind.ELSE, false);
        static final Directive ENDIF = new Directive(Kind.ENDIF, false);

        final Kind kind;
        final boolean pass;

        private Directive(Kind kind, boolean pass) {
            this.kind = kind;
            this.pass = pass;
        }

        static Directive branch(boolean pass) {
            return new Directive(Kind.BRANCH, pass);
        }
    }
}
