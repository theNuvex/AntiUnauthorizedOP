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

    // HIGHEST so we see the command after other plugins are done with it
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage();
        if (raw == null) return;

        String line = CommandMatcher.stripSlashes(raw.trim()).trim();
        if (line.isEmpty()) return;
        String lower = CommandMatcher.lc(line);

        Player player = event.getPlayer();
        CommandMatcher matcher = plugin.matcher();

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
            plugin.securityLog().write("Blocked command from unauthorized OP " + player.getName() + ": " + raw);
            guard.tryCheck(player, false);
            return;
        }

        String[] args = CommandMatcher.tokens(lower);
        plugin.antiDisable().onPlayerCommand(player, args);

        if (CommandMatcher.isWhitelistToggle(args) && plugin.trust().isTrusted(player)
                && player.hasPermission("minecraft.command.whitelist")) {
            guard.keepWhitelist();
        }

        if (matcher.changesPermissions(lower)) guard.rescanLater();
        guard.checkLater(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onServerCommand(ServerCommandEvent event) {
        String command = event.getCommand();
        if (command == null || command.trim().isEmpty()) return;

        String lower = CommandMatcher.lc(CommandMatcher.stripSlashes(command.trim()));
        String[] args = CommandMatcher.tokens(lower);
        plugin.antiDisable().onConsoleCommand(args);
        if (CommandMatcher.isWhitelistToggle(args)) plugin.guard().keepWhitelist();
        if (plugin.matcher().changesPermissions(lower)) plugin.guard().rescanLater();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.guard().playerJoined(player);

        if (!plugin.trust().isConfigured() && player.hasPermission("auop.admin")) {
            player.sendMessage("\u00a7e[AntiOP] Monitor-only: add your name to allowed_names in config.yml, then /auop reload.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.guard().playerQuit(event.getPlayer());
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin() != plugin) plugin.antiDisable().onOtherDisable();
    }
}
