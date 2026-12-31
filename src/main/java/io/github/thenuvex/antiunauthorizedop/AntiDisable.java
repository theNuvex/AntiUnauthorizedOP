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

final class AntiDisable {

    private static final long STOP_SIGNAL_MILLIS = 60_000L;
    private static final long REENABLE_PENDING_MILLIS = 5_000L;
    private static final long OTHER_DISABLE_WINDOW_MILLIS = 3_000L;
    private static final int MAX_CARRIERS = 8;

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

    void onPlayerCommand(Player player, String[] tokens) {
        Settings s = plugin.settings();
        if (!s.antiDisableEnabled) return;

        boolean trusted = plugin.trust().isTrusted(player);
        if (!trusted && isDisableCommand(tokens, s.managerKeywords, s.nameAliases, s.commandWrappers, s.disableVerbs)) {
            suspect = player.getName();
            suspectTime = System.currentTimeMillis();
        }
        if (trusted && canStopServer(player) && plugin.matcher().isShutdown(tokens)) {
            shutdownSignal = System.currentTimeMillis();
        }
    }

    void onConsoleCommand(String[] tokens) {
        if (plugin.settings().antiDisableEnabled && plugin.matcher().isShutdown(tokens)) {
            shutdownSignal = System.currentTimeMillis();
        }
    }

    void onOtherDisable() {
        long now = System.currentTimeMillis();
        otherDisables.addLast(now);
        trim(otherDisables, now, OTHER_DISABLE_WINDOW_MILLIS);
    }

    static boolean isDisableCommand(String[] tokens, Set<String> managers, Set<String> aliases,
                                    Set<String> wrappers, Set<String> verbs) {
        if (tokens.length == 0) return false;

        int managerAt = -1;
        String first = CommandMatcher.normalize(tokens[0]);
        if (managers.contains(first)) {
            managerAt = 0;
        } else if (wrappers.contains(first) || CommandMatcher.isRunStyle(first)) {
            for (int i = 1; i < tokens.length; i++) {
                if (managers.contains(CommandMatcher.normalize(tokens[i]))) {
                    managerAt = i;
                    break;
                }
            }
        }
        if (managerAt < 0) return false;

        boolean verb = false;
        boolean named = false;
        for (int i = managerAt + 1; i < tokens.length; i++) {
            String word = CommandMatcher.lc(tokens[i]);
            if (verbs.contains(word)) verb = true;
            if (aliases.contains(word)) named = true;
        }
        return verb && named;
    }

    private static boolean canStopServer(Player p) {
        return p.isOp() || p.hasPermission("minecraft.command.stop")
                || p.hasPermission("bukkit.command.restart") || p.hasPermission("bukkit.command.reload");
    }

    private static void trim(Deque<Long> times, long now, long window) {
        while (!times.isEmpty() && now - times.peekFirst() > window) times.pollFirst();
    }

    private static boolean serverStopping() {
        try {
            Method m = Bukkit.getServer().getClass().getMethod("isStopping");
            return (Boolean) m.invoke(Bukkit.getServer());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    void onDisable() {
        Settings s = plugin.settings();
        if (s == null || !s.antiDisableEnabled) return;
        // off the main thread = jvm shutdown
        if (!Bukkit.isPrimaryThread()) return;

        long now = System.currentTimeMillis();
        if (reenableScheduledAt != 0L && now - reenableScheduledAt < REENABLE_PENDING_MILLIS) return;

        String who = suspect != null && now - suspectTime <= s.suspectWindowSeconds * 1000L ? suspect : null;
        suspect = null;

        trim(otherDisables, now, OTHER_DISABLE_WINDOW_MILLIS);
        boolean stopSignal = shutdownSignal != 0L && now - shutdownSignal <= STOP_SIGNAL_MILLIS;
        boolean manyOthers = who == null && otherDisables.size() >= s.otherPluginsThreshold;
        if (serverStopping() || stopSignal || manyOthers) return;

        plugin.securityLog().write("Disabled while the server is running, " + (who != null ? "suspect: " + who : "no suspect"));
        if (who != null) banSuspect(who, s);

        trim(reenables, now, 60_000L);
        long delayMillis = 0L;
        if (reenables.size() >= s.maxReenablesPerMinute) {
            delayMillis = Math.max(1_000L, 60_000L - (now - reenables.peekFirst()));
            String msg = "Disabled too many times in a minute, re-enabling in " + (delayMillis + 999L) / 1000L + "s.";
            plugin.securityLog().write(msg);
            plugin.warn(msg);
        }
        reenables.addLast(now + delayMillis);
        queueReenable(delayMillis);
    }

    private void banSuspect(String name, Settings s) {
        if (!Guard.isPlainName(name)) {
            plugin.securityLog().write("Not auto-banning weird name '" + name + "'");
            return;
        }
        for (String template : s.antiDisableBanCommands) {
            plugin.console(template.replace("{player}", name), "Anti-disable ban");
        }
        plugin.securityLog().write("Banned " + name + " for disabling the plugin");
    }

    // our own tasks die with us, so borrow other plugins' schedulers
    private void queueReenable(long delayMillis) {
        List<Plugin> carriers = new ArrayList<>();
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            if (p != plugin && p.isEnabled()) carriers.add(p);
            if (carriers.size() >= MAX_CARRIERS) break;
        }
        if (carriers.isEmpty()) {
            plugin.warn("Can't re-enable, no other plugin to schedule with.");
            return;
        }

        Runnable task = () -> {
            try {
                reenable();
            } catch (Throwable t) {
                plugin.warn("Re-enable failed: " + t);
            } finally {
                reenableScheduledAt = 0L;
            }
        };

        reenableScheduledAt = System.currentTimeMillis();
        boolean scheduled = false;
        long delayTicks = Math.max(1L, delayMillis / 50L);
        for (Plugin carrier : carriers) {
            try {
                if (delayMillis > 0L) {
                    Bukkit.getScheduler().runTaskLater(carrier, task, delayTicks);
                } else {
                    Bukkit.getScheduler().runTask(carrier, task);
                }
                scheduled = true;
            } catch (RuntimeException ex) {
            }
        }
        if (!scheduled) {
            reenableScheduledAt = 0L;
            plugin.warn("Couldn't schedule the re-enable.");
        }
    }

    private void reenable() {
        if (plugin.isEnabled() || serverStopping()) return;
        PluginManager pm = Bukkit.getPluginManager();
        Plugin registered = pm.getPlugin(plugin.getName());
        if (registered == null) {
            plugin.warn("Plugin was unloaded, restart the server to get it back.");
            plugin.securityLog().write("Plugin was unloaded, restart needed.");
            return;
        }
        if (registered != plugin) return;
        pm.enablePlugin(plugin);
        plugin.securityLog().write("Re-enabled.");
    }
}
