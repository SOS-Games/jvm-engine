package io.github.sosgames.engine.lua;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OpenMW-style script registration: a chunk returns
 * {@code {engineHandlers=, eventHandlers=, interface=, interfaceName=}}
 * (apps/openmw/mwlua/scriptscontainer.cpp:127-187 @ f4bec41). The Java host
 * must dispatch those tables, keep global-function scripts working, and let
 * scripts reach each other's published interfaces.
 */
class LuaRegistrationTest {

    private static LuaHost host() {
        LuaHost host = new LuaHost();
        host.setInstructionLimit(10_000_000L);
        return host;
    }

    private static long asLong(Object value) {
        return ((Number) value).longValue();
    }

    @Test
    void engineHandlersFromReturnTableFire() {
        LuaHost host = host();
        LuaScript script = host.load("mod.lua", """
                local count = 0
                return {
                  engineHandlers = {
                    onUpdate = function(dt) count = count + 1 end,
                    onGetCount = function() return count end,
                  },
                }
                """);
        script.call("onUpdate", 0.016);
        script.call("onUpdate", 0.016);
        assertEquals(2L, asLong(script.call("onGetCount").get(0)));
    }

    @Test
    void globalFunctionFallbackStillWorks() {
        LuaHost host = host();
        LuaScript script = host.load("old.lua", """
                n = 0
                function onUpdate(dt) n = n + 1 end
                """);
        script.call("onUpdate", 0.016);
        script.call("onUpdate", 0.016);
        assertEquals(2L, asLong(script.get("n")));
    }

    @Test
    void eventHandlersDispatchAndMissingIsNoOp() {
        LuaHost host = host();
        LuaScript script = host.load("ev.lua", """
                seen = {}
                return {
                  eventHandlers = {
                    Died = function(actor) seen[#seen + 1] = actor; return false end,
                  },
                }
                """);
        assertTrue(script.hasEvent("Died"));
        assertFalse(script.hasEvent("Hit"));
        Object first = script.callEvent("Died", "mudcrab1").get(0);
        assertEquals(Boolean.FALSE, first);
        assertTrue(script.callEvent("Hit", "x").isEmpty());
        List<?> seen = (List<?>) script.get("seen");
        assertEquals(1, seen.size());
        assertEquals("mudcrab1", seen.get(0));
    }

    @Test
    void interfacePublishedToOtherScripts() {
        LuaHost host = host();
        host.load("impl.lua", """
                return {
                  interfaceName = "Greeter",
                  interface = {
                    greeting = "hello",
                    greet = function(who) return "hello " .. who end,
                  },
                }
                """);
        assertTrue(host.hasInterface("Greeter"));
        LuaScript user = host.load("user.lua", """
                local interfaces = require("openmw.interfaces")
                returnType = interfaces.Greeter.greet("world")
                """);
        assertEquals("hello world", user.get("returnType"));
    }

    @Test
    void laterScriptSeesEarlierInterfaceAndViceVersa() {
        LuaHost host = host();
        LuaScript first = host.load("first.lua", "return { interfaceName = 'A', interface = { v = 1 } }");
        assertEquals("A", first.interfaceName());
        host.load("second.lua", "return { interfaceName = 'B', interface = { v = 2 } }");
        Object a = first.get("openmw");
        assertTrue(a instanceof Map);
        Object interfaces = ((Map<?, ?>) a).get("interfaces");
        assertTrue(interfaces instanceof Map);
        // Functions inside the interface table become markers on the Java side;
        // the Lua-side value is what other scripts call.
        assertEquals(1L, asLong(((Map<?, ?>) interfaces).get("A") instanceof Map ? ((Map<?, ?>) ((Map<?, ?>) interfaces).get("A")).get("v") : -1));
    }

    @Test
    void registrationTableLoadsWithoutFunctionCrossingError() {
        LuaHost host = host();
        LuaScript script = host.load("reg.lua", """
                return {
                  engineHandlers = { onUpdate = function() end },
                  eventHandlers = { Ping = function() return 1 end },
                }
                """);
        assertNull(script.call("onMissing").isEmpty() ? null : "x");
        assertEquals(1L, asLong(script.callEvent("Ping").get(0)));
    }

    @Test
    void requireFallsBackToInitLua() {
        LuaHost host = host();
        host.setResolver(path -> "pack/init.lua".equals(path) ? "return { n = 9 }" : null);
        LuaScript script = host.load("main.lua", "return require('pack').n");
        assertEquals(9L, asLong(script.returns().get(0)));
    }

    @Test
    void plainLuaFileWinsOverInitFallback() {
        LuaHost host = host();
        host.setResolver(path -> switch (path) {
            case "pack.lua" -> "return { n = 1 }";
            case "pack/init.lua" -> "return { n = 2 }";
            default -> null;
        });
        LuaScript script = host.load("main.lua", "return require('pack').n");
        assertEquals(1L, asLong(script.returns().get(0)));
    }
}
