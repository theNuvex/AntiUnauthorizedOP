// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {

    @Test
    void emptyConfigFallsBackToSafeDefaults() {
        Settings s = TestSupport.settings("");
        assertEquals(40, s.scanIntervalTicks);
        assertTrue(s.commandWrappers.contains("execute"));
        assertTrue(s.permChangeTriggers.contains("op"));
        assertTrue(s.enablePunish);
        assertTrue(s.silent);
    }

    @Test
    void invalidNumbersAreClamped() {
        Settings s = TestSupport.settings("scan_interval_ticks: -5\ncooldown_seconds: -1\n"
                + "blocked_command_alert:\n  threshold: 0\n  window_seconds: 0\n");
        assertEquals(1, s.scanIntervalTicks);
        assertEquals(0, s.cooldownSeconds);
        assertEquals(1, s.alertThreshold);
        assertEquals(1, s.alertWindowSeconds);
    }

    @Test
    void blockedCommandsAreNormalised() {
        Settings s = TestSupport.settings("blocked_commands: ['/OP', '//wand', 'Lp user', 'bukkit:pl']\n");
        assertTrue(s.blockedCommands.contains("op"));
        assertTrue(s.blockedCommands.contains("wand"));
        assertTrue(s.blockedCommands.contains("lp"));
        assertTrue(s.blockedCommands.contains("bukkit:pl"));
        assertEquals(4, s.blockedCommands.size());
    }

    @Test
    void tabModeAndListAreParsed() {
        Settings s = TestSupport.settings("tab_control:\n  mode: WHITELIST\n  list: ['/set', 'Help']\n");
        assertTrue(s.tabWhitelist);
        assertTrue(s.tabList.contains("set"));
        assertTrue(s.tabList.contains("help"));
    }

    @Test
    void logFilenameCannotEscapeTheDataFolder() {
        assertEquals("passwd", TestSupport.settings("security_log:\n  filename: '../../etc/passwd'\n").logFilename);
        assertEquals("security.log", TestSupport.settings("security_log:\n  filename: ''\n").logFilename);
    }

    @Test
    void antiDisableKeywordsAreMatchedAsWholeCommandWords() {
        Settings s = TestSupport.settings("anti_disable:\n  plugin_manager_keywords: ['pl ', 'bukkit:plugins']\n");
        assertTrue(s.managerKeywords.contains("pl"));
        assertTrue(s.managerKeywords.contains("plugins"));
        assertTrue(s.nameAliases.contains("all"));
    }

    @Test
    void newOptionsHaveSafeDefaults() {
        Settings s = TestSupport.settings("");
        assertEquals(60, s.failsafeKickTicks);
        assertTrue(s.opAuditEnabled);
        assertFalse(s.opAuditDeop);
        assertTrue(s.trustedIps.isEmpty());
        assertEquals("\u00a7cUnauthorized OP/permissions detected.", s.failsafeKickMessage);
    }

    @Test
    void singleValueInsteadOfListIsAcceptedWithWarning() {
        Settings s = TestSupport.settings("allowed_names: Owner\nblocked_commands: op\n");
        assertEquals(1, s.allowedNames.size());
        assertEquals("Owner", s.allowedNames.get(0));
        assertTrue(s.blockedCommands.contains("op"));
        assertEquals(2, s.warnings.size());
    }

    @Test
    void missingListsAreEmptyInsteadOfFallingBackToDefaults() {
        Settings s = TestSupport.settings("");
        assertTrue(s.allowedNames.isEmpty());
        assertTrue(s.warnings.isEmpty());
    }

    @Test
    void messageColorCodesAreTranslated() {
        assertEquals("\u00a7cNope", TestSupport.settings("messages:\n  unknown_command: '&cNope'\n").unknownCommandMessage);
        assertFalse(TestSupport.settings("").unknownCommandMessage.isEmpty());
    }
}
