// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// counts blocked command attempts per player and pings staff when someone keeps at it
final class ProbeTracker {

    private final AntiUnauthorizedOP plugin;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    ProbeTracker(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    void record(Player player, String raw) {
        Settings s = plugin.settings();
        plugin.securityLog().write("Player '" + player.getName() + "' attempted a blocked command: " + raw);
        if (!s.alertEnabled) return;

        long now = System.currentTimeMillis();
        long window = s.alertWindowSeconds * 1000L;
        Deque<Long> times = attempts.computeIfAbsent(CommandMatcher.lc(player.getName()), k -> new ArrayDeque<>());

        synchronized (times) {
            times.addLast(now);
            while (!times.isEmpty() && now - times.peekFirst() > window) times.pollFirst();
            if (times.size() < s.alertThreshold) return;

            String msg = "[AntiOP] " + player.getName() + " attempted " + times.size()
                    + " blocked commands in " + s.alertWindowSeconds + "s, possible probing.";
            times.clear();
            plugin.securityLog().write(msg);
            if (!s.silent) plugin.warn(msg);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission(s.alertPermission)) p.sendMessage("\u00a7c" + msg);
            }
        }
    }

    int recent(String nameLower) {
        Deque<Long> times = attempts.get(nameLower);
        if (times == null) return 0;
        long window = plugin.settings().alertWindowSeconds * 1000L;
        long now = System.currentTimeMillis();
        int count = 0;
        synchronized (times) {
            for (Long t : times) {
                if (now - t <= window) count++;
            }
        }
        return count;
    }

    void prune() {
        long window = plugin.settings().alertWindowSeconds * 1000L;
        long now = System.currentTimeMillis();
        attempts.entrySet().removeIf(e -> {
            Deque<Long> times = e.getValue();
            synchronized (times) {
                while (!times.isEmpty() && now - times.peekFirst() > window) times.pollFirst();
                return times.isEmpty();
            }
        });
    }
}
