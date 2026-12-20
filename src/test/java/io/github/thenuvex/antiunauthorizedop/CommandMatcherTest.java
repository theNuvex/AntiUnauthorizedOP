// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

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
    void normalizeStripsSlashesNamespaceAndCase() {
        assertEquals("wand", CommandMatcher.normalize("//WAND"));
        assertEquals("wand", CommandMatcher.normalize("worldedit:/wand"));
        assertEquals("pl", CommandMatcher.normalize("bukkit:pl"));
        assertEquals("", CommandMatcher.normalize(null));
    }

    @Test
    void tokensNeverThrowOnBlankInput() {
        assertArrayEquals(new String[0], CommandMatcher.tokens("   "));
        assertArrayEquals(new String[0], CommandMatcher.tokens(null));
        assertArrayEquals(new String[]{"a", "b"}, CommandMatcher.tokens("  a   b "));
    }

    @Test
    void directCommandsAreBlocked() {
        assertEquals("op", matcher.findBlocked("op Steve"));
        assertEquals("op", matcher.findBlocked("/OP Steve"));
        assertEquals("op", matcher.findBlocked("minecraft:op Steve"));
        assertEquals("plugins", matcher.findBlocked("bukkit:plugins"));
        assertEquals("wand", matcher.findBlocked("//wand"));
        assertEquals("set", matcher.findBlocked("//set stone"));
    }

    @Test
    void unrelatedAndMalformedCommandsAreNotBlocked() {
        assertNull(matcher.findBlocked("spawn"));
        assertNull(matcher.findBlocked("stopwatch go"));
        assertNull(matcher.findBlocked(""));
        assertNull(matcher.findBlocked("   "));
        assertNull(matcher.findBlocked("/"));
    }

    @Test
    void commandsHiddenInWrappersAreBlocked() {
        assertEquals("op", matcher.findBlocked("execute as @s run op Steve"));
        assertEquals("lp", matcher.findBlocked("minecraft:execute as @a at @s run lp user x permission set *"));
        assertEquals("op", matcher.findBlocked("execute as @a run execute at @s run op Steve"));
        assertEquals("op", matcher.findBlocked("sudo Steve op Steve"));
        assertNull(matcher.findBlocked("execute as @s run say hi"));
    }

    @Test
    void wrapperScanCanBeDisabled() {
        CommandMatcher off = new CommandMatcher(TestSupport.settings(CONFIG + "scan_wrapped_commands: false\n"));
        assertNull(off.findBlocked("execute as @s run op Steve"));
        assertNotNull(off.findBlocked("op Steve"));
    }

    @Test
    void permissionTriggersMatchWholeWords() {
        assertTrue(matcher.changesPermissions("op Steve"));
        assertTrue(matcher.changesPermissions("lp user Steve permission set x true"));
        assertTrue(matcher.changesPermissions("permissions reload"));
        assertTrue(matcher.changesPermissions("execute as @a run op Steve"));
        assertFalse(matcher.changesPermissions("stop now"));
        assertFalse(matcher.changesPermissions("shop buy"));
        assertFalse(matcher.changesPermissions(""));
    }

    @Test
    void shutdownCommands() {
        assertTrue(matcher.isShutdown(CommandMatcher.tokens("stop")));
        assertTrue(matcher.isShutdown(CommandMatcher.tokens("minecraft:stop")));
        assertTrue(matcher.isShutdown(CommandMatcher.tokens("reload confirm")));
        assertFalse(matcher.isShutdown(CommandMatcher.tokens("stopwatch")));
        assertFalse(matcher.isShutdown(new String[0]));
    }
}
