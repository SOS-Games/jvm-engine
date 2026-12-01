package io.github.sosgames.engine.console;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadlessCliTest {
    @Test
    void runPrintsHelpJsonAndAFailureCode() {
        ByteArrayOutputStream helpOut = new ByteArrayOutputStream();
        int helpCode = HeadlessCli.run(new String[0], new PrintStream(helpOut, true, StandardCharsets.UTF_8));
        assertEquals(0, helpCode);
        Json.Obj help = (Json.Obj) Json.parse(helpOut.toString(StandardCharsets.UTF_8).trim());
        assertTrue(help.bool("ok"));
        assertEquals("help", help.str("command"));
        assertTrue(help.obj("data").arr("commands").size() >= 3);

        ByteArrayOutputStream badOut = new ByteArrayOutputStream();
        int badCode = HeadlessCli.run(new String[]{"nope"}, new PrintStream(badOut, true, StandardCharsets.UTF_8));
        assertEquals(1, badCode);
        Json.Obj bad = (Json.Obj) Json.parse(badOut.toString(StandardCharsets.UTF_8).trim());
        assertEquals(false, bad.bool("ok"));
        assertEquals("unknown command: nope", bad.str("error"));
    }

    @Test
    void mainProcessPrintsJsonAndExits() throws Exception {
        Process process = new ProcessBuilder(
                "java",
                "-cp",
                System.getProperty("java.class.path"),
                "io.github.sosgames.engine.console.HeadlessCli",
                "engine.info")
                .redirectErrorStream(true)
                .start();
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(finished, output);
        assertEquals(0, process.exitValue(), output);
        Json.Obj root = (Json.Obj) Json.parse(output.trim());
        assertEquals("engine.info", root.str("command"));
        assertEquals("jvm-engine", root.obj("data").str("name"));
        assertEquals("0.1.0", root.obj("data").str("version"));
    }
}
