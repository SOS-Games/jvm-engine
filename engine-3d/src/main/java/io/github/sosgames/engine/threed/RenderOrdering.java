package io.github.sosgames.engine.threed;

@FunctionalInterface
public interface RenderOrdering {
    /** Negative when {@code indexA} is drawn before {@code indexB}. */
    int compare(FlatRenderList list, int indexA, int indexB);
}
