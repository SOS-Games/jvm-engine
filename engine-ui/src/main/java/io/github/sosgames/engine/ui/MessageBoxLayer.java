package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.MessageQueue;

import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.List;

/**
 * Non-blocking message-box view bound to the single plumbing
 * {@link MessageQueue} (plan Section 2.2: no second queue).
 * Mounted on the stage by the integrator; {@link #onFrame(float)}
 * ages the queue and re-renders when the visible set changes.
 * The queue enforces expiry (length * timePerChar), the
 * 3-box cap, and the static-box exemption.
 */
// OpenMW mwgui/messagebox.cpp @ f4bec41 (MessageBoxManager + MessageBox)
public final class MessageBoxLayer extends Group {
    // OpenMW mwgui/messagebox.cpp:192-213 @ f4bec41: plain boxes are
    // horizontally centered with a 48px bottom padding, stacked with
    // 4px between boxes. Our single box table stacks the messages;
    // it takes the same bottom-center anchor (individual centering
    // would need per-line widths).
    private static final float BOTTOM_PAD = 48f;

    private final MessageQueue queue;
    private final Skin skin;
    private final Table box;
    private final List<String> shown = new ArrayList<>();
    private float stageWidth;
    private float stageHeight;

    public MessageBoxLayer(MessageQueue queue, Skin skin) {
        this.queue = queue;
        this.skin = skin;
        box = new Table(skin);
        box.align(Align.bottomLeft);
        addActor(box);
    }

    /** Queue a timed box (stat=true pins the persistent static slot). */
    // OpenMW mwgui/messagebox.cpp:97-122 @ f4bec41 (createMessageBox)
    public void message(String text, boolean stat) {
        queue.createMessageBox(text, stat);
        refresh(true);
    }

    public void message(String text) {
        message(text, false);
    }

    /** OpenMW windowmanagerimp messageBox routing; dialogue mode handled by the queue. */
    // OpenMW mwgui/windowmanagerimp.cpp:822-833 @ f4bec41
    public void messageBox(String text) {
        queue.messageBox(text);
        refresh(true);
    }

    // OpenMW mwgui/messagebox.cpp:65-95 @ f4bec41 (manager onFrame)
    public void onFrame(float dt) {
        queue.onFrame(dt);
        refresh(false);
    }

    /** Drop every timed and static box. */
    // OpenMW mwgui/messagebox.cpp:37-49 @ f4bec41 (clear)
    public void clear() {
        queue.clear();
        refresh(true);
    }

    public MessageQueue queue() {
        return queue;
    }

    /** Position the stack's bottom-left corner (preview mode). */
    public void placeWindow(float x, float y) {
        box.setPosition(x, y);
    }

    /** Bottom-center the stack at the stage bottom (in-game layout). */
    public void onResize(float stageWidth, float stageHeight) {
        this.stageWidth = stageWidth;
        this.stageHeight = stageHeight;
        positionBox();
    }

    private void positionBox() {
        if (stageWidth <= 0) {
            return;
        }
        box.setPosition((stageWidth - box.getWidth()) / 2f, BOTTOM_PAD);
    }

    private void refresh(boolean force) {
        List<String> texts = new ArrayList<>();
        for (MessageQueue.MessageBox entry : queue.getActiveMessageBoxes()) {
            if (entry.isVisible()) {
                texts.add(entry.getMessage());
            }
        }
        if (!force && texts.equals(shown)) {
            return;
        }
        shown.clear();
        shown.addAll(texts);
        box.clear();
        for (String text : texts) {
            box.add(new Label(text, skin)).align(Align.left).row();
        }
        box.pack();
        positionBox();
    }
}
