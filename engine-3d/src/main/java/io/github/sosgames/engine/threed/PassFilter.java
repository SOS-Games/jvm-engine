package io.github.sosgames.engine.threed;

@FunctionalInterface
public interface PassFilter {
    boolean accept(FlatRenderList list, int index);
}
