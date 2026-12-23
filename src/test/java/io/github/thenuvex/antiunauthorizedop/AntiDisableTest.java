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
    private static final Set<String> VERBS = new HashSet<>(Arrays.asList("disable", "unload", "reload", "restart", "remove"));

    private static boolean attempt(String line) {
        return AntiDisable.isDisableCommand(CommandMatcher.tokens(CommandMatcher.lc(line)), MANAGERS, ALIASES, WRAPPERS, VERBS);
    }

    @Test
    void disablingThisPlugin() {
        assertTrue(attempt("plugman disable AntiUnauthorizedOP"));
        assertTrue(attempt("plugman:plugman unload auop"));
        assertTrue(attempt("PlugMan disable all"));
        assertTrue(attempt("plugman disable *"));
    }

    @Test
    void insideWrappers() {
        assertTrue(attempt("execute as @s run plugman disable auop"));
        assertTrue(attempt("sudo Steve plugman reload auop"));
        assertTrue(attempt("return run plugman disable auop"));
    }

    @Test
    void chatIsIgnored() {
        assertFalse(attempt("msg Steve pl all"));
        assertFalse(attempt("say plugman disable auop"));
        assertFalse(attempt("r all pl"));
    }

    @Test
    void infoIsFine() {
        assertFalse(attempt("plugman info AntiUnauthorizedOP"));
        assertFalse(attempt("plugman list auop"));
        assertFalse(attempt("plugman enable auop"));
        assertFalse(attempt("plugman load auop"));
        assertFalse(attempt("pl auop"));
    }

    @Test
    void verbs() {
        assertTrue(attempt("plugman unload auop"));
        assertTrue(attempt("plugman reload auop"));
        assertTrue(attempt("plugman restart auop"));
        assertTrue(attempt("plugman remove auop"));
        assertTrue(attempt("plugman auop disable"));
    }

    @Test
    void otherPlugins() {
        assertFalse(attempt("plugman disable Essentials"));
        assertFalse(attempt("plugins"));
        assertFalse(attempt(""));
    }

    @Test
    void plainNames() {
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
