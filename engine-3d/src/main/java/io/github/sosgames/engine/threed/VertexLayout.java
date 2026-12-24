package io.github.sosgames.engine.threed;

import java.util.List;

/**
 * Interleaved vertex layout: an ordered attribute list whose
 * component counts fix the stride and every attribute offset,
 * in floats. Pure data with no GL calls, so packers and mesh
 * uploaders share one definition instead of scattering offsets.
 */
public final class VertexLayout {

    /** One vertex attribute: shader-side name and float components per vertex. */
    public record Attribute(String name, int components) {
    }

    /** position3 + normal3 + uv2 + color4 = 12 floats, offsets 0, 3, 6, 8. */
    public static final VertexLayout POSITION_NORMAL_UV_COLOR = new VertexLayout(List.of(
        new Attribute("position", 3),
        new Attribute("normal", 3),
        new Attribute("uv", 2),
        new Attribute("color", 4)));

    private final List<Attribute> attributes;
    private final int strideFloats;

    public VertexLayout(List<Attribute> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            throw new IllegalArgumentException("a layout needs at least one attribute");
        }
        int stride = 0;
        for (Attribute attribute : attributes) {
            if (attribute.components() <= 0) {
                throw new IllegalArgumentException("attribute components must be positive: " + attribute.name());
            }
            stride += attribute.components();
        }
        this.attributes = List.copyOf(attributes);
        this.strideFloats = stride;
    }

    public List<Attribute> attributes() {
        return attributes;
    }

    /** Floats per vertex: the sum of all component counts. */
    public int strideFloats() {
        return strideFloats;
    }

    /** Float offset of the named attribute within one vertex. */
    public int offsetOf(String name) {
        int offset = 0;
        for (Attribute attribute : attributes) {
            if (attribute.name().equals(name)) {
                return offset;
            }
            offset += attribute.components();
        }
        throw new IllegalArgumentException("no such attribute: " + name);
    }

    /** Component count of the named attribute. */
    public int componentsOf(String name) {
        for (Attribute attribute : attributes) {
            if (attribute.name().equals(name)) {
                return attribute.components();
            }
        }
        throw new IllegalArgumentException("no such attribute: " + name);
    }
}
