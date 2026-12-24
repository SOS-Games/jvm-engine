package io.github.sosgames.engine.ui;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Pure message-box queue: scheduled messages, timed message
 * boxes (max 3, oldest evicted), one persistent static box, and
 * one interactive request with a button-result slot. This is
 * the canonical message model; MessageDialog renders it.
 * Messages arrive already tag-resolved by the caller (OpenMW
 * resolves #{...} tags inside createMessageBox and measures
 * the resolved length; Java measures the string passed in).
 * The blocking interactive loop
 * (WindowManager::interactiveMessageBox with block=true) is
 * not ported: the integrator drives onFrame instead.
 */
public final class MessageQueue {

    /** Dialogue routing for messageBox (mwbase/windowmanager.hpp:84-89). */
    public enum ShowInDialogueMode {
        IfPossible, Only, Never
    }

    /** Fired once by onButtonPressed, then cleared (messagebox.hpp:53-57). */
    public interface ButtonPressedListener {
        void onButtonPressed(int button);
    }

    /** Vanilla GMST fMessageTimePerChar (windowmanagerimp.cpp:373-374): seconds per message character. */
    public static final float DEFAULT_TIME_PER_CHAR = 0.1f;

    /** One timed message box. The static box is identified by owner identity, not by a flag here. */
    public static final class MessageBox {
        private final String message;
        private float currentTime = 0f;
        private float maxTime = 0f;
        private boolean visible = true;

        private MessageBox(String message) {
            this.message = message;
        }

        public String getMessage() {
            return message;
        }

        public float getCurrentTime() {
            return currentTime;
        }

        public float getMaxTime() {
            return maxTime;
        }

        public boolean isVisible() {
            return visible;
        }
    }

    /** The pending interactive request and its result slot (-1 until a button activates). */
    public static final class InteractiveMessageBox {
        private final String message;
        private final List<String> buttons;
        private final boolean immediate;
        private final int defaultFocus;
        private int buttonPressed = -1;
        private boolean markedToDelete = false;

        private InteractiveMessageBox(String message, List<String> buttons, boolean immediate, int defaultFocus) {
            this.message = message;
            this.buttons = buttons == null ? List.of() : List.copyOf(buttons);
            this.immediate = immediate;
            this.defaultFocus = defaultFocus;
        }

        public String getMessage() {
            return message;
        }

        public List<String> getButtons() {
            return buttons;
        }

        public boolean isImmediate() {
            return immediate;
        }

        /** Raw focus index (-1 = none). OpenMW widens this to size_t; Java keeps the sentinel. */
        public int getDefaultFocus() {
            return defaultFocus;
        }

        public int readPressedButton() {
            return buttonPressed;
        }

        public boolean isMarkedToDelete() {
            return markedToDelete;
        }
    }

    private record Scheduled(String message, ShowInDialogueMode mode) {
    }

    private final float messageBoxSpeed;
    private final List<MessageBox> messageBoxes = new ArrayList<>();
    private final List<Scheduled> scheduled = new ArrayList<>();
    private MessageBox staticMessageBox = null;
    private InteractiveMessageBox interactive = null;
    private int lastButtonPressed = -1;
    private boolean visible = true;
    private ButtonPressedListener buttonPressedListener = null;

    public MessageQueue() {
        this(DEFAULT_TIME_PER_CHAR);
    }

    // OpenMW mwgui/messagebox.cpp:20-25 @ f4bec41 (MessageBoxManager timePerChar from GMST fMessageTimePerChar)
    public MessageQueue(float timePerChar) {
        this.messageBoxSpeed = timePerChar;
    }

    // OpenMW mwgui/messagebox.cpp:97-122 @ f4bec41
    /**
     * Creates a timed box lasting resolved-length * timePerChar.
     * Static boxes take the static slot and never expire in
     * onFrame. Over 3 boxes the oldest is evicted; if that
     * evicts the static box the Java slot clears (OpenMW keeps
     * a dangling pointer there). Length counts Unicode code
     * points, matching MyGUI UString length.
     */
    public void createMessageBox(String message, boolean stat) {
        Objects.requireNonNull(message, "message");
        MessageBox box = new MessageBox(message);
        box.currentTime = 0f;
        box.maxTime = message.codePointCount(0, message.length()) * messageBoxSpeed;
        if (stat) {
            staticMessageBox = box;
        }
        box.visible = visible;
        messageBoxes.add(box);
        if (messageBoxes.size() > 3) {
            MessageBox evicted = messageBoxes.remove(0);
            if (evicted == staticMessageBox) {
                staticMessageBox = null;
            }
        }
    }

    public void createMessageBox(String message) {
        createMessageBox(message, false);
    }

    public void staticMessageBox(String message) {
        createMessageBox(message, true);
    }

    // OpenMW mwgui/messagebox.cpp:65-95 @ f4bec41
    /**
     * Ages timed boxes (static exempt), then transfers a marked
     * interactive result into the pressed-button slot and clears
     * the request. The OpenMW input-mode change on transfer has
     * no Java counterpart and is left to the integrator.
     */
    public void onFrame(float frameDuration) {
        for (Iterator<MessageBox> it = messageBoxes.iterator(); it.hasNext();) {
            MessageBox box = it.next();
            box.currentTime += frameDuration;
            if (box.currentTime >= box.maxTime && box != staticMessageBox) {
                it.remove();
            }
        }
        if (interactive != null && interactive.markedToDelete) {
            lastButtonPressed = interactive.readPressedButton();
            interactive = null;
        }
    }

    // OpenMW mwgui/messagebox.cpp:124-128 @ f4bec41
    public void removeStaticMessageBox() {
        removeMessageBox(staticMessageBox);
        staticMessageBox = null;
    }

    // OpenMW mwgui/messagebox.cpp:130-144 @ f4bec41
    /**
     * Replaces any pending interactive request (OpenMW logs a
     * warning and hides the old one), resets the result slot to
     * -1, and always returns true.
     */
    public boolean createInteractiveMessageBox(String message, List<String> buttons, boolean immediate, int defaultFocus) {
        Objects.requireNonNull(message, "message");
        interactive = new InteractiveMessageBox(message, buttons, immediate, defaultFocus);
        lastButtonPressed = -1;
        return true;
    }

    public boolean createInteractiveMessageBox(String message, List<String> buttons) {
        return createInteractiveMessageBox(message, buttons, false, -1);
    }

    // OpenMW mwgui/messagebox.cpp:146-149 @ f4bec41
    public boolean isInteractiveMessageBox() {
        return interactive != null;
    }

    public InteractiveMessageBox getInteractiveMessageBox() {
        return interactive;
    }

    // OpenMW mwgui/messagebox.cpp:151-162 @ f4bec41 (identity search)
    public boolean removeMessageBox(MessageBox box) {
        for (Iterator<MessageBox> it = messageBoxes.iterator(); it.hasNext();) {
            if (it.next() == box) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    // OpenMW mwgui/messagebox.cpp:32-35 @ f4bec41
    public int getMessagesCount() {
        return messageBoxes.size();
    }

    /** Snapshot of active boxes in queue order (OpenMW returns the live list). */
    public List<MessageBox> getActiveMessageBoxes() {
        return List.copyOf(messageBoxes);
    }

    /** The static box message, or null when no static box is slotted. */
    public String getStaticMessage() {
        return staticMessageBox == null ? null : staticMessageBox.getMessage();
    }

    // OpenMW mwgui/messagebox.cpp:37-49 @ f4bec41
    public void clear() {
        interactive = null;
        messageBoxes.clear();
        staticMessageBox = null;
        lastButtonPressed = -1;
    }

    // OpenMW mwgui/messagebox.cpp:51-58 @ f4bec41
    public void resetInteractiveMessageBox() {
        interactive = null;
    }

    // OpenMW mwgui/messagebox.cpp:169-175 @ f4bec41
    public int readPressedButton(boolean reset) {
        int pressed = lastButtonPressed;
        if (reset) {
            lastButtonPressed = -1;
        }
        return pressed;
    }

    // OpenMW mwgui/windowmanagerimp.cpp:850-853 @ f4bec41 (delegates with manager default reset=true)
    public int readPressedButton() {
        return readPressedButton(true);
    }

    // OpenMW mwgui/messagebox.cpp:60-63 @ f4bec41
    public void setLastButtonPressed(int index) {
        lastButtonPressed = index;
    }

    public void setButtonPressedListener(ButtonPressedListener listener) {
        this.buttonPressedListener = listener;
    }

    // OpenMW mwgui/messagebox.hpp:53-57 @ f4bec41 (fires once, then clears)
    public void onButtonPressed(int button) {
        if (buttonPressedListener != null) {
            buttonPressedListener.onButtonPressed(button);
            buttonPressedListener = null;
        }
    }

    // OpenMW mwgui/messagebox.cpp:177-182 @ f4bec41
    public void setVisible(boolean value) {
        visible = value;
        for (MessageBox box : messageBoxes) {
            box.visible = value;
        }
    }

    // OpenMW mwgui/messagebox.cpp:425-445 @ f4bec41 (buttonActivated, by index)
    /**
     * Activates an interactive button by index: marks the
     * request for deletion first (an out-of-range index still
     * marks, with the pressed value unchanged, as a widget OpenMW
     * cannot find does), records the press, fires the one-shot
     * listener, and in immediate mode also stores the result
     * slot now. Non-immediate results transfer in onFrame.
     */
    public void pressButton(int index) {
        if (interactive == null) {
            return;
        }
        interactive.markedToDelete = true;
        if (index < 0 || index >= interactive.buttons.size()) {
            return;
        }
        interactive.buttonPressed = index;
        onButtonPressed(interactive.buttonPressed);
        if (!interactive.immediate) {
            return;
        }
        lastButtonPressed = interactive.buttonPressed;
    }

    // OpenMW mwgui/windowmanagerimp.cpp:822-833 @ f4bec41
    /**
     * Dialogue routing for one message: in dialogue mode with
     * mode != Never the message goes to the dialogue sink;
     * otherwise with mode != Only it becomes a timed box. A null
     * mode means IfPossible (the OpenMW default argument); a null
     * sink in dialogue mode drops the message. OpenMW resolves
     * tags on the dialogue branch; Java passes the string as-is.
     */
    public void messageBox(String message, ShowInDialogueMode mode, boolean inDialogueMode, Consumer<String> dialogueSink) {
        ShowInDialogueMode effectiveMode = mode == null ? ShowInDialogueMode.IfPossible : mode;
        if (inDialogueMode && effectiveMode != ShowInDialogueMode.Never) {
            if (dialogueSink != null) {
                dialogueSink.accept(message);
            }
        } else if (effectiveMode != ShowInDialogueMode.Only) {
            createMessageBox(message, false);
        }
    }

    public void messageBox(String message) {
        messageBox(message, ShowInDialogueMode.IfPossible, false, null);
    }

    // OpenMW mwgui/windowmanagerimp.cpp:835-838 @ f4bec41
    public void scheduleMessageBox(String message, ShowInDialogueMode mode) {
        Objects.requireNonNull(message, "message");
        scheduled.add(new Scheduled(message, mode == null ? ShowInDialogueMode.IfPossible : mode));
    }

    public void scheduleMessageBox(String message) {
        scheduleMessageBox(message, ShowInDialogueMode.IfPossible);
    }

    // OpenMW mwgui/windowmanagerimp.cpp:2597-2603 @ f4bec41
    /** Dispatches scheduled messages in order through messageBox, then clears the schedule. Single-threaded here (OpenMW ScopeGuarded lock dropped). */
    public void handleScheduledMessageBoxes(boolean inDialogueMode, Consumer<String> dialogueSink) {
        List<Scheduled> pending = new ArrayList<>(scheduled);
        for (Scheduled entry : pending) {
            messageBox(entry.message(), entry.mode(), inDialogueMode, dialogueSink);
        }
        scheduled.clear();
    }

    public void handleScheduledMessageBoxes() {
        handleScheduledMessageBoxes(false, null);
    }

    /** Java-only pending-schedule depth for tests and the integrator. */
    public int scheduledCount() {
        return scheduled.size();
    }
}
