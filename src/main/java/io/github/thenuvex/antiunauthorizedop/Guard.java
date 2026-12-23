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

    void reset() {
        rescanPending.set(false);
        pendingRechecks.clear();
        joinRetries.clear();
    }

    // offline mode allows names like "@a", and "ban @a" would ban everyone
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
        for (Player p : plugin.onlinePlayers()) tryCheck(p, false);
        prune();
    }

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

        if (player.isOp()) tryCheck(player, true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> tryCheck(player, true), s.joinCheckDelayTicks);
    }

    void playerQuit(Player player) {
        String name = player.getName();
        joinRetries.remove(name);
        joinedAt.remove(name);
        monitorReported.remove(name);
        pendingRechecks.remove(player.getUniqueId());
        lastPunish.remove(name);
    }

    void checkLater(Player player) {
        if (plugin.trust().isTrusted(player)) return;
        UUID id = player.getUniqueId();
        if (!pendingRechecks.add(id)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingRechecks.remove(id);
            tryCheck(player, false);
        }, 1L);
    }

    void rescanLater() {
        if (!rescanPending.compareAndSet(false, true)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            rescanPending.set(false);
            for (Player p : plugin.onlinePlayers()) tryCheck(p, false);
        }, Math.max(2, plugin.settings().joinCheckDelayTicks));
    }

    void tryCheck(Player player, boolean onJoin) {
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
        if (last != null && now >= last && now - last < s.cooldownSeconds * 1000L) return;

        Set<String> granted = PermissionAnalyzer.granted(player);
        if (plugin.debug()) plugin.debugLog(name + " granted: " + granted);

        if (onJoin && !player.isOp() && granted.isEmpty()) {
            int tries = joinRetries.getOrDefault(name, 0);
            if (tries < s.maxJoinRetries) {
                joinRetries.put(name, tries + 1);
                Bukkit.getScheduler().runTaskLater(plugin, () -> tryCheck(player, true), s.joinCheckDelayTicks);
                return;
            }
        }
        joinRetries.remove(name);

        String reason = player.isOp() ? "isOp" : firstMatch(player, granted, s);
        if (reason == null) return;

        String snapshot = " isOp=" + player.isOp() + ", grantedCount=" + granted.size()
                + ", granted=" + SecurityLog.summarize(granted);

        if (!active) {
            if (monitorReported.add(name)) {
                String why = s.enablePunish ? "allowed_names is not configured" : "enable_punish is false";
                plugin.securityLog().write("Unauthorized OP/perms on " + name + " (" + reason + "), not punished: " + why + "." + snapshot);
            }
            return;
        }

        lastPunish.put(name, now);
        plugin.securityLog().write("Unauthorized OP/perms on " + name + " (" + reason + "), punishing." + snapshot);
        punish(player, s);
    }

    private String firstMatch(Player player, Set<String> granted, Settings s) {
        List<String> matches = PermissionAnalyzer.matches(player, granted, s.dangerousPermissions, true);
        return matches.isEmpty() ? null : matches.get(0);
    }

    @SuppressWarnings("deprecation")
    private void punish(Player player, Settings s) {
        String name = player.getName();

        if (player.isOp()) player.setOp(false);

        if (isPlainName(name)) {
            for (String template : s.punishCommands) {
                plugin.console(template.replace("{player}", name), "Punish");
            }
        } else {
            plugin.securityLog().write("Weird name '" + name + "', skipping punish commands and kicking.");
            player.kickPlayer(s.failsafeKickMessage);
        }

        if (s.whitelistOnPunish) enableWhitelist();
        if (s.failsafeKickTicks > 0) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> checkAgain(player), s.failsafeKickTicks);
        }
    }

    @SuppressWarnings("deprecation")
    // in case the punish commands did nothing (no ban plugin, typo...)
    private void checkAgain(Player player) {
        if (!player.isOnline() || plugin.trust().isTrusted(player)) return;
        Settings s = plugin.settings();
        if (!player.isOp() && firstMatch(player, PermissionAnalyzer.granted(player), s) == null) return;

        plugin.securityLog().write(player.getName() + " still has OP/perms after the punish commands, kicking.");
        player.kickPlayer(s.failsafeKickMessage);
    }

    void auditOperators() {
        Settings s = plugin.settings();
        TrustList trust = plugin.trust();
        if (!s.opAuditEnabled || !trust.isConfigured()) return;

        for (OfflinePlayer op : Bukkit.getOperators()) {
            if (trust.isListed(op.getName(), op.getUniqueId())) continue;

            String who = op.getName() + " (" + op.getUniqueId() + ")";
            plugin.securityLog().write("Untrusted operator: " + who);
            plugin.warn("Untrusted operator: " + who);
            if (s.opAuditDeop && plugin.punishmentsActive()) {
                op.setOp(false);
                plugin.securityLog().write("Removed OP from " + who);
            }
        }
    }

    private File whitelistFile() {
        return new File(plugin.getDataFolder(), "whitelist-state.txt");
    }

    // the whitelist flag is written to server.properties, so keep the old value
    // on disk in case the server dies before we put it back
    private void enableWhitelist() {
        try {
            int seconds = plugin.settings().whitelistAutoOffSeconds;
            if (seconds <= 0) {
                cancelWhitelistTask();
                whitelistBefore = null;
                whitelistFile().delete();
                Bukkit.getServer().setWhitelist(true);
                return;
            }

            if (whitelistBefore == null) {
                boolean before = Bukkit.getServer().hasWhitelist();
                if (!saveWhitelist(before)) {
                    plugin.securityLog().write("Couldn't save the whitelist state, leaving the whitelist alone.");
                    return;
                }
                whitelistBefore = before;
            }
            Bukkit.getServer().setWhitelist(true);
            cancelWhitelistTask();
            whitelistTaskId = Bukkit.getScheduler().runTaskLater(plugin, this::restoreWhitelist, seconds * 20L).getTaskId();
        } catch (RuntimeException ex) {
            plugin.warn("Couldn't turn the whitelist on: " + ex.getMessage());
        }
    }

    // an admin ran /whitelist on|off, don't undo it afterwards
    void keepWhitelist() {
        if (whitelistBefore == null) return;
        cancelWhitelistTask();
        whitelistBefore = null;
        whitelistFile().delete();
        plugin.securityLog().write("Whitelist was changed by hand, leaving it as it is.");
    }

    void restoreWhitelist() {
        cancelWhitelistTask();
        Boolean before = whitelistBefore;
        whitelistBefore = null;
        if (before == null) return;
        try {
            Bukkit.getServer().setWhitelist(before);
            whitelistFile().delete();
        } catch (RuntimeException ex) {
            plugin.warn("Couldn't restore the whitelist: " + ex.getMessage());
        }
    }

    void recoverWhitelist() {
        File file = whitelistFile();
        if (!file.isFile()) return;

        String text;
        try {
            text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            plugin.warn("Couldn't read " + file.getName() + ", will retry next start: " + ex.getMessage());
            return;
        }
        if (!text.equals("true") && !text.equals("false")) {
            plugin.warn("Ignoring broken " + file.getName());
            file.delete();
            return;
        }

        boolean before = Boolean.parseBoolean(text);
        try {
            Bukkit.getServer().setWhitelist(before);
        } catch (RuntimeException ex) {
            plugin.warn("Couldn't reset the whitelist (" + ex.getMessage() + "), will retry next start.");
            return;
        }
        plugin.securityLog().write("Whitelist was left on by a crash, set back to " + before + ".");
        if (!file.delete()) plugin.warn("Couldn't delete " + file.getName());
    }

    private boolean saveWhitelist(boolean value) {
        try {
            File folder = plugin.getDataFolder();
            if (!folder.exists() && !folder.mkdirs()) return false;
            Files.write(whitelistFile().toPath(), String.valueOf(value).getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException ex) {
            plugin.warn("Couldn't save whitelist state: " + ex.getMessage());
            return false;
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
        lastPunish.entrySet().removeIf(e -> now < e.getValue() || now - e.getValue() > cooldown);
        plugin.probes().prune();
    }

    private void reportError(Player player, Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastErrorLog < 60_000L) return;
        lastErrorLog = now;
        plugin.warn("Error while scanning " + (player == null ? "?" : player.getName()) + ": " + t);
    }
}
