package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.Divider;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

/**
 * Modal count picker (slider + numeric field), ported from OpenMW
 * {@code CountDialog} (countdialog.cpp:14-97, countdialog.hpp @ f4bec41).
 * Canonical for the batch (plan Section 2.1): the character chunk's
 * slider+numeric clamp semantics fold in as {@link #clampCount}.
 * OpenMW reads the slider position for the OK count (:76); Java reads
 * the same slider, kept in sync with the edit box both ways (:89-97).
 */
public final class CountDialog extends UiScreen {
    public interface Listener {
        /** eventOkClicked (countdialog.hpp:20-23): chosen count, 1..max. */
        void onOkClicked(int count);

        /** Cancel pressed. OpenMW only hides (:67-70); Java reports it too. */
        void onCancelClicked();
    }

    private final Table window;
    private final Label itemText;
    private final Label labelText;
    private final Slider slider;
    private final TextField itemEdit;
    private int maxCount = 1;
    private boolean syncing;
    private Listener listener;

    /**
     * Slider+numeric clamp shared with the character chunk (plan
     * Section 2.1): countdialog.cpp:62 clamps setCount into
     * {@code [1, scrollRange]}; a range under 1 still yields 1 (the C++
     * std::clamp UB case never occurs because openCountDialog is only
     * called with counts above 1). The character draft's numeric-field
     * clamp is the same interval.
     */
    public static int clampCount(int count, int maxCount) {
        int max = Math.max(1, maxCount);
        return Math.max(1, Math.min(max, count));
    }

    // OpenMW countdialog.cpp:14-33 @ f4bec41 (CountDialog ctor);
    // controller buttons (:31-32, :99-115) are SKIPPED controller glue.
    public CountDialog(Skin skin, Drawable background, Drawable divider) {
        super("count", new Group());
        window = new Table(skin);
        window.setBackground(background);
        itemText = new Label("", skin);
        labelText = new Label("", skin);
        slider = new Slider(0f, 0f, 1f, false, skin);
        itemEdit = new TextField("", skin);

        TextButton okButton = new TextButton("OK", skin);
        okButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                onOkButtonClicked();
            }
        });
        TextButton cancelButton = new TextButton("Cancel", skin);
        cancelButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                onCancelButtonClicked();
            }
        });
        // onEditValueChanged (:89-92) and onSliderMoved (:94-97).
        itemEdit.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                onEditValueChanged();
            }
        });
        slider.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                onSliderMoved();
            }
        });
        // Enter accepts, duplicating the OK button (:28-29, :81-87).
        itemEdit.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    onOkButtonClicked();
                    return true;
                }
                return false;
            }
        });

        Table buttons = new Table();
        buttons.add(okButton).padRight(8f);
        buttons.add(cancelButton);

        window.add(labelText).align(Align.center).padBottom(4f).row();
        if (divider != null) {
            window.add(new Divider(divider)).fillX().padBottom(6f).row();
        }
        window.add(itemText).align(Align.center).padBottom(6f).row();
        window.add(slider).width(220f).padBottom(6f).row();
        window.add(itemEdit).width(80f).align(Align.center).padBottom(8f).row();
        window.add(buttons).align(Align.center);
        window.pack();
        ((Group) root()).addActor(window);
        root().setVisible(false);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Place the window's bottom-left corner (preview mode). */
    public void placeWindow(float x, float y) {
        window.setPosition(x, y);
    }

    // OpenMW countdialog.cpp:35-58 @ f4bec41 (openCountDialog). The C++
    // centers on the view and sizes to the item text (:41-48); Java packs
    // and centering happens in onResize. Keyboard focus goes to the edit
    // box (:50-51) when the stage exists.
    public void openCountDialog(String item, String message, int maxCount) {
        root().setVisible(true);
        labelText.setText(message == null ? "" : message);
        this.maxCount = Math.max(1, maxCount);
        slider.setRange(0f, this.maxCount - 1f);
        slider.setStepSize(1f);
        itemText.setText(item == null ? "" : item);
        slider.setValue(this.maxCount - 1f);
        itemEdit.setText(Integer.toString(this.maxCount));
        if (window.getStage() != null) {
            window.getStage().setKeyboardFocus(itemEdit);
        }
        window.pack();
    }

    // OpenMW countdialog.cpp:60-65 @ f4bec41 (setCount).
    public void setCount(int count) {
        int clamped = clampCount(count, maxCount);
        slider.setValue(clamped - 1f);
        itemEdit.setText(Integer.toString(clamped));
    }

    /** Current picker value: slider position + 1, as the OK handler reads it (:76). */
    public int currentCount() {
        return clampCount((int) slider.getValue() + 1, maxCount);
    }

    public int maxCount() {
        return maxCount;
    }

    // OpenMW countdialog.cpp:67-70 @ f4bec41 (onCancelButtonClicked).
    private void onCancelButtonClicked() {
        root().setVisible(false);
        if (listener != null) {
            listener.onCancelClicked();
        }
    }

    // OpenMW countdialog.cpp:72-77 @ f4bec41 (onOkButtonClicked). The order
    // matters: hide first so event tooltips reappear, then report.
    private void onOkButtonClicked() {
        root().setVisible(false);
        if (listener != null) {
            listener.onOkClicked(currentCount());
        }
    }

    // OpenMW countdialog.cpp:89-92 @ f4bec41 (onEditValueChanged).
    private void onEditValueChanged() {
        if (syncing) {
            return;
        }
        int value = parseCount(itemEdit.getText());
        syncing = true;
        slider.setValue(clampCount(value, maxCount) - 1f);
        syncing = false;
    }

    // OpenMW countdialog.cpp:94-97 @ f4bec41 (onSliderMoved).
    private void onSliderMoved() {
        if (syncing) {
            return;
        }
        syncing = true;
        itemEdit.setText(Integer.toString(currentCount()));
        syncing = false;
    }

    private static int parseCount(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (RuntimeException e) {
            return 1;
        }
    }

    /** Center the pane for this stage size. */
    public void onResize(float stageWidth, float stageHeight) {
        window.pack();
        window.setPosition(stageWidth * 0.5f - window.getWidth() * 0.5f,
            stageHeight * 0.5f - window.getHeight() * 0.5f, Align.bottomLeft);
    }
}
