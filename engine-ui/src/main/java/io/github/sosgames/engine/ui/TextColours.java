package io.github.sosgames.engine.ui;

import java.util.Map;

/**
 * The 15 font colours, resolved from tag values by the caller.
 * OpenMW keeps them in a struct filled from fontcolour tags
 * (textcolours.cpp); Java has no tag engine yet, so the resolved
 * tag strings arrive as a map keyed by tag type ("header", "link",
 * "journal_link_over", ...). Colour channels are floats in 0..1,
 * matching MyGUI Colour.
 */
public final class TextColours {

    /** One RGBA colour. Alpha defaults to opaque, as in MyGUI. */
    public record Colour(float red, float green, float blue, float alpha) {
        public Colour(float red, float green, float blue) {
            this(red, green, blue, 1f);
        }

        /**
         * Parses a MyGUI colour string: "#RRGGBB" (alpha 1) or
         * "#RRGGBBAA" hex, or whitespace-separated "r g b" /
         * "r g b a" floats. Null, blank or malformed input gives
         * the MyGUI default colour (white). MyGUI's Colour::parse
         * lives in the MyGUI binary library, not in the OpenMW
         * tree, so the failure fallback here is the documented
         * default from MyGUI_Colour.h member initializers.
         */
        public static Colour parse(String value) {
            if (value == null) {
                return DEFAULT;
            }
            String text = value.trim();
            if (text.isEmpty()) {
                return DEFAULT;
            }
            if (text.charAt(0) == '#') {
                String hex = text.substring(1);
                try {
                    if (hex.length() == 6) {
                        int rgb = Integer.parseInt(hex, 16);
                        return new Colour(
                                ((rgb >> 16) & 0xFF) / 255f,
                                ((rgb >> 8) & 0xFF) / 255f,
                                (rgb & 0xFF) / 255f,
                                1f);
                    }
                    if (hex.length() == 8) {
                        int rgba = Integer.parseInt(hex, 16);
                        return new Colour(
                                ((rgba >> 24) & 0xFF) / 255f,
                                ((rgba >> 16) & 0xFF) / 255f,
                                ((rgba >> 8) & 0xFF) / 255f,
                                (rgba & 0xFF) / 255f);
                    }
                } catch (NumberFormatException ignored) {
                    return DEFAULT;
                }
                return DEFAULT;
            }
            String[] parts = text.split("\\s+");
            if (parts.length < 3) {
                return DEFAULT;
            }
            try {
                float r = Float.parseFloat(parts[0]);
                float g = Float.parseFloat(parts[1]);
                float b = Float.parseFloat(parts[2]);
                float a = parts.length >= 4 ? Float.parseFloat(parts[3]) : 1f;
                return new Colour(r, g, b, a);
            } catch (NumberFormatException ignored) {
                return DEFAULT;
            }
        }
    }

    /** MyGUI Colour default: opaque white (1, 1, 1, 1). */
    public static final Colour DEFAULT = new Colour(1f, 1f, 1f, 1f);

    public final Colour header;
    public final Colour normal;
    public final Colour notify;
    public final Colour link;
    public final Colour linkOver;
    public final Colour linkPressed;
    public final Colour answer;
    public final Colour answerOver;
    public final Colour answerPressed;
    public final Colour journalLink;
    public final Colour journalLinkOver;
    public final Colour journalLinkPressed;
    public final Colour journalTopic;
    public final Colour journalTopicOver;
    public final Colour journalTopicPressed;

    private TextColours(Colour header, Colour normal, Colour notify, Colour link, Colour linkOver,
            Colour linkPressed, Colour answer, Colour answerOver, Colour answerPressed, Colour journalLink,
            Colour journalLinkOver, Colour journalLinkPressed, Colour journalTopic, Colour journalTopicOver,
            Colour journalTopicPressed) {
        this.header = header;
        this.normal = normal;
        this.notify = notify;
        this.link = link;
        this.linkOver = linkOver;
        this.linkPressed = linkPressed;
        this.answer = answer;
        this.answerOver = answerOver;
        this.answerPressed = answerPressed;
        this.journalLink = journalLink;
        this.journalLinkOver = journalLinkOver;
        this.journalLinkPressed = journalLinkPressed;
        this.journalTopic = journalTopic;
        this.journalTopicOver = journalTopicOver;
        this.journalTopicPressed = journalTopicPressed;
    }

    // OpenMW mwgui/textcolours.cpp:9-12 @ f4bec41
    /** Resolves one tag type through the map and parses it. Missing types give DEFAULT. */
    public static Colour getTextColour(Map<String, String> resolvedTagValues, String type) {
        if (resolvedTagValues == null) {
            return DEFAULT;
        }
        return Colour.parse(resolvedTagValues.get(type));
    }

    // OpenMW mwgui/textcolours.cpp:14-35 @ f4bec41
    /** Fills all 15 colours in loadColours order from tag types header, link_over, journal_topic, ... */
    public static TextColours loadColours(Map<String, String> resolvedTagValues) {
        Map<String, String> values = resolvedTagValues == null ? Map.of() : resolvedTagValues;
        return new TextColours(
                getTextColour(values, "header"),
                getTextColour(values, "normal"),
                getTextColour(values, "notify"),
                getTextColour(values, "link"),
                getTextColour(values, "link_over"),
                getTextColour(values, "link_pressed"),
                getTextColour(values, "answer"),
                getTextColour(values, "answer_over"),
                getTextColour(values, "answer_pressed"),
                getTextColour(values, "journal_link"),
                getTextColour(values, "journal_link_over"),
                getTextColour(values, "journal_link_pressed"),
                getTextColour(values, "journal_topic"),
                getTextColour(values, "journal_topic_over"),
                getTextColour(values, "journal_topic_pressed"));
    }
}
