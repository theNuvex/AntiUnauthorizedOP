package io.github.thenuvex.antiunauthorizedop;

import org.junit.jupiter.api.Test;

import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {

    @Test
    void emptyConfig() {
        Settings s = TestSupport.settings("");
        assertEquals(40, s.scanIntervalTicks);
        assertTrue(s.commandWrappers.contains("execute"));
        assertTrue(s.permChangeTriggers.contains("op"));
        assertTrue(s.enablePunish);
        assertTrue(s.silent);
    }

    @Test
    void negativeWhitelistTime() {
        Settings s = TestSupport.settings("whitelist_auto_off_seconds: -10\n");
        assertEquals(30, s.whitelistAutoOffSeconds);
        assertEquals(1, s.warnings.size());
        assertTrue(s.warnings.get(0).contains("whitelist_auto_off_seconds"));
    }

    @Test
    void zeroWhitelistTime() {
        Settings s = TestSupport.settings("whitelist_auto_off_seconds: 0\n");
        assertEquals(0, s.whitelistAutoOffSeconds);
        assertTrue(s.warnings.isEmpty());
        assertEquals(30, TestSupport.settings("").whitelistAutoOffSeconds);
        assertEquals(90, TestSupport.settings("whitelist_auto_off_seconds: 90\n").whitelistAutoOffSeconds);
    }

    @Test
    void negativeOpScan() {
        Settings s = TestSupport.settings("op_scan_interval_ticks: -10\n");
        assertEquals(0, s.opScanIntervalTicks);
        assertEquals(1, s.warnings.size());
        assertEquals(10, TestSupport.settings("").opScanIntervalTicks);
        assertEquals(0, TestSupport.settings("op_scan_interval_ticks: 0\n").opScanIntervalTicks);
    }

    @Test
    void disableVerbs() {
        Settings defaults = TestSupport.settings("");
        assertTrue(defaults.disableVerbs.contains("disable"));
        assertTrue(defaults.disableVerbs.contains("unload"));
        assertFalse(defaults.disableVerbs.contains("info"));
        Settings custom = TestSupport.settings("anti_disable:\n  disable_subcommands: ['Off', 'Kill']\n");
        assertTrue(custom.disableVerbs.contains("off"));
        assertTrue(custom.disableVerbs.contains("kill"));
        assertFalse(custom.disableVerbs.contains("disable"));
    }

    @Test
    void lpAliasesBlocked() {
        String yaml;
        try (Scanner in = new Scanner(SettingsTest.class.getResourceAsStream("/config.yml"), "UTF-8")) {
            yaml = in.useDelimiter("\\A").next();
        }
        CommandMatcher shipped = new CommandMatcher(TestSupport.settings(yaml));
        for (String alias : new String[]{"luckperms", "lp", "perm", "perms", "permission", "permissions"}) {
            assertNotNull(shipped.findBlocked(alias + " user Steve permission set *"));
        }
    }

    @Test
    void clamping() {
        Settings s = TestSupport.settings("scan_interval_ticks: -5\ncooldown_seconds: -1\n"
                + "blocked_command_alert:\n  threshold: 0\n  window_seconds: 0\n");
        assertEquals(1, s.scanIntervalTicks);
        assertEquals(0, s.cooldownSeconds);
        assertEquals(1, s.alertThreshold);
        assertEquals(1, s.alertWindowSeconds);
    }

    @Test
    void blockedList() {
        Settings s = TestSupport.settings("blocked_commands: ['/OP', '//wand', 'Lp user', 'bukkit:pl']\n");
        assertTrue(s.blockedCommands.contains("op"));
        assertTrue(s.blockedCommands.contains("wand"));
        assertTrue(s.blockedCommands.contains("lp"));
        assertTrue(s.blockedCommands.contains("bukkit:pl"));
        assertEquals(4, s.blockedCommands.size());
    }

    @Test
    void tabSettings() {
        Settings s = TestSupport.settings("tab_control:\n  mode: WHITELIST\n  list: ['/set', 'Help']\n");
        assertTrue(s.tabWhitelist);
        assertTrue(s.tabList.contains("set"));
        assertTrue(s.tabList.contains("help"));
    }

    @Test
    void logPath() {
        assertEquals("passwd", TestSupport.settings("security_log:\n  filename: '../../etc/passwd'\n").logFilename);
        assertEquals("security.log", TestSupport.settings("security_log:\n  filename: ''\n").logFilename);
        assertEquals("security.log", TestSupport.settings("security_log:\n  filename: '..'\n").logFilename);
        assertEquals("security.log", TestSupport.settings("security_log:\n  filename: '.'\n").logFilename);
        assertEquals("security.log", TestSupport.settings("security_log:\n  filename: '../..'\n").logFilename);
    }

    @Test
    void managerKeywords() {
        Settings s = TestSupport.settings("anti_disable:\n  plugin_manager_keywords: ['pl ', 'bukkit:plugins']\n");
        assertTrue(s.managerKeywords.contains("pl"));
        assertTrue(s.managerKeywords.contains("plugins"));
        assertTrue(s.nameAliases.contains("all"));
    }

    @Test
    void defaultValues() {
        Settings s = TestSupport.settings("");
        assertEquals(60, s.failsafeKickTicks);
        assertTrue(s.opAuditEnabled);
        assertFalse(s.opAuditDeop);
        assertTrue(s.trustedIps.isEmpty());
        assertEquals("\u00a7cUnauthorized OP/permissions detected.", s.failsafeKickMessage);
    }

    @Test
    void singleValue() {
        Settings s = TestSupport.settings("allowed_names: Owner\nblocked_commands: op\n");
        assertEquals(1, s.allowedNames.size());
        assertEquals("Owner", s.allowedNames.get(0));
        assertTrue(s.blockedCommands.contains("op"));
        assertEquals(2, s.warnings.size());
    }

    @Test
    void missingLists() {
        Settings s = TestSupport.settings("");
        assertTrue(s.allowedNames.isEmpty());
        assertTrue(s.warnings.isEmpty());
    }

    @Test
    void colors() {
        assertEquals("\u00a7cNope", TestSupport.settings("messages:\n  unknown_command: '&cNope'\n").unknownCommandMessage);
        assertFalse(TestSupport.settings("").unknownCommandMessage.isEmpty());
    }
}
