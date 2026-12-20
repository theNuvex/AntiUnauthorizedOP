// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.ServerCommandEvent;

public final class GuardListener implements Listener {

    private final AntiUnauthorizedOP plugin;

    GuardListener(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    // HIGHEST on purpose, other plugins are done rewriting the message by then so this is what would really run
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage();
        if (raw == null) return;

        String line = CommandMatcher.stripSlashes(raw.trim()).trim();
        if (line.isEmpty()) return;
        String lower = CommandMatcher.lc(line);

        Player player = event.getPlayer();
        CommandMatcher matcher = plugin.matcher();
        plugin.antiDisable().observePlayerCommand(player, CommandMatcher.tokens(lower));

        if (matcher.findBlocked(lower) != null) {
            event.setCancelled(true);
            player.sendMessage(plugin.settings().unknownCommandMessage);
            plugin.probes().record(player, raw);
            return;
        }

        Guard guard = plugin.guard();
        if (plugin.punishmentsActive() && plugin.settings().blockUntrustedOpCommands
                && player.isOp() && !plugin.trust().isTrusted(player)) {
            event.setCancelled(true);
            plugin.securityLog().write("Cancelled a command of unauthorized OP '" + player.getName() + "': " + raw);
            guard.safeCheck(player, false);
            return;
        }

        if (matcher.changesPermissions(lower)) guard.rescanAllSoon();
        guard.recheckSoon(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onServerCommand(ServerCommandEvent event) {
        String command = event.getCommand();
        if (command == null || command.trim().isEmpty()) return;

        String lower = CommandMatcher.lc(CommandMatcher.stripSlashes(command.trim()));
        plugin.antiDisable().observeConsoleCommand(CommandMatcher.tokens(lower));
        if (plugin.matcher().changesPermissions(lower)) plugin.guard().rescanAllSoon();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.guard().playerJoined(player);

        if (!plugin.trust().isConfigured() && player.hasPermission("auop.admin")) {
            player.sendMessage("\u00a7e[AntiUnauthorizedOP] Monitor-only mode: nobody is punished until you put your name "
                    + "or UUID in allowed_names (config.yml) and run /auop reload.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.guard().playerQuit(event.getPlayer());
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin() != plugin) plugin.antiDisable().observeOtherPluginDisabled();
    }
}
