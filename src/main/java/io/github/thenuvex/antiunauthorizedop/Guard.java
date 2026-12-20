// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

// scans players, runs the punishments and handles the temporary whitelist
final class Guard {

    private final AntiUnauthorizedOP plugin;
    private final Map<String, Long> lastPunish = new ConcurrentHashMap<>();
    private final Map<String, Integer> joinRetries = new ConcurrentHashMap<>();
    private final Map<String, Long> joinedAt = new ConcurrentHashMap<>();
    private final Set<String> monitorReported = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pendingRechecks = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean rescanPending = new AtomicBoolean();

    private Boolean whitelistBefore;
    private int whitelistTaskId = -1;
    private long lastErrorLog;

    Guard(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    // offline-mode names can be odd. "@a" inside "ban {player}" would hit everyone online,
    // so only plain names get console commands
    static boolean isPlainName(String name) {
        return name != null && name.matches("[A-Za-z0-9_.][A-Za-z0-9_.\\-]{0,31}");
    }

    Long lastPunishAt(String name) {
        return lastPunish.get(name);
    }

    Long joinedAt(String name) {
        return joinedAt.get(name);
    }

    void scanAll() {
        for (Player p : plugin.onlinePlayers()) safeCheck(p, false);
        prune();
    }

    // cheap pass over the OP flag only, so a fresh OP does not wait for the next full scan
    void scanOps() {
        TrustList trust = plugin.trust();
        for (Player p : plugin.onlinePlayers()) {
            try {
                if (p.isOp() && !trust.isTrusted(p)) check(p, false);
            } catch (RuntimeException ex) {
                reportError(p, ex);
            }
        }
    }

    void playerJoined(Player player) {
        joinedAt.put(player.getName(), System.currentTimeMillis());
        Settings s = plugin.settings();
        if (!s.punishOnJoin) return;

        // op is known right away, permissions from the permission plugin may still be loading
        if (player.isOp()) safeCheck(player, true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> safeCheck(player, true), s.joinCheckDelayTicks);
    }

    void playerQuit(Player player) {
        String name = player.getName();
        joinRetries.remove(name);
        joinedAt.remove(name);
        monitorReported.remove(name);
        pendingRechecks.remove(player.getUniqueId());
        // someone who was kicked and comes straight back must not get the cooldown as a head start
        lastPunish.remove(name);
    }

    // one re-check a tick after a command, extra commands in the meantime share it
    void recheckSoon(Player player) {
        if (plugin.trust().isTrusted(player)) return;
        UUID id = player.getUniqueId();
        if (!pendingRechecks.add(id)) return;
        try {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                pendingRechecks.remove(id);
                safeCheck(player, false);
            }, 1L);
        } catch (RuntimeException ex) {
            pendingRechecks.remove(id);
            throw ex;
        }
    }

    // full re-scan after something that may have changed permissions
    void rescanAllSoon() {
        if (!rescanPending.compareAndSet(false, true)) return;
        try {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                rescanPending.set(false);
                for (Player p : plugin.onlinePlayers()) safeCheck(p, false);
            }, Math.max(2, plugin.settings().joinCheckDelayTicks));
        } catch (RuntimeException ex) {
            rescanPending.set(false);
            throw ex;
        }
    }

    void safeCheck(Player player, boolean onJoin) {
        try {
            check(player, onJoin);
        } catch (RuntimeException ex) {
            reportError(player, ex);
        }
    }

    void check(Player player, boolean onJoin) {
        if (player == null) return;
        String name = player.getName();

        if (!player.isOnline() || plugin.trust().isTrusted(player)) {
            joinRetries.remove(name);
            return;
        }

        boolean active = plugin.punishmentsActive();
        if (!active && monitorReported.contains(name)) return;

        Settings s = plugin.settings();
        long now = System.currentTimeMillis();
        Long last = lastPunish.get(name);
        if (last != null && now - last < s.cooldownSeconds * 1000L) return;

        Set<String> granted = PermissionAnalyzer.granted(player);
        if (plugin.debug()) plugin.debugLog(name + " granted: " + granted);

        if (onJoin && !player.isOp() && granted.isEmpty()) {
            int tries = joinRetries.getOrDefault(name, 0);
            if (tries < s.maxJoinRetries) {
                joinRetries.put(name, tries + 1);
                Bukkit.getScheduler().runTaskLater(plugin, () -> safeCheck(player, true), s.joinCheckDelayTicks);
                return;
            }
        }
        joinRetries.remove(name);

        String reason = player.isOp() ? "isOp" : firstMatch(player, granted, s);
        if (reason == null) return;

        String snapshot = " isOp=" + player.isOp() + ", grantedCount=" + granted.size()
                + ", granted=" + SecurityLog.summarize(granted);

        if (!active) {
            // no cooldown here, once punishments get switched on this player has to be handled right away
            if (monitorReported.add(name)) {
                String why = s.enablePunish ? "allowed_names is not configured" : "enable_punish is false";
                plugin.securityLog().write("Unauthorized OP/permission detected for '" + name + "' (" + reason
                        + "); NOT punished because " + why + "." + snapshot);
            }
            return;
        }

        lastPunish.put(name, now);
        plugin.securityLog().write("Unauthorized OP/permission detected for '" + name + "' (" + reason
                + "); punishing." + snapshot);
        punish(player, s);
    }

    private String firstMatch(Player player, Set<String> granted, Settings s) {
        List<String> matches = PermissionAnalyzer.matches(player, granted, s.dangerousPermissions, true);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private void punish(Player player, Settings s) {
        String name = player.getName();

        if (player.isOp()) {
            try {
                player.setOp(false);
            } catch (RuntimeException ex) {
                plugin.warn("Could not deop " + name + ": " + ex.getMessage());
            }
        }

        if (isPlainName(name)) {
            for (String template : s.punishCommands) {
                plugin.runAsConsole(template.replace("{player}", name), "Punish");
            }
        } else {
            plugin.securityLog().write("Name '" + name + "' has unusual characters, punish commands were not run "
                    + "for it because they could hit other players. Kicking instead.");
            kick(player, s.failsafeKickMessage);
        }

        if (s.whitelistOnPunish) enableWhitelist();
        if (s.failsafeKickTicks > 0) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> verifyPunishment(player), s.failsafeKickTicks);
        }
    }

    // the configured commands may not have worked (no ban plugin, typo, ...), so check and kick if needed
    private void verifyPunishment(Player player) {
        try {
            Settings s = plugin.settings();
            if (!player.isOnline() || plugin.trust().isTrusted(player)) return;

            boolean stillDangerous = player.isOp()
                    || !PermissionAnalyzer.matches(player, PermissionAnalyzer.granted(player), s.dangerousPermissions, true).isEmpty();
            if (!stillDangerous) return;

            plugin.securityLog().write("Punish commands did not neutralise '" + player.getName() + "'; kicking.");
            kick(player, s.failsafeKickMessage);
        } catch (RuntimeException ex) {
            reportError(player, ex);
        }
    }

    @SuppressWarnings("deprecation")
    private void kick(Player player, String message) {
        try {
            player.kickPlayer(message);
        } catch (LinkageError ex) {
            // this overload is deprecated on paper, fall back to the console command if it is ever removed
            if (isPlainName(player.getName())) {
                plugin.runAsConsole("kick " + player.getName() + " " + message, "Kick");
            }
        }
    }

    // looks through ops.json too, because operators do not have to be online
    void auditOperators() {
        Settings s = plugin.settings();
        TrustList trust = plugin.trust();
        if (!s.opAuditEnabled || !trust.isConfigured()) return;

        for (OfflinePlayer op : Bukkit.getOperators()) {
            if (trust.isListed(op.getName(), op.getUniqueId())) continue;

            String who = op.getName() + " (" + op.getUniqueId() + ")";
            plugin.securityLog().write("Operator not on the trust list: " + who);
            plugin.warn("Operator not on the trust list: " + who);
            if (s.opAuditDeop && plugin.punishmentsActive()) {
                op.setOp(false);
                plugin.securityLog().write("Removed OP from " + who);
            }
        }
    }

    private File whitelistStateFile() {
        return new File(plugin.getDataFolder(), "whitelist-state.txt");
    }

    // the whitelist flag is saved in server.properties, so if the server dies while we have it on, it stays on.
    // the old value goes into a file until it has been put back
    private void enableWhitelist() {
        try {
            if (whitelistBefore == null) {
                whitelistBefore = Bukkit.getServer().hasWhitelist();
                rememberWhitelist(whitelistBefore);
            }
            Bukkit.getServer().setWhitelist(true);
            cancelWhitelistTask();

            int seconds = plugin.settings().whitelistAutoOffSeconds;
            if (seconds > 0) {
                whitelistTaskId = Bukkit.getScheduler().runTaskLater(plugin, this::restoreWhitelist, seconds * 20L).getTaskId();
            } else {
                // admin wants it to stay on
                whitelistBefore = null;
                whitelistStateFile().delete();
            }
        } catch (RuntimeException ex) {
            plugin.warn("Could not enable the whitelist: " + ex.getMessage());
        }
    }

    void restoreWhitelist() {
        cancelWhitelistTask();
        Boolean before = whitelistBefore;
        whitelistBefore = null;
        if (before == null) return;
        try {
            Bukkit.getServer().setWhitelist(before);
            whitelistStateFile().delete();
        } catch (RuntimeException ex) {
            plugin.warn("Could not restore the whitelist: " + ex.getMessage());
        }
    }

    // called on startup: if a state file is still there, the last run ended while the whitelist was forced on
    void recoverWhitelist() {
        File file = whitelistStateFile();
        if (!file.isFile()) return;
        try {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
            if (text.equals("true") || text.equals("false")) {
                boolean before = Boolean.parseBoolean(text);
                Bukkit.getServer().setWhitelist(before);
                plugin.securityLog().write("The server stopped while the plugin had the whitelist switched on. "
                        + "Whitelist set back to " + before + ".");
            }
        } catch (IOException | RuntimeException ex) {
            plugin.warn("Could not recover the whitelist state: " + ex.getMessage());
        } finally {
            file.delete();
        }
    }

    private void rememberWhitelist(boolean value) {
        try {
            File folder = plugin.getDataFolder();
            if (!folder.exists() && !folder.mkdirs()) return;
            Files.write(whitelistStateFile().toPath(), String.valueOf(value).getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            plugin.warn("Could not save the whitelist state: " + ex.getMessage());
        }
    }

    private void cancelWhitelistTask() {
        if (whitelistTaskId == -1) return;
        Bukkit.getScheduler().cancelTask(whitelistTaskId);
        whitelistTaskId = -1;
    }

    private void prune() {
        long now = System.currentTimeMillis();
        long cooldown = plugin.settings().cooldownSeconds * 1000L;
        lastPunish.entrySet().removeIf(e -> now - e.getValue() > cooldown);
        plugin.probes().prune();
    }

    // at most once a minute, a broken permission plugin would flood the console otherwise
    private void reportError(Player player, Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastErrorLog < 60_000L) return;
        lastErrorLog = now;
        plugin.warn("Error while scanning " + (player == null ? "?" : player.getName()) + ": " + t);
    }
}
