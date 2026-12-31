package io.github.thenuvex.antiunauthorizedop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandMatcherTest {

    private static final String CONFIG = "blocked_commands: [op, plugins, wand, set, lp]\n";

    private final CommandMatcher matcher = new CommandMatcher(TestSupport.settings(CONFIG));

    @Test
    void normalize() {
        assertEquals("wand", CommandMatcher.normalize("//WAND"));
        assertEquals("wand", CommandMatcher.normalize("worldedit:/wand"));
        assertEquals("pl", CommandMatcher.normalize("bukkit:pl"));
        assertEquals("", CommandMatcher.normalize(null));
    }

    @Test
    void blankInput() {
        assertArrayEquals(new String[0], CommandMatcher.tokens("   "));
        assertArrayEquals(new String[0], CommandMatcher.tokens(null));
        assertArrayEquals(new String[]{"a", "b"}, CommandMatcher.tokens("  a   b "));
    }

    @Test
    void blocked() {
        assertEquals("op", matcher.findBlocked("op Steve"));
        assertEquals("op", matcher.findBlocked("/OP Steve"));
        assertEquals("op", matcher.findBlocked("minecraft:op Steve"));
        assertEquals("plugins", matcher.findBlocked("bukkit:plugins"));
        assertEquals("wand", matcher.findBlocked("//wand"));
        assertEquals("set", matcher.findBlocked("//set stone"));
    }

    @Test
    void notBlocked() {
        assertNull(matcher.findBlocked("spawn"));
        assertNull(matcher.findBlocked("stopwatch go"));
        assertNull(matcher.findBlocked(""));
        assertNull(matcher.findBlocked("   "));
        assertNull(matcher.findBlocked("/"));
    }

    @Test
    void wrapped() {
        assertEquals("op", matcher.findBlocked("execute as @s run op Steve"));
        assertEquals("lp", matcher.findBlocked("minecraft:execute as @a at @s run lp user x permission set *"));
        assertEquals("op", matcher.findBlocked("execute as @a run execute at @s run op Steve"));
        assertEquals("op", matcher.findBlocked("sudo Steve op Steve"));
        assertNull(matcher.findBlocked("execute as @s run say hi"));
    }

    @Test
    void returnRun() {
        assertEquals("op", matcher.findBlocked("return run op Steve"));
        assertEquals("op", matcher.findBlocked("minecraft:return run op Steve"));
        assertEquals("lp", matcher.findBlocked("execute as @a run return run lp user x permission set *"));
        assertNull(matcher.findBlocked("return run say hi"));
        assertNull(matcher.findBlocked("return 1"));
        assertNull(matcher.findBlocked("return fail"));
    }

    @Test
    void executeAlwaysScanned() {
        CommandMatcher only = new CommandMatcher(TestSupport.settings(CONFIG + "command_wrappers: [sudo]\n"));
        assertEquals("op", only.findBlocked("execute as @s run op Steve"));
        assertEquals("op", only.findBlocked("return run op Steve"));
        assertEquals("op", only.findBlocked("sudo Steve op Steve"));
    }

    @Test
    void aliases() {
        CommandMatcher m = new CommandMatcher(TestSupport.settings("blocked_commands: [help, bc, brush, plugman]\n"));
        assertEquals("?", m.findBlocked("? 2"));
        assertEquals("?", m.findBlocked("bukkit:?"));
        assertEquals("br", m.findBlocked("//br sphere stone"));
        assertEquals("plm", m.findBlocked("plm disable x"));
        assertEquals("ebroadcast", m.findBlocked("ebroadcast hi"));
        assertEquals("help", m.findBlocked("esudo Steve help"));
        assertNull(m.findBlocked("shout hi"));
        assertNull(m.findBlocked("msg Steve ?"));
    }

    @Test
    void whitelistToggle() {
        assertTrue(CommandMatcher.isWhitelistToggle(CommandMatcher.tokens("whitelist on")));
        assertTrue(CommandMatcher.isWhitelistToggle(CommandMatcher.tokens("minecraft:whitelist off")));
        assertFalse(CommandMatcher.isWhitelistToggle(CommandMatcher.tokens("whitelist add steve")));
        assertFalse(CommandMatcher.isWhitelistToggle(CommandMatcher.tokens("whitelist")));
    }

    @Test
    void wrapperScanOff() {
        CommandMatcher off = new CommandMatcher(TestSupport.settings(CONFIG + "scan_wrapped_commands: false\n"));
        assertNull(off.findBlocked("execute as @s run op Steve"));
        assertNotNull(off.findBlocked("op Steve"));
        assertNull(off.findBlocked("return run op Steve"));
    }

    @Test
    void permTriggers() {
        assertTrue(matcher.changesPermissions("op Steve"));
        assertTrue(matcher.changesPermissions("lp user Steve permission set x true"));
        assertTrue(matcher.changesPermissions("permissions reload"));
        assertTrue(matcher.changesPermissions("execute as @a run op Steve"));
        assertFalse(matcher.changesPermissions("stop now"));
        assertFalse(matcher.changesPermissions("shop buy"));
        assertFalse(matcher.changesPermissions(""));
    }

    @Test
    void shutdown() {
        assertTrue(matcher.isShutdown(CommandMatcher.tokens("stop")));
        assertTrue(matcher.isShutdown(CommandMatcher.tokens("minecraft:stop")));
        assertTrue(matcher.isShutdown(CommandMatcher.tokens("reload confirm")));
        assertFalse(matcher.isShutdown(CommandMatcher.tokens("stopwatch")));
        assertFalse(matcher.isShutdown(new String[0]));
    }
}
