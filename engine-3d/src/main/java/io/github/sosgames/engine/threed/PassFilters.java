package io.github.sosgames.engine.threed;

public final class PassFilters {
    private PassFilters() {
    }

    public static PassFilter all() {
        return (list, index) -> true;
    }

    public static PassFilter sortKey(int key) {
        return (list, index) -> list.sortKey(index) == key;
    }

    public static PassFilter shader(int shaderId) {
        return (list, index) -> list.shader(index) == shaderId;
    }

    public static PassFilter and(PassFilter a, PassFilter b) {
        if (a == null || b == null) {
            throw new IllegalArgumentException("filter");
        }
        return (list, index) -> a.accept(list, index) && b.accept(list, index);
    }
}
