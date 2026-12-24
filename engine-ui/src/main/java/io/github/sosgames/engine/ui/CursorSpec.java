package io.github.sosgames.engine.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parsed cursor resource definitions (cursor.xml Property scan).
 * No textures are loaded: the resource name stays a string for
 * the integrator's cursor actor. OpenMW also truncates the
 * hotspot to Uint8 when handing cursors to its cursor manager
 * (windowmanagerimp.cpp:2457-2458); that cast belongs to the
 * integrator's cursor creation, not to this parse model.
 */
public final class CursorSpec {

    /** One cursor: name, hotspot point, size, rotation degrees, image-set resource name (null if none). */
    public record Entry(String name, int pointX, int pointY, int sizeW, int sizeH, int rotation, String resource) {
    }

    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern NAME_ATTR = Pattern.compile("\\bname\\s*=\\s*\"([^\"]*)\"|\\bname\\s*=\\s*'([^']*)'");
    private static final Pattern KEY_ATTR = Pattern.compile("\\bkey\\s*=\\s*\"([^\"]*)\"|\\bkey\\s*=\\s*'([^']*)'");
    private static final Pattern VALUE_ATTR = Pattern.compile("\\bvalue\\s*=\\s*\"([^\"]*)\"|\\bvalue\\s*=\\s*'([^']*)'");

    private CursorSpec() {
    }

    // OpenMW mwgui/cursor.cpp:19-38 @ f4bec41
    /**
     * Scans cursor.xml text for Resource blocks and their
     * Property key/value pairs, in document order. Keys are the
     * exact cursor.cpp comparisons: Point and Size parse two
     * ints, Rotation parses one int, Resource stores the named
     * image set. Unknown keys and malformed values are ignored
     * component-wise (missing components stay 0, rotation 0),
     * mirroring the C++ if-chain with default members. Null
     * input parses to an empty list. MyGUI IntPoint/IntSize
     * parse bodies live in the MyGUI library; whitespace or
     * comma separated components are accepted here.
     */
    public static List<Entry> parse(String xml) {
        List<Entry> entries = new ArrayList<>();
        if (xml == null) {
            return entries;
        }
        MutableEntry current = null;
        Matcher tags = TAG.matcher(xml);
        while (tags.find()) {
            String tag = tags.group();
            if (tag.startsWith("</Resource")) {
                if (current != null) {
                    entries.add(current.build());
                    current = null;
                }
            } else if (tag.startsWith("<Resource")) {
                if (current != null) {
                    entries.add(current.build());
                }
                current = new MutableEntry(attr(NAME_ATTR, tag));
            } else if (tag.startsWith("<Property") && current != null) {
                String key = attr(KEY_ATTR, tag);
                String value = attr(VALUE_ATTR, tag);
                if (key == null || value == null) {
                    continue;
                }
                if (key.equals("Point")) {
                    int[] point = parsePair(value);
                    current.pointX = point[0];
                    current.pointY = point[1];
                } else if (key.equals("Size")) {
                    int[] size = parsePair(value);
                    current.sizeW = size[0];
                    current.sizeH = size[1];
                } else if (key.equals("Rotation")) {
                    current.rotation = parseIntOrZero(value);
                } else if (key.equals("Resource")) {
                    current.resource = value;
                }
            }
        }
        if (current != null) {
            entries.add(current.build());
        }
        return entries;
    }

    // OpenMW mwgui/cursor.cpp:51-54 @ f4bec41
    /** Image rectangle for a mouse position: (mouse - hotspot, size). */
    public static int[] offsetFor(Entry entry, int mouseX, int mouseY) {
        return new int[] {mouseX - entry.pointX(), mouseY - entry.pointY(), entry.sizeW(), entry.sizeH()};
    }

    // OpenMW mwgui/cursor.cpp:61-64 @ f4bec41 (getHotSpot; record accessors pointX/pointY)
    // OpenMW mwgui/cursor.cpp:66-69 @ f4bec41 (getSize; record accessors sizeW/sizeH)
    // OpenMW mwgui/cursor.cpp:40-43 @ f4bec41 (getRotation; record accessor rotation)

    private static String attr(Pattern pattern, String tag) {
        Matcher matcher = pattern.matcher(tag);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
    }

    private static int[] parsePair(String value) {
        String[] parts = value.trim().split("[\\s,]+");
        int first = parts.length > 0 ? parseIntOrZero(parts[0]) : 0;
        int second = parts.length > 1 ? parseIntOrZero(parts[1]) : 0;
        return new int[] {first, second};
    }

    private static int parseIntOrZero(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private static final class MutableEntry {
        private final String name;
        private int pointX;
        private int pointY;
        private int sizeW;
        private int sizeH;
        private int rotation;
        private String resource;

        private MutableEntry(String name) {
            this.name = name == null ? "" : name;
        }

        private Entry build() {
            return new Entry(name, pointX, pointY, sizeW, sizeH, rotation, resource);
        }
    }
}
