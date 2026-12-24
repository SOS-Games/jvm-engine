package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.UiScreen;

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

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Small debug window with one toggle button per debug overlay.
 * Replaces the old F4/F5/F6/F7/F8/F10 debug keys (owner decision
 * U-8: F5 quicksave and F9 quickload like the original game);
 * opened with F11. Entries come from the app, which owns the
 * overlay actions.
 */
public final class DebugTogglesScreen extends UiScreen {
    /** One toggle row: caption, live on/off state, and the flip action. */
    public record Toggle(String label, BooleanSupplier state, Runnable action) {
    }

    private final Skin skin;
    private final Table window;
    private final Table rows;
    private List<Toggle> toggles = List.of();
    private Runnable closeAction;

    public DebugTogglesScreen(Skin skin, Drawable background, Drawable divider) {
        super("debugtoggles", new Group());
        this.skin = skin;
        window = new Table(skin);
        window.setBackground(background);
        rows = new Table(skin);

        TextButton close = new TextButton("Close", skin);
        close.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                if (closeAction != null) {
                    closeAction.run();
                }
            }
        });

        window.add(new Label("Debug", skin, "title")).align(Align.center).padBottom(2f).row();
        if (divider != null) {
            window.add(new Divider(divider)).fillX().padBottom(6f).row();
        }
        window.add(rows).padBottom(8f).row();
        window.add(close).align(Align.center);
        window.pack();
        ((Group) root()).addActor(window);
        root().setVisible(false);
    }

    public void setToggles(List<Toggle> toggles) {
        this.toggles = toggles == null ? List.of() : List.copyOf(toggles);
        refresh();
    }

    public void setCloseAction(Runnable closeAction) {
        this.closeAction = closeAction;
    }

    /** Rebuild the rows from live state (call on show and after a flip). */
    public void refresh() {
        rows.clear();
        for (Toggle toggle : toggles) {
            TextButton button = new TextButton(buttonCaption(toggle), skin);
            button.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                    toggle.action().run();
                    refresh();
                }
            });
            rows.add(button).fillX().padBottom(4f).row();
        }
        window.pack();
    }

    /** Button caption with live state; pure helper for headless tests. */
    public static String buttonCaption(Toggle toggle) {
        return toggle.label() + (toggle.state().getAsBoolean() ? ": on" : ": off");
    }

    /** Center the pane for this stage size. */
    public void onResize(float stageWidth, float stageHeight) {
        window.pack();
        window.setPosition(stageWidth * 0.5f - window.getWidth() * 0.5f,
            stageHeight * 0.5f - window.getHeight() * 0.5f, Align.bottomLeft);
    }
}
