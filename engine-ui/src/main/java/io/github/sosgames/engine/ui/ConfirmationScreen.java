package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.Divider;

import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

/**
 * Standalone OK/Cancel confirmation modal. Kept thin and
 * self-contained (plan Section 2.2): the stage-4 integrator
 * may bridge it to the plumbing modal stack. Results go out
 * through {@link Listener} only.
 */
// OpenMW mwgui/confirmationdialog.cpp @ f4bec41 (ConfirmationDialog)
public final class ConfirmationScreen extends UiScreen {
    public interface Listener {
        /** OK ("Yes") pressed. */
        void onOk();

        /** Cancel ("No") pressed. */
        void onCancel();
    }

    private final Table window;
    private final Label messageLabel;
    private Listener listener;

    // OpenMW mwgui/confirmationdialog.cpp @ f4bec41 (ConfirmationDialog::askForConfirmation)
    public ConfirmationScreen(Skin skin, Drawable background, Drawable divider) {
        super("confirmation", new Group());
        window = new Table(skin);
        window.setBackground(background);
        messageLabel = new Label("", skin);

        TextButton okButton = new TextButton("OK", skin);
        okButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                root().setVisible(false);
                if (listener != null) {
                    listener.onOk();
                }
            }
        });
        TextButton cancelButton = new TextButton("Cancel", skin);
        cancelButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                root().setVisible(false);
                if (listener != null) {
                    listener.onCancel();
                }
            }
        });

        Table buttons = new Table();
        buttons.add(okButton).padRight(8f);
        buttons.add(cancelButton);

        window.add(messageLabel).align(Align.center).padBottom(4f).row();
        if (divider != null) {
            window.add(new Divider(divider)).fillX().padBottom(8f).row();
        }
        window.add(buttons).align(Align.center);
        window.pack();
        ((Group) root()).addActor(window);
        root().setVisible(false);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Show the prompt. OpenMW askForConfirmation blocks; Java reports via listener. */
    // OpenMW mwgui/confirmationdialog.cpp @ f4bec41 (askForConfirmation)
    public void askForConfirmation(String message) {
        messageLabel.setText(message == null ? "" : message);
        window.pack();
        root().setVisible(true);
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
}
