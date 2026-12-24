package io.github.sosgames.engine.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MessageQueue cases hand-computed from messagebox.cpp and the
 * windowmanagerimp.cpp routing/drain functions. Speed 0.05
 * matches DEFAULT_TIME_PER_CHAR (GMST fMessageTimePerChar).
 */
class MessageQueueTest {
    private static final float EPS = 0.000001f;

    private static List<String> messages(MessageQueue queue) {
        List<String> result = new ArrayList<>();
        for (MessageQueue.MessageBox box : queue.getActiveMessageBoxes()) {
            result.add(box.getMessage());
        }
        return result;
    }

    @Test
    void timedBoxExpiresAtLengthTimesSpeed() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createMessageBox("abcd", false);
        // maxTime = 4 code points * 0.05 = 0.2s (messagebox.cpp:102).
        assertEquals(1, queue.getMessagesCount());
        assertEquals(0.2f, queue.getActiveMessageBoxes().get(0).getMaxTime(), EPS);
        queue.onFrame(0.1f); // current 0.1 < 0.2: survives.
        assertEquals(1, queue.getMessagesCount());
        queue.onFrame(0.1f); // current 0.1+0.1=0.2 >= maxTime: erased (cpp:69-73).
        assertEquals(0, queue.getMessagesCount());
    }

    @Test
    void lengthCountsCodePointsNotUtf16Units() {
        MessageQueue queue = new MessageQueue(0.05f);
        // "a" + U+1F600 + "b": 3 code points * 0.05 = 0.15 (UTF-16 length would give 4*0.05=0.2).
        queue.createMessageBox("a\uD83D\uDE00b", false);
        assertEquals(0.15f, queue.getActiveMessageBoxes().get(0).getMaxTime(), EPS);
    }

    @Test
    void staticBoxNeverExpiresAndRemovesCleanly() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.staticMessageBox("abcd");
        queue.onFrame(10f); // far past maxTime 0.2, but static is exempt (cpp:70).
        assertEquals(1, queue.getMessagesCount());
        assertEquals("abcd", queue.getStaticMessage());
        queue.removeStaticMessageBox();
        assertEquals(0, queue.getMessagesCount());
        assertNull(queue.getStaticMessage());
        queue.removeStaticMessageBox(); // second removal is a no-op miss.
        assertEquals(0, queue.getMessagesCount());
    }

    @Test
    void fourthBoxEvictsOldest() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createMessageBox("m1", false);
        queue.createMessageBox("m2", false);
        queue.createMessageBox("m3", false);
        queue.createMessageBox("m4", false);
        // Size capped at 3 by erasing begin (cpp:111-114): [m2,m3,m4].
        assertEquals(List.of("m2", "m3", "m4"), messages(queue));
    }

    @Test
    void staticEvictionClearsStaticSlot() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.staticMessageBox("s1");
        queue.createMessageBox("m1", false);
        queue.createMessageBox("m2", false);
        queue.createMessageBox("m3", false);
        // Fourth push evicts s1 (the oldest); Java clears the slot OpenMW leaves dangling.
        assertEquals(List.of("m1", "m2", "m3"), messages(queue));
        assertNull(queue.getStaticMessage());
    }

    @Test
    void scheduledDrainOutsideDialogueSkipsOnlyMode() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.scheduleMessageBox("A", MessageQueue.ShowInDialogueMode.IfPossible);
        queue.scheduleMessageBox("B", MessageQueue.ShowInDialogueMode.Only);
        queue.scheduleMessageBox("C", MessageQueue.ShowInDialogueMode.Never);
        assertEquals(3, queue.scheduledCount());
        queue.handleScheduledMessageBoxes(false, null);
        // Not in dialogue: IfPossible->box, Only->dropped (else-if mode!=Only fails), Never->box (cpp:829-832).
        assertEquals(List.of("A", "C"), messages(queue));
        assertEquals(0, queue.scheduledCount());
    }

    @Test
    void scheduledDrainInDialogueRoutesToSink() {
        MessageQueue queue = new MessageQueue(0.05f);
        List<String> sink = new ArrayList<>();
        queue.scheduleMessageBox("D", MessageQueue.ShowInDialogueMode.IfPossible);
        queue.scheduleMessageBox("E", MessageQueue.ShowInDialogueMode.Only);
        queue.scheduleMessageBox("F", MessageQueue.ShowInDialogueMode.Never);
        queue.handleScheduledMessageBoxes(true, sink::add);
        // In dialogue: IfPossible->sink, Only->sink (mode!=Never), Never->box via else-if (cpp:824-832).
        assertEquals(List.of("D", "E"), sink);
        assertEquals(List.of("F"), messages(queue));
    }

    @Test
    void directMessageBoxDefaultsToIfPossibleBox() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.messageBox("hello");
        assertEquals(List.of("hello"), messages(queue));
        queue.messageBox("only", MessageQueue.ShowInDialogueMode.Only, false, null);
        assertEquals(List.of("hello"), messages(queue)); // Only outside dialogue drops.
    }

    @Test
    void nonImmediateResultTransfersOnFrame() {
        MessageQueue queue = new MessageQueue(0.05f);
        assertTrue(queue.createInteractiveMessageBox("Pick?", List.of("Yes", "No"), false, 1));
        assertTrue(queue.isInteractiveMessageBox());
        assertEquals(-1, queue.readPressedButton(false));
        queue.pressButton(1);
        assertTrue(queue.getInteractiveMessageBox().isMarkedToDelete());
        // Non-immediate: slot updates only when onFrame consumes the marked box (cpp:87-94).
        assertEquals(-1, queue.readPressedButton(false));
        assertTrue(queue.isInteractiveMessageBox());
        queue.onFrame(0f);
        assertFalse(queue.isInteractiveMessageBox());
        assertEquals(1, queue.readPressedButton(false));
        assertEquals(1, queue.readPressedButton()); // manager default reset=true on this read.
        assertEquals(-1, queue.readPressedButton());
    }

    @Test
    void immediateResultStoresSlotAtPress() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createInteractiveMessageBox("Pick?", List.of("Yes", "No"), true, -1);
        queue.pressButton(0);
        // Immediate path sets lastButtonPressed at press time (cpp:438), box clears next frame.
        assertEquals(0, queue.readPressedButton(false));
        assertTrue(queue.isInteractiveMessageBox());
        queue.onFrame(0f);
        assertFalse(queue.isInteractiveMessageBox());
        assertEquals(0, queue.readPressedButton(false));
    }

    @Test
    void replacingPendingInteractiveResetsSlot() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createInteractiveMessageBox("First?", List.of("A"), false, -1);
        queue.setLastButtonPressed(3);
        queue.createInteractiveMessageBox("Second?", List.of("B"), false, -1);
        // Replacement hides the old box and resets the slot to -1 (cpp:133-141).
        assertEquals("Second?", queue.getInteractiveMessageBox().getMessage());
        assertEquals(-1, queue.readPressedButton(false));
        // resetInteractiveMessageBox drops the request without touching the slot (cpp:51-58).
        queue.setLastButtonPressed(2);
        queue.resetInteractiveMessageBox();
        assertFalse(queue.isInteractiveMessageBox());
        assertEquals(2, queue.readPressedButton(false));
    }

    @Test
    void buttonListenerFiresOnce() {
        MessageQueue queue = new MessageQueue(0.05f);
        List<Integer> heard = new ArrayList<>();
        queue.setButtonPressedListener(heard::add);
        queue.createInteractiveMessageBox("Pick?", List.of("Yes", "No"), false, -1);
        queue.pressButton(0);
        queue.pressButton(1); // second press before a frame: listener already cleared (hpp:53-57).
        assertEquals(List.of(0), heard);
        queue.onFrame(0f);
        assertEquals(1, queue.readPressedButton(false)); // latest press wins the transfer.
    }

    @Test
    void outOfRangePressMarksWithUnchangedValue() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createInteractiveMessageBox("Pick?", List.of("Yes", "No"), false, -1);
        queue.pressButton(9);
        // Marked first, then the search fails: pressed stays -1 (cpp:427-444), frame still consumes it.
        assertTrue(queue.getInteractiveMessageBox().isMarkedToDelete());
        assertEquals(-1, queue.getInteractiveMessageBox().readPressedButton());
        queue.onFrame(0f);
        assertFalse(queue.isInteractiveMessageBox());
        assertEquals(-1, queue.readPressedButton(false));
    }

    @Test
    void clearResetsEverything() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createMessageBox("timed", false);
        queue.staticMessageBox("sticky");
        queue.createInteractiveMessageBox("Pick?", List.of("Yes"), false, -1);
        queue.setLastButtonPressed(0);
        queue.clear(); // cpp:37-49.
        assertEquals(0, queue.getMessagesCount());
        assertNull(queue.getStaticMessage());
        assertFalse(queue.isInteractiveMessageBox());
        assertEquals(-1, queue.readPressedButton(false));
    }

    @Test
    void visibilityFlagAppliesToNewAndExistingBoxes() {
        MessageQueue queue = new MessageQueue(0.05f);
        queue.createMessageBox("one", false);
        queue.setVisible(false);
        assertFalse(queue.getActiveMessageBoxes().get(0).isVisible());
        queue.createMessageBox("two", false);
        assertFalse(queue.getActiveMessageBoxes().get(1).isVisible());
        queue.setVisible(true);
        assertTrue(queue.getActiveMessageBoxes().get(0).isVisible());
        assertTrue(queue.getActiveMessageBoxes().get(1).isVisible());
    }
}
