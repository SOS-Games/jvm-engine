package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.UiScreen;

import io.github.sosgames.engine.ui.Divider;

import io.github.sosgames.engine.ui.ConsoleText;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.List;

/**
 * In-game console window over an injected command runner
 * plus {@code ConsoleText} completion/find: history
 * log, command field (Enter executes, Tab completes), and a
 * search field with next/previous over the history text.
 * MWScript compilation stays an integrator input gap.
 */
// OpenMW mwgui/console.cpp @ f4bec41 (Console widget half)
public final class ConsoleScreen extends UiScreen {
    private final Skin skin;
    private final java.util.function.Function<String, String> commandRunner;
    private final Table window;
    private final Table historyRows;
    private final TextField commandField;
    private final TextField searchField;
    private final Label statusLabel;
    private final List<String> historyLines = new ArrayList<>();
    private final ConsoleText.Finder finder = new ConsoleText.Finder();
    private List<String> commandNames = List.of();
    private boolean caseSensitive = true;
    private boolean regex;

    // OpenMW mwgui/console.cpp @ f4bec41 (Console ctor)
    public ConsoleScreen(Skin skin, Drawable background, Drawable divider) {
        this(skin, background, divider, null);
    }

    /**
     * @param commandRunner runs one console line and returns its
     *                      output text, or null for no execution
     */
    public ConsoleScreen(Skin skin, Drawable background, Drawable divider,
                         java.util.function.Function<String, String> commandRunner) {
        super("console", new Group());
        this.skin = skin;
        this.commandRunner = commandRunner;
        window = new Table(skin);
        window.setBackground(background);
        historyRows = new Table(skin);
        commandField = new TextField("", skin);
        searchField = new TextField("", skin);
        statusLabel = new Label("", skin);

        ScrollPane list = new ScrollPane(historyRows, skin);
        list.setFadeScrollBars(false);
        list.setScrollingDisabled(true, false);
        hoverScrollFocus(list);

        commandField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    executeCommand(commandField.getText());
                    return true;
                }
                if (keycode == Input.Keys.TAB) {
                    completeCommand();
                    return true;
                }
                return false;
            }
        });
        searchField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    findNext();
                    return true;
                }
                return false;
            }
        });

        TextButton nextButton = new TextButton("Next", skin);
        nextButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                findNext();
            }
        });
        TextButton prevButton = new TextButton("Prev", skin);
        prevButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                findPrevious();
            }
        });
        TextButton caseButton = new TextButton("Case: on", skin);
        caseButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                caseSensitive = !caseSensitive;
                caseButton.setText(caseSensitive ? "Case: on" : "Case: off");
                applySearchTerm();
            }
        });
        TextButton regexButton = new TextButton("Regex: off", skin);
        regexButton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                regex = !regex;
                regexButton.setText(regex ? "Regex: on" : "Regex: off");
                applySearchTerm();
            }
        });
        TextButton close = new TextButton("Close", skin);
        close.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                root().setVisible(false);
            }
        });

        Table searchRow = new Table();
        searchRow.add(searchField).width(180f).padRight(6f);
        searchRow.add(prevButton).padRight(6f);
        searchRow.add(nextButton).padRight(6f);
        searchRow.add(caseButton).padRight(6f);
        searchRow.add(regexButton);

        window.add(new Label("Console", skin, "title")).align(Align.center).padBottom(2f).row();
        if (divider != null) {
            window.add(new Divider(divider)).fillX().padBottom(6f).row();
        }
        window.add(list).width(460f).height(240f).padBottom(6f).row();
        window.add(commandField).width(460f).padBottom(6f).row();
        window.add(searchRow).padBottom(6f).row();
        window.add(statusLabel).align(Align.left).expandX().padRight(8f);
        window.add(close).align(Align.center);
        window.pack();
        ((Group) root()).addActor(window);
        root().setVisible(false);
    }

    /** Command names for completion (integrator fills from the console registry). */
    public void setCommandNames(List<String> names) {
        this.commandNames = names == null ? List.of() : names;
    }

    /** Show the console and focus the command field. */
    public void show() {
        window.pack();
        root().setVisible(true);
        if (commandField.getStage() != null) {
            commandField.getStage().setKeyboardFocus(commandField);
        }
    }

    /** Append lines to the history log. */
    public void appendHistory(String line) {
        historyLines.add(line == null ? "" : line);
        historyRows.add(new Label(line, skin)).align(Align.left).row();
        window.pack();
    }

    /** Full history text the finder searches. */
    public String historyText() {
        return String.join("\n", historyLines);
    }

    /** Run one line through the injected command runner and echo the result. */
    // OpenMW mwgui/console.cpp @ f4bec41 (Console::execute equivalent)
    public void executeCommand(String line) {
        String trimmed = line == null ? "" : line.trim();
        appendHistory("> " + trimmed);
        if (!trimmed.isEmpty()) {
            String output = commandRunner != null ? commandRunner.apply(trimmed) : null;
            if (output != null && !output.isEmpty()) {
                for (String outLine : output.split("\n")) {
                    appendHistory(outLine);
                }
            }
        }
        commandField.setText("");
    }

    /** Tab completion via ConsoleText.complete. */
    // OpenMW mwgui/console.cpp:636 @ f4bec41 (complete)
    public void completeCommand() {
        ConsoleText.Completion completion = ConsoleText.complete(commandField.getText(), commandNames);
        commandField.setText(completion.output());
        for (String match : completion.matches()) {
            appendHistory(match);
        }
    }

    private void applySearchTerm() {
        finder.setSearchTerm(searchField.getText(), caseSensitive, regex);
    }

    /** Find the next occurrence; reports its index in the status line. */
    // OpenMW mwgui/console.cpp:459 @ f4bec41 (findNext equivalent)
    public void findNext() {
        applySearchTerm();
        int[] hit = finder.findNext(historyText());
        statusLabel.setText(hit[0] < 0 ? "Not found" : "Found at " + hit[0]);
    }

    /** Find the previous occurrence. */
    // OpenMW mwgui/console.cpp:464 @ f4bec41 (findPrevious equivalent)
    public void findPrevious() {
        applySearchTerm();
        int[] hit = finder.findPrevious(historyText());
        statusLabel.setText(hit[0] < 0 ? "Not found" : "Found at " + hit[0]);
    }

    /** Put keyboard focus in the command field (called after push). */
    public void focusCommandField() {
        var stage = root().getStage();
        if (stage != null) {
            stage.setKeyboardFocus(commandField);
        }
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
