package io.github.sosgames.engine.ui;

import com.badlogic.gdx.scenes.scene2d.Group;

import io.github.sosgames.engine.console.CommandRegistry;
import io.github.sosgames.engine.console.Json;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiConsoleModuleTest {

    @AfterEach
    void unbind() {
        UiProbe.bind(null);
        UiProbe.bindRectStore(null);
    }

    private static CommandRegistry registry() {
        CommandRegistry registry = new CommandRegistry();
        new UiConsoleModule().register(registry);
        return registry;
    }

    private static Json.Obj data(CommandRegistry.Response response) {
        return ((Json.Obj) Json.parse(response.json())).obj("data");
    }

    @Test
    void screensUnboundReportsZeros() {
        Json.Obj data = data(registry().execute("ui.screens"));
        assertFalse(data.bool("bound"));
        assertEquals(0, data.lng("count"));
        assertEquals(0, data.arr("screens").size());
    }

    @Test
    void layoutUnboundReportsNulls() {
        CommandRegistry.Response response = registry().execute("ui.layout inventory");
        Json.Obj data = data(response);
        assertFalse(data.bool("bound"));
        assertEquals("inventory", data.str("screen"));
        assertTrue(response.json().contains("\"rect\":null"), response.json());
        assertTrue(response.json().contains("\"fractions\":null"), response.json());
        assertTrue(response.json().contains("\"stage\":null"), response.json());
        assertFalse(data.bool("tracked"));
    }

    @Test
    void layoutWithoutNameIsUsageError() {
        CommandRegistry.Response response = registry().execute("ui.layout");
        assertFalse(response.ok());
        assertTrue(response.json().contains("usage: ui.layout <screen>"), response.json());
    }

    @Test
    void screensBoundListsBottomToTop() {
        UiStack stack = new UiStack(new Group(), null);
        stack.push(new UiScreen("one", new Group()));
        stack.push(new UiScreen("two", new Group()));
        UiProbe.bind(stack);
        Json.Obj data = data(registry().execute("ui.screens"));
        assertTrue(data.bool("bound"));
        assertEquals(2, data.lng("count"));
        Json.Obj first = (Json.Obj) data.arr("screens").get(0);
        Json.Obj second = (Json.Obj) data.arr("screens").get(1);
        assertEquals("one", first.str("name"));
        assertEquals("two", second.str("name"));
        assertTrue(first.bool("modal"));
        assertFalse(first.bool("pinned"));
        assertTrue(first.bool("visible"));
    }

    @Test
    void layoutBoundWithoutStageUsesLocalBounds() {
        Group root = new Group();
        root.setPosition(10f, 20f);
        root.setSize(400f, 300f);
        UiStack stack = new UiStack(new Group(), null);
        stack.push(new UiScreen("one", root));
        UiProbe.bind(stack);
        UiProbe.bindRectStore(new RectStore() {
            @Override
            public io.github.sosgames.engine.core.WindowRect load(String screenName) {
                return "one".equals(screenName)
                        ? new io.github.sosgames.engine.core.WindowRect(0f, 0f, 1f, 1f) : null;
            }

            @Override
            public void save(String screenName, io.github.sosgames.engine.core.WindowRect rect) {
            }
        });
        CommandRegistry.Response response = registry().execute("ui.layout one");
        Json.Obj data = data(response);
        assertTrue(data.bool("bound"));
        assertEquals(10.0, ((Json.Num) data.obj("rect").get("x")).asDouble(), 0.001);
        assertEquals(20.0, ((Json.Num) data.obj("rect").get("y")).asDouble(), 0.001);
        assertTrue(response.json().contains("\"fractions\":null"), response.json());
        assertTrue(data.bool("tracked"));
    }

    @Test
    void layoutUnknownScreenWhenBoundFails() {
        UiStack stack = new UiStack(new Group(), null);
        stack.push(new UiScreen("one", new Group()));
        UiProbe.bind(stack);
        CommandRegistry.Response response = registry().execute("ui.layout nope");
        assertFalse(response.ok());
        assertTrue(response.json().contains("unknown screen: nope"), response.json());
    }
}
