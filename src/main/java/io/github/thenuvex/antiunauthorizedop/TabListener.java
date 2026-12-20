// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;

// separate from GuardListener because PlayerCommandSendEvent is missing on the very first 1.13 builds
public final class TabListener implements Listener {

    private final AntiUnauthorizedOP plugin;

    TabListener(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    // worldedit registers its commands as "/set", "/wand", so slashes are ignored when comparing
    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        Settings s = plugin.settings();
        if (!s.tabEnabled || s.tabList.isEmpty()) return;
        boolean keepListed = s.tabWhitelist;
        event.getCommands().removeIf(cmd -> s.tabList.contains(CommandMatcher.stripSlashes(CommandMatcher.lc(cmd))) != keepListed);
    }
}
