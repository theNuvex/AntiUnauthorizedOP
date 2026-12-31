package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class Settings {

    final List<String> warnings = new ArrayList<>();

    final List<String> allowedNames;
    final List<String> trustedIps;
    final List<String> punishCommands;
    final Set<String> dangerousPermissions;
    final Set<String> blockedCommands;
    final Set<String> commandWrappers;
    final List<String> permChangeTriggers;
    final Set<String> tabList;

    final boolean scanWrappedCommands;
    final boolean whitelistOnPunish;
    final boolean punishOnJoin;
    final boolean silent;
    final boolean debug;
    final boolean enablePunish;
    final boolean blockUntrustedOpCommands;
    final boolean tabEnabled;
    final boolean tabWhitelist;

    final int cooldownSeconds;
    final int whitelistAutoOffSeconds;
    final int joinCheckDelayTicks;
    final int maxJoinRetries;
    final int failsafeKickTicks;
    final int scanIntervalTicks;
    final int opScanIntervalTicks;

    final boolean logEnabled;
    final String logFilename;
    final long logMaxBytes;

    final boolean alertEnabled;
    final int alertWindowSeconds;
    final int alertThreshold;
    final String alertPermission;

    final boolean antiDisableEnabled;
    final int suspectWindowSeconds;
    final Set<String> managerKeywords;
    final Set<String> nameAliases;
    final Set<String> disableVerbs;
    final List<String> antiDisableStopKeywords;
    final int otherPluginsThreshold;
    final int maxReenablesPerMinute;
    final List<String> antiDisableBanCommands;

    final boolean opAuditEnabled;
    final boolean opAuditDeop;

    final String unknownCommandMessage;
    final String failsafeKickMessage;

    Settings(FileConfiguration c) {
        allowedNames = strings(c, "allowed_names");
        trustedIps = strings(c, "trusted_ips");
        punishCommands = strings(c, "punish_commands");
        dangerousPermissions = lower(strings(c, "dangerous_permissions"));
        blockedCommands = slashless(strings(c, "blocked_commands"), true);
        commandWrappers = CommandMatcher.withAliases(normalized(orDefault(strings(c, "command_wrappers"), "execute", "sudo")));
        permChangeTriggers = new ArrayList<>(lower(orDefault(strings(c, "perm_change_triggers"),
                "op", "deop", "lp", "luckperms", "perm", "perms", "permission", "pex", "lp user", "permission set")));
        tabList = slashless(strings(c, "tab_control.list"), false);

        scanWrappedCommands = c.getBoolean("scan_wrapped_commands", true);
        whitelistOnPunish = c.getBoolean("whitelist_on_when_punish", true);
        punishOnJoin = c.getBoolean("punish_on_join_if_op", true);
        silent = c.getBoolean("silent", true);
        debug = c.getBoolean("debug", false);
        enablePunish = c.getBoolean("enable_punish", true);
        blockUntrustedOpCommands = c.getBoolean("block_commands_from_unauthorized_ops", true);
        tabEnabled = c.getBoolean("tab_control.enabled", true);
        tabWhitelist = "whitelist".equalsIgnoreCase(c.getString("tab_control.mode", "blacklist"));

        cooldownSeconds = Math.max(0, c.getInt("cooldown_seconds", 30));
        int whitelistSeconds = c.getInt("whitelist_auto_off_seconds", 30);
        if (whitelistSeconds < 0) {
            warnings.add("whitelist_auto_off_seconds can't be negative, using 30");
            whitelistSeconds = 30;
        }
        whitelistAutoOffSeconds = whitelistSeconds;
        joinCheckDelayTicks = Math.max(1, c.getInt("join_check_delay_ticks", 40));
        maxJoinRetries = Math.max(0, c.getInt("max_join_retries", 3));
        failsafeKickTicks = Math.max(0, c.getInt("failsafe_kick_after_ticks", 60));
        scanIntervalTicks = Math.max(1, c.getInt("scan_interval_ticks", 40));
        int opScan = c.getInt("op_scan_interval_ticks", 10);
        if (opScan < 0) {
            warnings.add("op_scan_interval_ticks can't be negative, using 0 (off)");
            opScan = 0;
        }
        opScanIntervalTicks = opScan;

        logEnabled = c.getBoolean("security_log.enabled", true);
        String name = c.getString("security_log.filename", "security.log");
        String fileName = name == null ? "" : new File(name).getName();
        logFilename = fileName.isEmpty() || fileName.equals(".") || fileName.equals("..") ? "security.log" : fileName;
        logMaxBytes = Math.max(0L, c.getLong("security_log.max_size_kb", 5120L)) * 1024L;

        alertEnabled = c.getBoolean("blocked_command_alert.enabled", true);
        alertWindowSeconds = Math.max(1, c.getInt("blocked_command_alert.window_seconds", 10));
        alertThreshold = Math.max(1, c.getInt("blocked_command_alert.threshold", 3));
        alertPermission = c.getString("blocked_command_alert.alert_permission", "auop.alert");

        antiDisableEnabled = c.getBoolean("anti_disable.enabled", true);
        suspectWindowSeconds = Math.max(1, c.getInt("anti_disable.suspect_window_seconds", 5));
        managerKeywords = normalized(orDefault(strings(c, "anti_disable.plugin_manager_keywords"),
                "plugman", "plugmanx", "plm", "pl", "plugins"));
        disableVerbs = lower(orDefault(strings(c, "anti_disable.disable_subcommands"),
                "disable", "unload", "reload", "restart", "remove"));
        nameAliases = lower(orDefault(strings(c, "anti_disable.plugin_name_aliases"),
                "antiunauthorizedop", "auop", "op-guard", "opguard", "all", "*"));
        antiDisableStopKeywords = new ArrayList<>(normalized(orDefault(strings(c, "anti_disable.stop_command_keywords"),
                "stop", "restart", "end")));
        otherPluginsThreshold = Math.max(1, c.getInt("anti_disable.other_plugins_disabled_threshold", 2));
        maxReenablesPerMinute = Math.max(1, c.getInt("anti_disable.max_reenables_per_minute", 5));
        antiDisableBanCommands = orDefault(strings(c, "anti_disable.ban_commands"),
                "ban {player} Attempted to disable a server security plugin");

        opAuditEnabled = c.getBoolean("op_audit.enabled", true);
        opAuditDeop = c.getBoolean("op_audit.deop_untrusted", false);

        unknownCommandMessage = Text.color(c.getString("messages.unknown_command", "&fUnknown command. Type \"/help\" for help."));
        failsafeKickMessage = Text.color(c.getString("messages.failsafe_kick", "&cUnauthorized OP/permissions detected."));
    }

    // getStringList() silently gives nothing for the wrong type
    private List<String> strings(FileConfiguration c, String path) {
        Object raw = c.get(path);
        List<String> out = new ArrayList<>();
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                String text = o == null ? "" : String.valueOf(o).trim();
                if (!text.isEmpty()) out.add(text);
            }
        } else if (raw instanceof String || raw instanceof Number || raw instanceof Boolean) {
            String text = String.valueOf(raw).trim();
            if (!text.isEmpty()) out.add(text);
            warnings.add(path + " should be a list, got a single value '" + text + "'");
        }
        return out;
    }

    private static List<String> orDefault(List<String> list, String... defaults) {
        return list.isEmpty() ? Arrays.asList(defaults) : list;
    }

    private static Set<String> lower(List<String> in) {
        Set<String> out = new HashSet<>();
        for (String s : in) out.add(CommandMatcher.lc(s));
        return Collections.unmodifiableSet(out);
    }

    private static Set<String> normalized(List<String> in) {
        Set<String> out = new HashSet<>();
        for (String s : in) {
            String n = CommandMatcher.normalize(s);
            if (!n.isEmpty()) out.add(n);
        }
        return Collections.unmodifiableSet(out);
    }

    private static Set<String> slashless(List<String> in, boolean firstWordOnly) {
        Set<String> out = new HashSet<>();
        for (String s : in) {
            String t = CommandMatcher.stripSlashes(CommandMatcher.lc(s).trim());
            if (firstWordOnly) {
                String[] w = CommandMatcher.tokens(t);
                t = w.length == 0 ? "" : CommandMatcher.stripSlashes(w[0]);
            }
            if (!t.isEmpty()) out.add(t);
        }
        return Collections.unmodifiableSet(out);
    }
}
