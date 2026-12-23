package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionAnalyzerTest {

    private static final Set<String> DANGEROUS = new HashSet<>(Arrays.asList("*", "luckperms.*", "worldedit.*", "plugman.use"));

    private static List<String> matches(boolean firstOnly, String... nodes) {
        Map<String, Boolean> perms = new HashMap<>();
        for (String n : nodes) perms.put(n, true);
        Player p = TestSupport.player("Test", UUID.randomUUID(), false, perms);
        return PermissionAnalyzer.matches(p, PermissionAnalyzer.granted(p), DANGEROUS, firstOnly);
    }

    @Test
    void wildcardChild() {
        assertEquals(1, matches(false, "luckperms.user.modifygroup").size());
    }

    @Test
    void wildcardItself() {
        assertEquals(1, matches(false, "worldedit.*").size());
    }

    @Test
    void exactNode() {
        assertEquals(1, matches(false, "plugman.use").size());
    }

    @Test
    void unrelated() {
        assertTrue(matches(false, "essentials.fly", "worldeditor.something").isEmpty());
    }

    @Test
    void similarPrefix() {
        assertTrue(matches(false, "worldeditor.*").isEmpty());
        assertTrue(matches(false, "luckpermsplus.admin", "worldedit-extras.*").isEmpty());
        assertEquals(1, matches(false, "worldedit*").size());
    }

    @Test
    void firstOnly() {
        assertEquals(2, matches(false, "luckperms.user.modifygroup", "worldedit.wand").size());
        assertEquals(1, matches(true, "luckperms.user.modifygroup", "worldedit.wand").size());
    }

    @Test
    void negated() {
        Map<String, Boolean> perms = new HashMap<>();
        perms.put("luckperms.user.modifygroup", false);
        Player p = TestSupport.player("Test", UUID.randomUUID(), false, perms);
        assertTrue(PermissionAnalyzer.granted(p).isEmpty());
        assertTrue(PermissionAnalyzer.matches(p, Collections.<String>emptySet(), DANGEROUS, false).isEmpty());
    }
}
