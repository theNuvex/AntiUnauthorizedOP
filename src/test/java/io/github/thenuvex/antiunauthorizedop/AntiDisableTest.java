// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AntiDisableTest {

    private static final Set<String> MANAGERS = new HashSet<>(Arrays.asList("plugman", "pl", "plugins"));
    private static final Set<String> ALIASES = new HashSet<>(Arrays.asList("antiunauthorizedop", "auop", "all", "*"));
    private static final Set<String> WRAPPERS = new HashSet<>(Arrays.asList("execute", "sudo"));

    private static boolean attempt(String line) {
        return AntiDisable.isDisableAttempt(CommandMatcher.tokens(CommandMatcher.lc(line)), MANAGERS, ALIASES, WRAPPERS);
    }

    @Test
    void managerCommandNamingThePluginIsAnAttempt() {
        assertTrue(attempt("plugman disable AntiUnauthorizedOP"));
        assertTrue(attempt("plugman:plugman unload auop"));
        assertTrue(attempt("PlugMan disable all"));
        assertTrue(attempt("plugman disable *"));
    }

    @Test
    void wrappedManagerCommandIsAnAttempt() {
        assertTrue(attempt("execute as @s run plugman disable auop"));
        assertTrue(attempt("sudo Steve plugman reload auop"));
    }

    @Test
    void wordsInsideOtherCommandsAreNotAnAttempt() {
        assertFalse(attempt("msg Steve pl all"));
        assertFalse(attempt("say plugman disable auop"));
        assertFalse(attempt("r all pl"));
    }

    @Test
    void managerWithoutThePluginNameIsNotAnAttempt() {
        assertFalse(attempt("plugman disable Essentials"));
        assertFalse(attempt("plugins"));
        assertFalse(attempt(""));
    }

    @Test
    void onlyPlainNamesGetCommandsBuiltFromThem() {
        assertTrue(Guard.isPlainName("Notch"));
        assertTrue(Guard.isPlainName("Some_Body.1"));
        assertTrue(Guard.isPlainName(".BedrockPlayer"));
        assertFalse(Guard.isPlainName("@a"));
        assertFalse(Guard.isPlainName("@e[type=player]"));
        assertFalse(Guard.isPlainName("*"));
        assertFalse(Guard.isPlainName("-s"));
        assertFalse(Guard.isPlainName("a b"));
        assertFalse(Guard.isPlainName("{player}"));
        assertFalse(Guard.isPlainName(""));
        assertFalse(Guard.isPlainName(null));
    }
}
