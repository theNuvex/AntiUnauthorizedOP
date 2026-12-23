package io.github.thenuvex.antiunauthorizedop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabListenerTest {

    @Test
    void blacklist() {
        Settings s = TestSupport.settings("tab_control:\n  mode: blacklist\n  list: ['pl', 'bukkit:version']\n");
        assertTrue(TabListener.hidden(s, "pl"));
        assertTrue(TabListener.hidden(s, "PL"));
        assertTrue(TabListener.hidden(s, "bukkit:version"));
        assertFalse(TabListener.hidden(s, "spawn"));
    }

    @Test
    void emptyBlacklist() {
        Settings s = TestSupport.settings("tab_control:\n  mode: blacklist\n  list: []\n");
        assertFalse(TabListener.hidden(s, "pl"));
        assertFalse(TabListener.hidden(s, "spawn"));
    }

    @Test
    void whitelist() {
        Settings s = TestSupport.settings("tab_control:\n  mode: whitelist\n  list: ['spawn', '/home']\n");
        assertFalse(TabListener.hidden(s, "spawn"));
        assertFalse(TabListener.hidden(s, "home"));
        assertTrue(TabListener.hidden(s, "pl"));
    }

    @Test
    void emptyWhitelist() {
        Settings s = TestSupport.settings("tab_control:\n  mode: whitelist\n  list: []\n");
        assertTrue(TabListener.hidden(s, "spawn"));
        assertTrue(TabListener.hidden(s, "pl"));
    }

    @Test
    void off() {
        Settings s = TestSupport.settings("tab_control:\n  enabled: false\n  mode: whitelist\n  list: []\n");
        assertFalse(TabListener.hidden(s, "spawn"));
    }
}
