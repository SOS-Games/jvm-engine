package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.MessageQueue;

import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders one {@link MessageQueue} message (the canonical message
 * stack of the batch plan, Section 2.2; this also absorbs the
 * char chunk's interactive screen). Three modes: interactive
 * (modal, one button per queue button label, result through the
 * queue and {@link Listener}), modal (one message with a single
 * OK button), and static (a persistent non-interactive label
 * slotted in the queue). Button presses go through
 * {@link MessageQueue#pressButton(int)} so immediate and deferred
 * result transfer, plus the one-shot queue listener, keep their
 * OpenMW semantics. The integrator pushes/pops this screen: pops
 * happen inside the listener callbacks, and {@link #onFrame}
 * ticks the queue, so the integrator must not tick the same
 * queue separately while this dialog is shown.
 */
public final class MessageDialog extends UiScreen {

    /** Result reporting; the integrator pops the screen from here. */
    public interface Listener {
        /** An interactive or modal button was activated. */
        void onButtonPressed(int index);

        /** The static label was cleared through {@link #hideStatic()} paths. */
        void onStaticCleared();
    }

    /** Which rendering this dialog currently shows. */
    public enum Mode {
        NONE, MODAL, INTERACTIVE, STATIC
    }

    private static final float MESSAGE_WIDTH = 400f;

    private final Skin skin;
    private final MessageQueue queue;
    private final Table window;
    private final Label messageLabel;
    private final Table buttonsTable;
    private Listener listener;
    private Mode mode = Mode.NONE;
    private boolean answered;
    private TextButton pendingDefaultFocus;
    private String okLabel = "OK";
    private String yesLabel = "Yes";

    public MessageDialog(Skin skin, Drawable background, MessageQueue queue) {
        super("message", new Group());
        this.skin = skin;
        this.queue = queue;
        window = new Table(skin);
        window.setBackground(background);
        messageLabel = new Label("", skin);
        messageLabel.setWrap(true);
        buttonsTable = new Table(skin);
        window.add(messageLabel).width(MESSAGE_WIDTH).align(Align.center).padBottom(10f).row();
        window.add(buttonsTable).align(Align.center);
        window.pack();
        ((Group) root()).addActor(window);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public Mode getMode() {
        return mode;
    }

    /** GMST captions for the default-focus keyword scan (sOk/sYes in OpenMW). */
    public void setDefaultFocusLabels(String okLabel, String yesLabel) {
        this.okLabel = okLabel == null ? "OK" : okLabel;
        this.yesLabel = yesLabel == null ? "Yes" : yesLabel;
    }

    /** Place the window's bottom-left corner (preview mode). */
    public void placeWindow(float x, float y) {
        window.setPosition(x, y);
    }

    /** Center the pane for this stage size. */
    public void onResize(float stageWidth, float stageHeight) {
        window.pack();
        window.setPosition(stageWidth * 0.5f - window.getWidth() * 0.5f,
            stageHeight * 0.5f - window.getHeight() * 0.5f, Align.bottomLeft);
    }

    // OpenMW mwgui/windowmanagerimp.cpp:781-820 (interactiveMessageBox) @ f4bec41
    /** Queues an interactive request through the queue and renders it. */
    public void showInteractiveMessage(String message, List<String> buttons,
            boolean immediate, int defaultFocus) {
        queue.createInteractiveMessageBox(message, buttons, immediate, defaultFocus);
        showInteractive();
    }

    public void showInteractiveMessage(String message, List<String> buttons) {
        showInteractiveMessage(message, buttons, false, -1);
    }

    // OpenMW mwgui/messagebox.cpp:220-397 (InteractiveMessageBox layout) @ f4bec41
    /**
     * Renders the queue's pending interactive request, or clears
     * the dialog when none is pending. Buttons lay out on one row
     * when their preferred widths fit the text width, stacked and
     * centred otherwise, mirroring the OpenMW branch.
     */
    public void showInteractive() {
        MessageQueue.InteractiveMessageBox interactive = queue.getInteractiveMessageBox();
        if (interactive == null) {
            clearDialog();
            return;
        }
        mode = Mode.INTERACTIVE;
        answered = false;
        messageLabel.setText(interactive.getMessage());
        List<TextButton> buttons = buildButtons(interactive.getButtons(), true);
        layoutButtons(buttons);
        pendingDefaultFocus = defaultFocusButton(buttons, interactive.getDefaultFocus());
        window.pack();
    }

    // OpenMW mwgui/windowmanagerimp.cpp:822-833 (messageBox) @ f4bec41
    /** Modal single-message form: one OK button reporting index 0. */
    public void showMessage(String message) {
        mode = Mode.MODAL;
        answered = false;
        messageLabel.setText(message == null ? "" : message);
        List<TextButton> buttons = buildButtons(List.of(okLabel), false);
        layoutButtons(buttons);
        pendingDefaultFocus = buttons.isEmpty() ? null : buttons.get(0);
        window.pack();
    }

    // OpenMW mwgui/windowmanagerimp.cpp:840-848 (staticMessageBox) @ f4bec41
    /** Persistent non-interactive label, slotted as the queue static box. */
    public void showStatic(String message) {
        queue.staticMessageBox(message == null ? "" : message);
        mode = Mode.STATIC;
        answered = false;
        messageLabel.setText(message == null ? "" : message);
        buttonsTable.clear();
        pendingDefaultFocus = null;
        window.pack();
    }

    public void hideStatic() {
        queue.removeStaticMessageBox();
        if (mode == Mode.STATIC) {
            clearDialog();
        }
        if (listener != null) {
            listener.onStaticCleared();
        }
    }

    private void clearDialog() {
        mode = Mode.NONE;
        answered = false;
        messageLabel.setText("");
        buttonsTable.clear();
        pendingDefaultFocus = null;
        window.pack();
    }

    private List<TextButton> buildButtons(List<String> labels, boolean interactiveMode) {
        List<TextButton> buttons = new ArrayList<>(labels.size());
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            TextButton button = new TextButton(labels.get(i), skin);
            button.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event,
                        com.badlogic.gdx.scenes.scene2d.Actor actor) {
                    onButtonActivated(index, interactiveMode);
                }
            });
            buttons.add(button);
        }
        return buttons;
    }

    // OpenMW mwgui/messagebox.cpp:425-445 (buttonActivated) @ f4bec41
    private void onButtonActivated(int index, boolean interactiveMode) {
        answered = true;
        if (interactiveMode) {
            queue.pressButton(index);
        }
        if (listener != null) {
            listener.onButtonPressed(index);
        }
    }

    // OpenMW mwgui/messagebox.cpp:301-394 @ f4bec41 (one line vs stacked branch)
    private void layoutButtons(List<TextButton> buttons) {
        buttonsTable.clear();
        if (buttons.isEmpty()) {
            return;
        }
        float totalWidth = 0f;
        for (TextButton button : buttons) {
            totalWidth += button.getPrefWidth() + 10f;
        }
        if (totalWidth - 10f <= MESSAGE_WIDTH) {
            for (int i = 0; i < buttons.size(); i++) {
                boolean last = i + 1 == buttons.size();
                buttonsTable.add(buttons.get(i)).padRight(last ? 0f : 10f);
            }
        } else {
            for (TextButton button : buttons) {
                buttonsTable.add(button).align(Align.center).row();
            }
        }
    }

    // OpenMW mwgui/messagebox.cpp:399-418 @ f4bec41
    /**
     * Default key focus: the request defaultFocus when in range,
     * else the first button captioned like the resolved sOk/sYes.
     */
    private TextButton defaultFocusButton(List<TextButton> buttons, int defaultFocus) {
        if (defaultFocus >= 0 && defaultFocus < buttons.size()) {
            return buttons.get(defaultFocus);
        }
        for (TextButton button : buttons) {
            String caption = button.getText() == null ? null : button.getText().toString();
            if (caption != null && (caption.equalsIgnoreCase(okLabel)
                    || caption.equalsIgnoreCase(yesLabel))) {
                return button;
            }
        }
        return null;
    }

    /** Button that should hold keyboard focus when pushed, or null. */
    public TextButton getDefaultFocusButton() {
        return pendingDefaultFocus;
    }

    @Override
    public void onEnter() {
        if (pendingDefaultFocus != null && pendingDefaultFocus.getStage() != null) {
            pendingDefaultFocus.getStage().setKeyboardFocus(pendingDefaultFocus);
        }
    }

    /**
     * An unanswered interactive/modal dialog vetoes pops (the
     * integrator pops from the button listener, after answered);
     * static and cleared dialogs exit freely.
     */
    @Override
    public boolean canExit() {
        if (mode == Mode.INTERACTIVE || mode == Mode.MODAL) {
            return answered;
        }
        return true;
    }

    /** Ticks the queue (ages timed boxes, transfers button results). */
    @Override
    public void onFrame(float dt) {
        queue.onFrame(dt);
    }
}
