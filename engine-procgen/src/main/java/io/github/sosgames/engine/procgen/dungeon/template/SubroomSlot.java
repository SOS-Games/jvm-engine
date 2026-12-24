package io.github.sosgames.engine.procgen.dungeon.template;

/**
 * A rectangular region inside a template where a child template may be nested. The child is
 * drawn from the templates carrying {@code role}. When {@code optional} is set and no child
 * fits, the parent tiles stay as they are.
 */
public final class SubroomSlot {
    public final String id;
    public final int x;
    public final int y;
    public final int width;
    public final int height;
    public final String role;
    public final boolean optional;
    public final boolean allowRotate;
    public final boolean allowMirror;

    public SubroomSlot(String id, int x, int y, int width, int height, String role,
            boolean optional, boolean allowRotate, boolean allowMirror) {
        this.id = id == null ? "" : id;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.role = role;
        this.optional = optional;
        this.allowRotate = allowRotate;
        this.allowMirror = allowMirror;
    }
}
