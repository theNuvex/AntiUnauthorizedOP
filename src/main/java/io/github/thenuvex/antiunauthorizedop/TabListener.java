package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;

public final class TabListener implements Listener {

    private final AntiUnauthorizedOP plugin;

    TabListener(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        Settings s = plugin.settings();
        if (!s.tabEnabled) return;
        event.getCommands().removeIf(cmd -> hidden(s, cmd));
    }

    static boolean hidden(Settings s, String command) {
        if (!s.tabEnabled) return false;
        boolean listed = s.tabList.contains(CommandMatcher.stripSlashes(CommandMatcher.lc(command)));
        return listed != s.tabWhitelist;
    }
}
