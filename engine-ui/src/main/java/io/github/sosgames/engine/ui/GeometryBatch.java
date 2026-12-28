package io.github.sosgames.engine.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import java.util.ArrayList;
import java.util.List;

/**
 * Screenshot-mode batch for layout debugging: textured quads are not
 * drawn; instead every quad is filled translucently and outlined
 * (1px border) in one palette color per widget, with a solid black
 * center dot per quad. Widgets are approximated from the quad
 * stream: consecutive quads that tile edge-to-edge or nest along
 * a shared edge (the pieces of a framed background, corners and
 * sides included) count as one widget, and dropped text-glyph
 * runs separate widgets from each other. Neighboring widgets cycle to distant
 * palette colors, overlaps blend visibly, and anything running
 * past a frame stands out from the frame's own color. Text glyph
 * runs become light-gray blocks marking each label's extent. The
 * result is pure widget geometry on whatever clear color the
 * frame used (gray in preview mode). With geometry mode off it is a plain
 * SpriteBatch, which lets one preview launch capture a geometry
 * pass and a texture pass over the same stage ("ui shots").
 * With overlay mode on, quads draw normally and their recorded
 * borders stroke on top in the same frame, so any scaling drift
 * between the geometry recording and the textured draw shows as
 * borders sitting off the texture edges ("ui overlap").
 */
public final class GeometryBatch extends SpriteBatch {
    private record Rect(float x, float y, float w, float h, Color color, Texture tex, boolean glyph) {
    }

    // Widget palette: saturated colors that read on the gray clear,
    // stepped by 7 groups so neighboring widgets differ strongly.
    private static final Color[] PALETTE = {
        new Color(1f, 0.9f, 0.1f, 1f),
        new Color(0.1f, 0.9f, 1f, 1f),
        new Color(1f, 0.2f, 0.9f, 1f),
        new Color(1f, 0.55f, 0.05f, 1f),
        new Color(0.45f, 1f, 0.15f, 1f),
        new Color(0.3f, 0.6f, 1f, 1f),
        new Color(1f, 0.35f, 0.35f, 1f),
        new Color(0.6f, 0.4f, 1f, 1f),
        new Color(0.1f, 0.9f, 0.75f, 1f),
        new Color(1f, 0.75f, 0.2f, 1f),
        new Color(0.4f, 1f, 0.6f, 1f),
        new Color(1f, 0.5f, 0.7f, 1f),
        new Color(0.25f, 0.85f, 0.25f, 1f),
        new Color(0.85f, 0.3f, 1f, 1f),
        new Color(1f, 1f, 1f, 1f),
        new Color(0.2f, 0.2f, 0.2f, 1f),
    };

    private final List<Rect> rects = new ArrayList<>();
    private SpriteBatch borderBatch;
    private Texture dot;
    private boolean geometryMode = true;
    private boolean overlayMode;
    private final com.badlogic.gdx.math.Vector3 tmpV = new com.badlogic.gdx.math.Vector3();
    // Direct buffer: GL writes into it natively.
    private final java.nio.IntBuffer scissorBuf =
        java.nio.ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();

    /** True: stroke quad borders. False: draw quads and glyphs normally. */
    public void setGeometryMode(boolean geometryMode) {
        this.geometryMode = geometryMode;
    }

    /**
     * True: draw quads and glyphs normally AND record them, so
     * {@link #end()} strokes their borders on top of the textured
     * frame. Independent of geometry mode; overlay wins when both
     * are set (draw plus record).
     */
    public void setOverlayMode(boolean overlayMode) {
        this.overlayMode = overlayMode;
    }


    @Override
    public void begin() {
        rects.clear();
        super.begin();
    }

    @Override
    public void end() {
        if (!geometryMode && !overlayMode) {
            super.end();
            return;
        }
        List<Rect> snapshot = new ArrayList<>(rects);
        super.end();
        if (snapshot.isEmpty()) {
            return;
        }
        if (borderBatch == null) {
            borderBatch = new SpriteBatch();
            Pixmap px = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            px.setColor(Color.WHITE);
            px.fill();
            dot = new Texture(px);
            px.dispose();
        }
        // One color per widget. Within each run between glyph
        // separators (tex == null), quads are unioned when they
        // tile edge-to-edge or nest along a shared edge (the
        // pieces of one framed background, whatever textures or
        // tints they use, in whatever order they were drawn). A
        // child drawn inside a parent touches no shared edge and
        // keeps its own group.
        int[] colorIdx = new int[snapshot.size()];
        int group = -1;
        int runStart = 0;
        for (int runEnd = 0; runEnd <= snapshot.size(); runEnd++) {
            if (runEnd < snapshot.size() && snapshot.get(runEnd).tex() != null) {
                continue;
            }
            int n = runEnd - runStart;
            int[] parent = new int[n];
            for (int i = 0; i < n; i++) {
                parent[i] = i;
            }
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    Rect a = snapshot.get(runStart + i);
                    Rect b = snapshot.get(runStart + j);
                    if (linked(a, b)) {
                        int ra = find(parent, i);
                        int rb = find(parent, j);
                        if (ra != rb) {
                            parent[ra] = rb;
                        }
                    }
                }
            }
            java.util.Map<Integer, Integer> compGroup = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) {
                int root = find(parent, i);
                Integer g = compGroup.get(root);
                if (g == null) {
                    g = ++group;
                    compGroup.put(root, g);
                }
                colorIdx[runStart + i] = Math.floorMod(g * 7, PALETTE.length);
            }
            runStart = runEnd + 1;
        }
        borderBatch.setProjectionMatrix(getProjectionMatrix());
        borderBatch.begin();
        for (int i = 0; i < snapshot.size(); i++) {
            Rect r = snapshot.get(i);
            if ((r.tex() == null && !r.glyph()) || r.w() < 2f || r.h() < 2f) {
                continue;
            }
            if (r.glyph()) {
                // Text area: light gray block so label extents
                // (armor rating, counts) show without glyph noise.
                borderBatch.setColor(0.85f, 0.85f, 0.85f, 0.35f);
                strokeRect(r);
                continue;
            }
            Color c = PALETTE[colorIdx[i]];
            // Translucent fill and border in the same color and
            // alpha: overlaps blend, so stacked quads show as mixed
            // colors instead of hiding, and border/fill stay one
            // consistent color per widget.
            borderBatch.setColor(c.r, c.g, c.b, 0.3f);
            strokeRect(r);
            // Center: solid black dot, readable on light fills.
            borderBatch.setColor(Color.BLACK);
            borderBatch.draw(dot, r.x() + r.w() / 2f - 0.5f, r.y() + r.h() / 2f - 0.5f, 1f, 1f);
        }
        borderBatch.end();
    }

    private static int find(int[] parent, int i) {
        int root = i;
        while (parent[root] != root) {
            root = parent[root];
        }
        while (parent[i] != root) {
            int next = parent[i];
            parent[i] = root;
            i = next;
        }
        return root;
    }

    /**
     * True when two quads belong to one framed background: they
     * share an edge segment without overlapping (tiles side by
     * side), or one nests inside the other along a shared edge
     * (frame strips over a center piece). A child widget inside a
     * parent shares no edge and stays separate.
     */
    private static boolean linked(Rect a, Rect b) {
        float eps = 1.01f;
        float ax1 = a.x() + a.w(), ay1 = a.y() + a.h();
        float bx1 = b.x() + b.w(), by1 = b.y() + b.h();
        boolean overlap = a.x() < bx1 - eps && ax1 > b.x() + eps
            && a.y() < by1 - eps && ay1 > b.y() + eps;
        if (!overlap) {
            boolean yRangesTouch = a.y() <= by1 + eps && ay1 >= b.y() - eps;
            boolean xRangesTouch = a.x() <= bx1 + eps && ax1 >= b.x() - eps;
            boolean vertical = (Math.abs(ax1 - b.x()) <= eps || Math.abs(bx1 - a.x()) <= eps)
                && yRangesTouch;
            boolean horizontal = (Math.abs(ay1 - b.y()) <= eps || Math.abs(by1 - a.y()) <= eps)
                && xRangesTouch;
            if (vertical || horizontal) {
                // Adjacent look-alike cells (item grid) share a full
                // side; frame pieces share only part of a side. Keep
                // look-alike neighbors in separate groups.
                float shared = vertical
                    ? Math.min(ay1, by1) - Math.max(a.y(), b.y())
                    : Math.min(ax1, bx1) - Math.max(a.x(), b.x());
                float facingA = vertical ? a.h() : a.w();
                float facingB = vertical ? b.h() : b.w();
                if (nearSquare(a) && nearSquare(b) && similarSize(a, b)
                        && shared >= 0.9f * Math.min(facingA, facingB)) {
                    return false;
                }
                return true;
            }
        }
        // Nesting along a shared edge. A near-square inner quad is
        // content inside its parent (an icon over a cell frame, a
        // cell inside the pane), not a frame strip: keep it apart.
        boolean aContainsB = a.x() <= b.x() + eps && a.y() <= b.y() + eps
            && ax1 >= bx1 - eps && ay1 >= by1 - eps;
        boolean bContainsA = b.x() <= a.x() + eps && b.y() <= a.y() + eps
            && bx1 >= ax1 - eps && by1 >= ay1 - eps;
        if (aContainsB || bContainsA) {
            if (nearSquare(aContainsB ? b : a)) {
                return false;
            }
            return Math.abs(a.x() - b.x()) <= eps || Math.abs(ax1 - bx1) <= eps
                || Math.abs(a.y() - b.y()) <= eps || Math.abs(ay1 - by1) <= eps;
        }
        return false;
    }

    private static boolean nearSquare(Rect r) {
        if (r.w() <= 0f || r.h() <= 0f) {
            return false;
        }
        float aspect = r.w() / r.h();
        return aspect >= 0.7f && aspect <= 1.43f;
    }

    private static boolean similarSize(Rect a, Rect b) {
        float wr = a.w() / b.w();
        float hr = a.h() / b.h();
        return wr >= 0.8f && wr <= 1.25f && hr >= 0.8f && hr <= 1.25f;
    }

    /** Fill plus 1px border strips in the batch's current color. */
    private void strokeRect(Rect r) {
        borderBatch.draw(dot, r.x(), r.y(), r.w(), r.h());
        borderBatch.draw(dot, r.x(), r.y() + r.h() - 1f, r.w(), 1f);
        borderBatch.draw(dot, r.x(), r.y(), r.w(), 1f);
        borderBatch.draw(dot, r.x(), r.y(), 1f, r.h());
        borderBatch.draw(dot, r.x() + r.w() - 1f, r.y(), 1f, r.h());
    }

    private void record(float x, float y, float w, float h, Texture tex) {
        if (w > 0f && h > 0f) {
            addBaked(x, y, x + w, y + h, tex, false);
        }
    }

    private void addBaked(float x, float y, float x1, float y1, Texture tex, boolean glyph) {
        // Actors draw in parent space under the batch transform
        // (scroll panes translate it); bake the transform in so
        // recorded rects are stage-space. Axis-aligned bounding
        // box of the transformed corners (UI quads are unrotated).
        com.badlogic.gdx.math.Matrix4 m = getTransformMatrix();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        float[] cx = {x, x1, x, x1};
        float[] cy = {y, y, y1, y1};
        for (int i = 0; i < 4; i++) {
            tmpV.set(cx[i], cy[i], 0f).mul(m);
            minX = Math.min(minX, tmpV.x);
            minY = Math.min(minY, tmpV.y);
            maxX = Math.max(maxX, tmpV.x);
            maxY = Math.max(maxY, tmpV.y);
        }
        // Honor the GL scissor (scroll panes clip their content):
        // intersect with the scissor box mapped back to stage
        // space, so scrolled-out quads do not redraw outside.
        if (com.badlogic.gdx.Gdx.gl != null
                && com.badlogic.gdx.Gdx.gl.glIsEnabled(com.badlogic.gdx.graphics.GL20.GL_SCISSOR_TEST)) {
            scissorBuf.clear();
            com.badlogic.gdx.Gdx.gl.glGetIntegerv(com.badlogic.gdx.graphics.GL20.GL_SCISSOR_BOX, scissorBuf);
            int fbW = Math.max(1, com.badlogic.gdx.Gdx.graphics.getBackBufferWidth());
            int fbH = Math.max(1, com.badlogic.gdx.Gdx.graphics.getBackBufferHeight());
            com.badlogic.gdx.math.Matrix4 inv = getProjectionMatrix().cpy().inv();
            tmpV.set(scissorBuf.get(0) * 2f / fbW - 1f, scissorBuf.get(1) * 2f / fbH - 1f, 0f).mul(inv);
            float sx0 = tmpV.x, sy0 = tmpV.y;
            tmpV.set((scissorBuf.get(0) + scissorBuf.get(2)) * 2f / fbW - 1f,
                (scissorBuf.get(1) + scissorBuf.get(3)) * 2f / fbH - 1f, 0f).mul(inv);
            minX = Math.max(minX, sx0);
            minY = Math.max(minY, sy0);
            maxX = Math.min(maxX, tmpV.x);
            maxY = Math.min(maxY, tmpV.y);
            if (maxX <= minX || maxY <= minY) {
                return;
            }
        }
        rects.add(new Rect(minX, minY, maxX - minX, maxY - minY, new Color(getColor()), tex, glyph));
    }

    // Texture-region draws: the widget/background/icon path.
    @Override
    public void draw(TextureRegion region, float x, float y) {
        if (!geometryMode && !overlayMode) {
            super.draw(region, x, y);
            return;
        }
        if (overlayMode) {
            super.draw(region, x, y);
        }
        record(x, y, region.getRegionWidth(), region.getRegionHeight(), region.getTexture());
    }

    @Override
    public void draw(TextureRegion region, float x, float y, float width, float height) {
        if (!geometryMode && !overlayMode) {
            super.draw(region, x, y, width, height);
            return;
        }
        if (overlayMode) {
            super.draw(region, x, y, width, height);
        }
        record(x, y, width, height, region.getTexture());
    }

    @Override
    public void draw(TextureRegion region, float x, float y, float originX, float originY,
            float width, float height, float scaleX, float scaleY, float rotation) {
        if (!geometryMode && !overlayMode) {
            super.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation);
            return;
        }
        if (overlayMode) {
            super.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation);
        }
        record(x, y, width * scaleX, height * scaleY, region.getTexture());
    }

    @Override
    public void draw(TextureRegion region, float x, float y, float originX, float originY,
            float width, float height, float scaleX, float scaleY, float rotation, boolean flipX) {
        if (!geometryMode && !overlayMode) {
            super.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation, flipX);
            return;
        }
        if (overlayMode) {
            super.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation, flipX);
        }
        record(x, y, width * scaleX, height * scaleY, region.getTexture());
    }

    // Affine-transform draws carry their own basis; approximate with the
    // translated size when the basis is axis-aligned.
    @Override
    public void draw(TextureRegion region, float x, float y, com.badlogic.gdx.math.Affine2 transform) {
        if (!geometryMode && !overlayMode) {
            super.draw(region, x, y, transform);
            return;
        }
        if (overlayMode) {
            super.draw(region, x, y, transform);
        }
        float w = region.getRegionWidth() * (float) Math.hypot(transform.m00, transform.m10);
        float h = region.getRegionHeight() * (float) Math.hypot(transform.m01, transform.m11);
        record(x + transform.m02, y + transform.m12, w, h, region.getTexture());
    }

    // Direct texture draws (custom widgets): same treatment.
    @Override
    public void draw(Texture texture, float x, float y, float width, float height) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, x, y, width, height);
            return;
        }
        if (overlayMode) {
            super.draw(texture, x, y, width, height);
        }
        record(x, y, width, height, texture);
    }

    @Override
    public void draw(Texture texture, float x, float y, int width, int height, int srcX, int srcY) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, x, y, width, height, srcX, srcY);
            return;
        }
        if (overlayMode) {
            super.draw(texture, x, y, width, height, srcX, srcY);
        }
        record(x, y, width, height, texture);
    }

    @Override
    public void draw(Texture texture, float x, float y, float originX, float originY,
            float width, float height, float scaleX, float scaleY) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, x, y, originX, originY, width, height, scaleX, scaleY);
            return;
        }
        if (overlayMode) {
            super.draw(texture, x, y, originX, originY, width, height, scaleX, scaleY);
        }
        record(x, y, width * scaleX, height * scaleY, texture);
    }

    @Override
    public void draw(Texture texture, float x, float y) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, x, y);
            return;
        }
        if (overlayMode) {
            super.draw(texture, x, y);
        }
        record(x, y, texture.getWidth(), texture.getHeight(), texture);
    }

    @Override
    public void draw(Texture texture, float x, float y, float originX, float originY,
            float width, float height, float scaleX, float scaleY, float rotation,
            int srcX, int srcY, int srcWidth, int srcHeight, boolean flipX, boolean flipY) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, x, y, originX, originY, width, height, scaleX, scaleY, rotation,
                srcX, srcY, srcWidth, srcHeight, flipX, flipY);
            return;
        }
        if (overlayMode) {
            super.draw(texture, x, y, originX, originY, width, height, scaleX, scaleY, rotation,
                srcX, srcY, srcWidth, srcHeight, flipX, flipY);
        }
        record(x, y, width * scaleX, height * scaleY, texture);
    }

    @Override
    public void draw(Texture texture, float x, float y, float width, float height,
            int srcX, int srcY, int srcWidth, int srcHeight, boolean flipX, boolean flipY) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, x, y, width, height, srcX, srcY, srcWidth, srcHeight, flipX, flipY);
            return;
        }
        if (overlayMode) {
            super.draw(texture, x, y, width, height, srcX, srcY, srcWidth, srcHeight, flipX, flipY);
        }
        record(x, y, width, height, texture);
    }

    // Glyph runs and other pre-baked vertex arrays: in geometry
    // mode the run's bounding box is recorded as one light-gray
    // text-area block (label extents stay visible without glyph
    // noise). Drawn normally when geometry mode is off. A glyph
    // run also separates widgets: the quads before and after it
    // belong to different actors even when they share geometry
    // (neighboring buttons, for instance).
    @Override
    public void draw(Texture texture, float[] spriteVertices, int offset, int count) {
        if (!geometryMode && !overlayMode) {
            super.draw(texture, spriteVertices, offset, count);
            return;
        }
        if (overlayMode) {
            super.draw(texture, spriteVertices, offset, count);
        }
        if (count < 10) {
            rects.add(new Rect(0f, 0f, 0f, 0f, null, null, false));
            return;
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = offset; i < offset + count; i += 5) {
            minX = Math.min(minX, spriteVertices[i]);
            minY = Math.min(minY, spriteVertices[i + 1]);
            maxX = Math.max(maxX, spriteVertices[i]);
            maxY = Math.max(maxY, spriteVertices[i + 1]);
        }
        addBaked(minX, minY, maxX, maxY, null, true);
    }

    /** Free the border pass resources (preview mode only). */
    public void dispose() {
        if (borderBatch != null) {
            borderBatch.dispose();
            borderBatch = null;
        }
        if (dot != null) {
            dot.dispose();
            dot = null;
        }
    }
}
