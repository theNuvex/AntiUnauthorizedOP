// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PermissionAnalyzer {

    private PermissionAnalyzer() {
    }

    // lowercase nodes that are set to true
    static Set<String> granted(Player player) {
        Set<String> out = new HashSet<>();
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (info != null && info.getPermission() != null && info.getValue()) {
                out.add(CommandMatcher.lc(info.getPermission()));
            }
        }
        return out;
    }

    // dangerous patterns this player matches. OP status is not looked at here
    static List<String> matches(Player player, Set<String> granted, Set<String> dangerous, boolean firstOnly) {
        List<String> out = new ArrayList<>();
        for (String dp : dangerous) {
            if (dp.isEmpty()) continue;

            if (dp.equals("*")) {
                if (hasPermission(player, "*") || granted.contains("*")) out.add("*");
            } else if (hasPermission(player, dp)) {
                out.add(dp + " (hasPermission)");
            } else if (dp.endsWith(".*")) {
                String via = wildcardMatch(granted, dp.substring(0, dp.length() - 2));
                if (via != null) out.add(dp + " (via " + via + ")");
            } else if (granted.contains(dp)) {
                out.add(dp);
            }
            if (firstOnly && !out.isEmpty()) break;
        }
        return out;
    }

    private static boolean hasPermission(Player player, String node) {
        try {
            return player.hasPermission(node);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static String wildcardMatch(Set<String> granted, String prefix) {
        if (granted.contains(prefix + ".*")) return prefix + ".*";
        if (granted.contains(prefix + "*")) return prefix + "*";
        if (granted.contains(prefix)) return prefix;
        // the dot matters: "worldedit.*" must not catch "worldeditor.something"
        String below = prefix + ".";
        for (String g : granted) {
            if (g.startsWith(below)) return g;
        }
        return null;
    }
}
