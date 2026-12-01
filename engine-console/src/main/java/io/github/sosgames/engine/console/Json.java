package io.github.sosgames.engine.console;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact JSON writer and parser for console payloads. Objects keep insertion order.
 * Not a general streaming API.
 */
public final class Json {
    private Json() {
    }

    public static Obj obj() {
        return new Obj();
    }

    public static Arr arr() {
        return new Arr();
    }

    public static Null nul() {
        return Null.INSTANCE;
    }

    public static Value parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("json text");
        }
        Parser parser = new Parser(text);
        Value value = parser.parseValue();
        parser.skipWs();
        if (!parser.end()) {
            throw parser.error("trailing data");
        }
        return value;
    }

    public static String stringify(Value value) {
        if (value == null) {
            throw new IllegalArgumentException("json value");
        }
        StringBuilder out = new StringBuilder(128);
        value.write(out);
        return out.toString();
    }

    public sealed interface Value permits Obj, Arr, Str, Num, Bool, Null {
        void write(StringBuilder out);
    }

    public static final class Obj implements Value {
        private final ArrayList<String> keys = new ArrayList<>();
        private final ArrayList<Value> values = new ArrayList<>();

        public Obj put(String key, Value value) {
            if (key == null) {
                throw new IllegalArgumentException("null key");
            }
            if (value == null) {
                value = Null.INSTANCE;
            }
            int existing = keys.indexOf(key);
            if (existing < 0) {
                keys.add(key);
                values.add(value);
            } else {
                values.set(existing, value);
            }
            return this;
        }

        public Obj put(String key, String value) {
            return put(key, value == null ? Null.INSTANCE : new Str(value));
        }

        public Obj put(String key, boolean value) {
            return put(key, value ? Bool.TRUE : Bool.FALSE);
        }

        public Obj put(String key, long value) {
            return put(key, new Num(Long.toString(value)));
        }

        public Obj put(String key, int value) {
            return put(key, (long) value);
        }

        public Obj put(String key, double value) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("non-finite number");
            }
            return put(key, new Num(Double.toString(value)));
        }

        public int size() {
            return keys.size();
        }

        public boolean has(String key) {
            return keys.contains(key);
        }

        public Value get(String key) {
            int i = keys.indexOf(key);
            return i < 0 ? null : values.get(i);
        }

        public String str(String key) {
            Value value = required(key);
            if (!(value instanceof Str str)) {
                throw new IllegalArgumentException(key + " is not a string");
            }
            return str.value();
        }

        public boolean bool(String key) {
            Value value = required(key);
            if (!(value instanceof Bool bool)) {
                throw new IllegalArgumentException(key + " is not a boolean");
            }
            return bool.value();
        }

        public long lng(String key) {
            Value value = required(key);
            if (!(value instanceof Num num)) {
                throw new IllegalArgumentException(key + " is not a number");
            }
            return num.asLong();
        }

        public Obj obj(String key) {
            Value value = required(key);
            if (!(value instanceof Obj obj)) {
                throw new IllegalArgumentException(key + " is not an object");
            }
            return obj;
        }

        public Arr arr(String key) {
            Value value = required(key);
            if (!(value instanceof Arr arr)) {
                throw new IllegalArgumentException(key + " is not an array");
            }
            return arr;
        }

        @Override
        public void write(StringBuilder out) {
            out.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                writeString(out, keys.get(i));
                out.append(':');
                values.get(i).write(out);
            }
            out.append('}');
        }

        @Override
        public String toString() {
            return stringify(this);
        }

        private Value required(String key) {
            Value value = get(key);
            if (value == null) {
                throw new IllegalArgumentException("missing key: " + key);
            }
            return value;
        }
    }

    public static final class Arr implements Value {
        private final ArrayList<Value> values = new ArrayList<>();

        public Arr add(Value value) {
            values.add(value == null ? Null.INSTANCE : value);
            return this;
        }

        public Arr add(String value) {
            return add(value == null ? Null.INSTANCE : new Str(value));
        }

        public Arr add(boolean value) {
            return add(value ? Bool.TRUE : Bool.FALSE);
        }

        public Arr add(long value) {
            return add(new Num(Long.toString(value)));
        }

        public int size() {
            return values.size();
        }

        public Value get(int index) {
            return values.get(index);
        }

        public List<Value> values() {
            return List.copyOf(values);
        }

        @Override
        public void write(StringBuilder out) {
            out.append('[');
            for (int i = 0; i < values.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                values.get(i).write(out);
            }
            out.append(']');
        }

        @Override
        public String toString() {
            return stringify(this);
        }
    }

    public static final class Str implements Value {
        private final String value;

        Str(String value) {
            this.value = value;
        }

        public String value() {
            return value;
        }

        @Override
        public void write(StringBuilder out) {
            writeString(out, value);
        }
    }

    public static final class Num implements Value {
        private final String literal;

        Num(String literal) {
            this.literal = literal;
        }

        public String literal() {
            return literal;
        }

        public long asLong() {
            return Long.parseLong(literal);
        }

        public double asDouble() {
            return Double.parseDouble(literal);
        }

        @Override
        public void write(StringBuilder out) {
            out.append(literal);
        }
    }

    public static final class Bool implements Value {
        static final Bool TRUE = new Bool(true);
        static final Bool FALSE = new Bool(false);

        private final boolean value;

        private Bool(boolean value) {
            this.value = value;
        }

        public boolean value() {
            return value;
        }

        @Override
        public void write(StringBuilder out) {
            out.append(value ? "true" : "false");
        }
    }

    public static final class Null implements Value {
        static final Null INSTANCE = new Null();

        private Null() {
        }

        @Override
        public void write(StringBuilder out) {
            out.append("null");
        }
    }

    static void writeString(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private static final class Parser {
        private final String text;
        private int i;

        Parser(String text) {
            this.text = text;
        }

        Value parseValue() {
            skipWs();
            if (end()) {
                throw error("unexpected end");
            }
            char c = text.charAt(i);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> new Str(parseString());
                case 't' -> literal("true", Bool.TRUE);
                case 'f' -> literal("false", Bool.FALSE);
                case 'n' -> literal("null", Null.INSTANCE);
                default -> {
                    if (c == '-' || isDigit(c)) {
                        yield parseNumber();
                    }
                    throw error("unexpected '" + c + "'");
                }
            };
        }

        private Obj parseObject() {
            expect('{');
            Obj obj = new Obj();
            skipWs();
            if (peek('}')) {
                i++;
                return obj;
            }
            while (true) {
                skipWs();
                if (end() || text.charAt(i) != '"') {
                    throw error("object key");
                }
                String key = parseString();
                skipWs();
                expect(':');
                obj.put(key, parseValue());
                skipWs();
                if (peek('}')) {
                    i++;
                    return obj;
                }
                expect(',');
            }
        }

        private Arr parseArray() {
            expect('[');
            Arr arr = new Arr();
            skipWs();
            if (peek(']')) {
                i++;
                return arr;
            }
            while (true) {
                arr.add(parseValue());
                skipWs();
                if (peek(']')) {
                    i++;
                    return arr;
                }
                expect(',');
            }
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (!end()) {
                char c = text.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (end()) {
                        throw error("bad escape");
                    }
                    char esc = text.charAt(i++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> sb.append(parseHex());
                        default -> throw error("bad escape");
                    }
                } else if (c < 0x20) {
                    throw error("raw control character");
                } else {
                    sb.append(c);
                }
            }
            throw error("unterminated string");
        }

        private char parseHex() {
            if (i + 4 > text.length()) {
                throw error("bad unicode escape");
            }
            int code = 0;
            for (int n = 0; n < 4; n++) {
                char c = text.charAt(i++);
                code <<= 4;
                if (c >= '0' && c <= '9') {
                    code += c - '0';
                } else if (c >= 'a' && c <= 'f') {
                    code += c - 'a' + 10;
                } else if (c >= 'A' && c <= 'F') {
                    code += c - 'A' + 10;
                } else {
                    throw error("bad unicode escape");
                }
            }
            return (char) code;
        }

        private Num parseNumber() {
            int start = i;
            if (peek('-')) {
                i++;
            }
            if (end() || !isDigit(text.charAt(i))) {
                throw error("bad number");
            }
            if (text.charAt(i) == '0') {
                i++;
                if (!end() && isDigit(text.charAt(i))) {
                    throw error("leading zero");
                }
            } else {
                while (!end() && isDigit(text.charAt(i))) {
                    i++;
                }
            }
            if (!end() && text.charAt(i) == '.') {
                i++;
                if (end() || !isDigit(text.charAt(i))) {
                    throw error("bad fraction");
                }
                while (!end() && isDigit(text.charAt(i))) {
                    i++;
                }
            }
            if (!end() && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
                i++;
                if (!end() && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                    i++;
                }
                if (end() || !isDigit(text.charAt(i))) {
                    throw error("bad exponent");
                }
                while (!end() && isDigit(text.charAt(i))) {
                    i++;
                }
            }
            return new Num(text.substring(start, i));
        }

        private Value literal(String word, Value value) {
            if (!text.startsWith(word, i)) {
                throw error("expected " + word);
            }
            i += word.length();
            return value;
        }

        private void skipWs() {
            while (!end()) {
                char c = text.charAt(i);
                if (c != ' ' && c != '\n' && c != '\r' && c != '\t') {
                    return;
                }
                i++;
            }
        }

        private void expect(char c) {
            if (end() || text.charAt(i) != c) {
                throw error("expected '" + c + "'");
            }
            i++;
        }

        private boolean peek(char c) {
            return !end() && text.charAt(i) == c;
        }

        private boolean end() {
            return i >= text.length();
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at " + i);
        }
    }
}
