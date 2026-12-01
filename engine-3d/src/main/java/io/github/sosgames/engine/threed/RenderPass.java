package io.github.sosgames.engine.threed;

/**
 * One step in a pipeline: target, camera matrices, which items, and how to sort them.
 * Material {@code -1} means the pass does not pin a material.
 */
public final class RenderPass {
    private final String name;
    private final String target;
    private final String shader;
    private final int materialId;
    private final PassFilter filter;
    private final RenderOrdering ordering;
    private final float[] view;
    private final float[] projection;

    private RenderPass(Builder builder) {
        this.name = builder.name;
        this.target = builder.target;
        this.shader = builder.shader;
        this.materialId = builder.materialId;
        this.filter = builder.filter;
        this.ordering = builder.ordering;
        this.view = builder.view;
        this.projection = builder.projection;
    }

    public static Builder named(String name) {
        return new Builder(name);
    }

    public String name() {
        return name;
    }

    public String target() {
        return target;
    }

    public String shader() {
        return shader;
    }

    public int materialId() {
        return materialId;
    }

    public PassFilter filter() {
        return filter;
    }

    public RenderOrdering ordering() {
        return ordering;
    }

    public float[] view() {
        return view;
    }

    public float[] projection() {
        return projection;
    }

    public static final class Builder {
        private final String name;
        private String target = "screen";
        private String shader = "";
        private int materialId = -1;
        private PassFilter filter = PassFilters.all();
        private RenderOrdering ordering = Orderings.SORT_KEY;
        private float[] view = Matrices.identity();
        private float[] projection = Matrices.identity();

        private Builder(String name) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("name");
            }
            this.name = name;
        }

        public Builder target(String target) {
            if (target == null || target.isBlank()) {
                throw new IllegalArgumentException("target");
            }
            this.target = target;
            return this;
        }

        public Builder shader(String shader) {
            this.shader = shader == null ? "" : shader;
            return this;
        }

        public Builder material(int materialId) {
            this.materialId = materialId;
            return this;
        }

        public Builder filter(PassFilter filter) {
            if (filter == null) {
                throw new IllegalArgumentException("filter");
            }
            this.filter = filter;
            return this;
        }

        public Builder ordering(RenderOrdering ordering) {
            if (ordering == null) {
                throw new IllegalArgumentException("ordering");
            }
            this.ordering = ordering;
            return this;
        }

        public Builder view(float[] matrix) {
            this.view = Matrices.copy(matrix);
            return this;
        }

        public Builder projection(float[] matrix) {
            this.projection = Matrices.copy(matrix);
            return this;
        }

        public RenderPass build() {
            return new RenderPass(this);
        }
    }
}
