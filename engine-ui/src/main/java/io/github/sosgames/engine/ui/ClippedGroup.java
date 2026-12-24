package io.github.sosgames.engine.ui;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.utils.ScissorStack;

/**
 * A group that clips its children to its own rect with the GL
 * scissor test. libGDX 1.14 Group has no clipping switch (the
 * ScrollPane clipBegin pattern, done manually here).
 *
 * <p>Book and journal page containers need this: a text block
 * split across pages is placed whole on each page it touches,
 * so the fragment on one page overflows the page rect by design
 * and must not paint outside it.
 */
public class ClippedGroup extends Group {

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (getStage() == null) {
            super.draw(batch, parentAlpha);
            return;
        }
        batch.flush();
        Rectangle scissor = new Rectangle();
        ScissorStack.calculateScissors(getStage().getCamera(), batch.getTransformMatrix(),
            new Rectangle(getX(), getY(), getWidth(), getHeight()), scissor);
        if (ScissorStack.pushScissors(scissor)) {
            super.draw(batch, parentAlpha);
            batch.flush();
            ScissorStack.popScissors();
        }
    }
}
