// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

// tries to keep the plugin alive when somebody disables it (plugman and friends) while the server
// keeps running. normal stops and reloads are left alone
final class AntiDisable {

    private static final long STOP_SIGNAL_MILLIS = 60_000L;
    private static final long REENABLE_PENDING_MILLIS = 5_000L;
    private static final long OTHER_DISABLE_WINDOW_MILLIS = 3_000L;
    private static final int MAX_CARRIERS = 8;

    private static Method isStopping;
    private static boolean isStoppingResolved;

    private final AntiUnauthorizedOP plugin;
    private final Deque<Long> reenables = new ArrayDeque<>();
    private final Deque<Long> otherDisables = new ArrayDeque<>();

    private volatile String suspect;
    private volatile long suspectTime;
    private volatile long shutdownSignal;
    private volatile long reenableScheduledAt;

    AntiDisable(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    void observePlayerCommand(Player player, String[] tokens) {
        Settings s = plugin.settings();
        if (!s.antiDisableEnabled) return;

        boolean trusted = plugin.trust().isTrusted(player);
        if (!trusted && isDisableAttempt(tokens, s.managerKeywords, s.nameAliases, s.commandWrappers)) {
            suspect = player.getName();
            suspectTime = System.currentTimeMillis();
        }
        // only trusted players can announce a shutdown, otherwise a rogue admin could type /stop
        // and then has a minute to switch the plugin off
        if (trusted && canStopServer(player) && plugin.matcher().isShutdown(tokens)) {
            shutdownSignal = System.currentTimeMillis();
        }
    }

    void observeConsoleCommand(String[] tokens) {
        if (plugin.settings().antiDisableEnabled && plugin.matcher().isShutdown(tokens)) {
            shutdownSignal = System.currentTimeMillis();
        }
    }

    void observeOtherPluginDisabled() {
        long now = System.currentTimeMillis();
        otherDisables.addLast(now);
        trim(otherDisables, now, OTHER_DISABLE_WINDOW_MILLIS);
    }

    // the command itself has to be a plugin manager (or wrapped in execute/sudo) and name this plugin
    // somewhere after it. "/msg pl all" doesn't count
    static boolean isDisableAttempt(String[] tokens, Set<String> managers, Set<String> aliases, Set<String> wrappers) {
        if (tokens.length == 0) return false;

        int managerAt = -1;
        String first = CommandMatcher.normalize(tokens[0]);
        if (managers.contains(first)) {
            managerAt = 0;
        } else if (wrappers.contains(first)) {
            for (int i = 1; i < tokens.length; i++) {
                if (managers.contains(CommandMatcher.normalize(tokens[i]))) {
                    managerAt = i;
                    break;
                }
            }
        }
        if (managerAt < 0) return false;

        for (int i = managerAt + 1; i < tokens.length; i++) {
            if (aliases.contains(CommandMatcher.lc(tokens[i]))) return true;
        }
        return false;
    }

    private static boolean canStopServer(Player p) {
        return p.isOp() || p.hasPermission("minecraft.command.stop")
                || p.hasPermission("bukkit.command.restart") || p.hasPermission("bukkit.command.reload");
    }

    private static void trim(Deque<Long> times, long now, long window) {
        while (!times.isEmpty() && now - times.peekFirst() > window) times.pollFirst();
    }

    // Paper has Server#isStopping(), Spigot does not, so it is looked up by reflection
    private static boolean serverStopping() {
        try {
            if (!isStoppingResolved) {
                isStoppingResolved = true;
                try {
                    isStopping = Bukkit.getServer().getClass().getMethod("isStopping");
                } catch (NoSuchMethodException ex) {
                    isStopping = null;
                }
            }
            return isStopping != null && Boolean.TRUE.equals(isStopping.invoke(Bukkit.getServer()));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    // runs inside disablePlugin(), tasks and listeners are already on their way out. bans work from here,
    // the re-enable has to wait a tick and go through another plugin's scheduler
    void onDisable() {
        Settings s = plugin.settings();
        if (s == null || !s.antiDisableEnabled) return;
        // the jvm shutdown hook and the watchdog disable plugins from their own thread
        if (!Bukkit.isPrimaryThread()) return;

        long now = System.currentTimeMillis();
        if (reenableScheduledAt != 0L && now - reenableScheduledAt < REENABLE_PENDING_MILLIS) return;

        String who = suspect != null && now - suspectTime <= s.suspectWindowSeconds * 1000L ? suspect : null;

        // "plugman disable all" takes other plugins down too, so a known suspect wins over the "others went down" hint
        trim(otherDisables, now, OTHER_DISABLE_WINDOW_MILLIS);
        boolean stopSignal = shutdownSignal != 0L && now - shutdownSignal <= STOP_SIGNAL_MILLIS;
        boolean manyOthers = who == null && otherDisables.size() >= s.otherPluginsThreshold;
        if (serverStopping() || stopSignal || manyOthers) return;

        plugin.securityLog().write("Plugin disabled while the server kept running."
                + (who != null ? " Suspect: " + who : " No suspect (probably the console)."));
        if (who != null) banSuspect(who, s);

        trim(reenables, now, 60_000L);
        if (reenables.size() >= s.maxReenablesPerMinute) {
            String msg = "Disabled again but the re-enable limit was reached; not re-enabling. Investigate manually.";
            plugin.securityLog().write(msg);
            plugin.warn(msg);
            return;
        }
        reenables.addLast(now);
        scheduleReenable();
    }

    private void banSuspect(String name, Settings s) {
        if (!Guard.isPlainName(name)) {
            plugin.securityLog().write("Suspect '" + name + "' has an unusual name, not banning it automatically.");
            return;
        }
        for (String template : s.antiDisableBanCommands) {
            plugin.runAsConsole(template.replace("{player}", name), "Anti-disable ban");
        }
        plugin.securityLog().write("Banned suspected disabler: " + name);
    }

    // the task goes to several plugins because "plugman disable all" kills most of them in the same tick, and
    // their tasks with them. the first one to run does the work, the others see the plugin is already on
    private void scheduleReenable() {
        List<Plugin> carriers = new ArrayList<>();
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            if (p != plugin && p.isEnabled()) carriers.add(p);
            if (carriers.size() >= MAX_CARRIERS) break;
        }
        if (carriers.isEmpty()) {
            plugin.warn("Cannot re-enable: no other enabled plugin available to schedule the task.");
            return;
        }

        Runnable task = () -> {
            try {
                reenable();
            } catch (Throwable t) {
                plugin.warn("Automatic re-enable failed: " + t);
            } finally {
                reenableScheduledAt = 0L;
            }
        };

        reenableScheduledAt = System.currentTimeMillis();
        boolean scheduled = false;
        for (Plugin carrier : carriers) {
            try {
                Bukkit.getScheduler().runTask(carrier, task);
                scheduled = true;
            } catch (RuntimeException ex) {
                // that plugin is already on its way out, the others still get a chance
            }
        }
        if (!scheduled) {
            reenableScheduledAt = 0L;
            plugin.warn("Could not schedule the automatic re-enable.");
        }
    }

    private void reenable() {
        if (plugin.isEnabled() || serverStopping()) return;
        PluginManager pm = Bukkit.getPluginManager();
        Plugin registered = pm.getPlugin(plugin.getName());
        if (registered == null) {
            plugin.warn("Plugin was unloaded, so it cannot be re-enabled automatically. Restart the server.");
            plugin.securityLog().write("Plugin was unloaded while the server kept running; restart required.");
            return;
        }
        if (registered != plugin) return;
        pm.enablePlugin(plugin);
        plugin.securityLog().write("Plugin re-enabled automatically after an unexpected disable.");
    }
}
