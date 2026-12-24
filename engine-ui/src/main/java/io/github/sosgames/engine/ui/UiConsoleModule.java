package io.github.sosgames.engine.ui;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;

import io.github.sosgames.engine.console.Command;
import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.CommandResult;
import io.github.sosgames.engine.console.ConsoleModule;
import io.github.sosgames.engine.console.Json;

import java.util.List;

/**
 * Headless UI state commands: ui.screens lists the live
 * stack, ui.layout reports one screen's rect. Both read
 * UiProbe, which the game binds at startup. Unbound reports
 * bound=false with empty or null fields.
 */
public final class UiConsoleModule implements ConsoleModule {

    @Override
    public String id() {
        return "engine-ui";
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    public void register(CommandRegistry registry) {
        registry.register(new ScreensCommand());
        registry.register(new LayoutCommand());
    }

    static Json.Obj describeScreens(UiStack stack) {
        Json.Arr screens = Json.arr();
        int count = 0;
        if (stack != null) {
            for (UiScreen screen : stack.screens()) {
                boolean pinned = stack.isRetained(screen.name());
                screens.add(Json.obj()
                        .put("name", screen.name())
                        .put("visible", screen.root() != null && screen.root().isVisible())
                        .put("pinned", pinned)
                        .put("modal", !pinned));
                count++;
            }
        }
        return Json.obj()
                .put("bound", stack != null)
                .put("count", count)
                .put("screens", screens);
    }

    private static Json.Obj rectObj(float x, float y, float w, float h) {
        return Json.obj().put("x", x).put("y", y).put("w", w).put("h", h);
    }

    private static final class ScreensCommand implements Command {
        @Override
        public String name() {
            return "ui.screens";
        }

        @Override
        public String description() {
            return "Live UI stack: name, visible, pinned, modal per screen, bottom to top";
        }

        @Override
        public CommandResult execute(List<String> args) {
            return CommandResult.ok(describeScreens(UiProbe.stack()));
        }
    }

    private static final class LayoutCommand implements Command {
        @Override
        public String name() {
            return "ui.layout";
        }

        @Override
        public String description() {
            return "One screen's stage rect, fractions from the top-left, stage size, tracked flag";
        }

        @Override
        public CommandResult execute(List<String> args) {
            String screenName = args.isEmpty() ? null : args.get(0);
            if (screenName == null || screenName.isBlank()) {
                return CommandResult.fail("usage: ui.layout <screen>");
            }
            UiStack stack = UiProbe.stack();
            if (stack == null) {
                return CommandResult.ok(Json.obj()
                        .put("bound", false)
                        .put("screen", screenName)
                        .put("rect", Json.nul())
                        .put("fractions", Json.nul())
                        .put("stage", Json.nul())
                        .put("tracked", false));
            }
            UiScreen found = null;
            for (UiScreen screen : stack.screens()) {
                if (screen.name().equals(screenName)) {
                    found = screen;
                    break;
                }
            }
            if (found == null) {
                return CommandResult.fail("unknown screen: " + screenName);
            }
            Actor root = found.root();
            Stage stage = root.getStage();
            float w = root.getWidth();
            float h = root.getHeight();
            float rx;
            float ry;
            Json.Value fractions;
            Json.Value stageInfo;
            if (stage != null) {
                Vector2 origin = root.localToStageCoordinates(new Vector2(0f, 0f));
                rx = origin.x;
                ry = origin.y;
                float sw = stage.getWidth();
                float sh = stage.getHeight();
                fractions = Json.obj()
                        .put("x", sw > 0f ? rx / sw : 0f)
                        .put("y", sh > 0f ? (sh - (ry + h)) / sh : 0f)
                        .put("w", sw > 0f ? w / sw : 0f)
                        .put("h", sh > 0f ? h / sh : 0f);
                stageInfo = Json.obj().put("w", (int) sw).put("h", (int) sh);
            } else {
                rx = root.getX();
                ry = root.getY();
                fractions = Json.nul();
                stageInfo = Json.nul();
            }
            boolean tracked = false;
            RectStore rectStore = UiProbe.rectStore();
            if (rectStore != null) {
                try {
                    tracked = rectStore.load(screenName) != null;
                } catch (RuntimeException ignored) {
                    tracked = false;
                }
            }
            return CommandResult.ok(Json.obj()
                    .put("bound", true)
                    .put("screen", screenName)
                    .put("rect", rectObj(rx, ry, w, h))
                    .put("fractions", fractions)
                    .put("stage", stageInfo)
                    .put("tracked", tracked));
        }
    }
}
