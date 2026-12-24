package io.github.sosgames.engine.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

/**
 * Text input prompt (OpenMW TextInputDialog): a label, one
 * single-line edit, and an OK button whose caption switches to
 * Next on request. Empty input reports through
 * {@link Listener#onEmptyInput()} (OpenMW shows the
 * sNotifyMessage37 message box there) and refocuses the edit;
 * non-empty input, by OK click or Enter, reports through
 * {@link Listener#onDone(String)} with the integrator popping
 * the screen from there. GMST captions (sOK/sNext) are injected
 * by the caller. The edit holds keyboard focus on open.
 */
public final class TextInputDialog extends UiScreen {

    /** Finish reporting; the integrator pops the screen from onDone. */
    public interface Listener {
        /** OK accepted with this text. */
        void onDone(String text);

        /** OK pressed with empty input: show the empty-input message. */
        void onEmptyInput();
    }

    private final Table window;
    private final Label label;
    private final TextField textEdit;
    private final TextButton okButton;
    private Listener listener;
    private boolean done;
    private boolean nextShown;
    private String okCaption = "OK";
    private String nextCaption = "Next";

    // OpenMW mwgui/textinput.cpp:15-32 @ f4bec41
    public TextInputDialog(Skin skin, Drawable background) {
        super("textinput", new Group());
        window = new Table(skin);
        window.setBackground(background);

        label = new Label("", skin);
        textEdit = new TextField("", skin);
        textEdit.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    onTextAccepted();
                    return true;
                }
                return false;
            }
        });

        okButton = new TextButton(okCaption, skin);
        okButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                onOkClicked();
            }
        });

        window.add(label).align(Align.left).padBottom(6f).row();
        window.add(textEdit).width(320f).padBottom(8f).row();
        window.add(okButton).align(Align.center);
        window.pack();
        ((Group) root()).addActor(window);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Injects the sOK/sNext captions and reapplies the current mode. */
    public void setButtonCaptions(String okCaption, String nextCaption) {
        this.okCaption = okCaption == null ? "OK" : okCaption;
        this.nextCaption = nextCaption == null ? "Next" : nextCaption;
        okButton.setText(nextShown ? this.nextCaption : this.okCaption);
    }

    // OpenMW mwgui/textinput.cpp:34-45 @ f4bec41
    public void setNextButtonShow(boolean shown) {
        nextShown = shown;
        okButton.setText(shown ? nextCaption : okCaption);
    }

    // OpenMW mwgui/textinput.cpp:47-50 @ f4bec41
    public void setTextLabel(String text) {
        label.setText(text == null ? "" : text);
    }

    public String getTextLabel() {
        return label.getText().toString();
    }

    // OpenMW mwgui/textinput.cpp:80-83 @ f4bec41
    public String getTextInput() {
        return textEdit.getText();
    }

    // OpenMW mwgui/textinput.cpp:85-88 @ f4bec41
    public void setTextInput(String text) {
        textEdit.setText(text == null ? "" : text);
    }

    // OpenMW mwgui/textinput.cpp:52-57 @ f4bec41
    @Override
    public void onEnter() {
        focusTextEdit();
    }

    private void focusTextEdit() {
        if (textEdit.getStage() != null) {
            textEdit.getStage().setKeyboardFocus(textEdit);
        }
    }

    // OpenMW mwgui/textinput.cpp:61-70 @ f4bec41
    private void onOkClicked() {
        if (textEdit.getText().isEmpty()) {
            if (listener != null) {
                listener.onEmptyInput();
            }
            focusTextEdit();
        } else {
            done = true;
            if (listener != null) {
                listener.onDone(textEdit.getText());
            }
        }
    }

    // OpenMW mwgui/textinput.cpp:72-78 @ f4bec41 (Enter accepts; repeat dispatch is libGDX's)
    private void onTextAccepted() {
        onOkClicked();
    }

    /**
     * OpenMW exit() always refuses (textinput.hpp:20); here the
     * refusal lasts until a successful OK, so the integrator can
     * pop from inside onDone while Esc stays vetoed before it.
     */
    @Override
    public boolean canExit() {
        return done;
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

    public TextField getTextField() {
        return textEdit;
    }

    // OpenMW mwgui/textinput.cpp:90-100 @ f4bec41 (accepted stub: no gamepad in Java)
    /**
     * Controller-button extension point. OpenMW accepts the A
     * button as OK (with a Menu Click sound); signalled here only
     * as a no-op so a future gamepad layer can wire it.
     */
    public boolean onControllerButtonEvent(int sdlButton) {
        return false;
    }
}
