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

    static Set<String> granted(Player player) {
        Set<String> out = new HashSet<>();
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (info != null && info.getPermission() != null && info.getValue()) {
                out.add(CommandMatcher.lc(info.getPermission()));
            }
        }
        return out;
    }

    static List<String> matches(Player player, Set<String> granted, Set<String> dangerous, boolean firstOnly) {
        List<String> out = new ArrayList<>();
        for (String dp : dangerous) {
            if (dp.isEmpty()) continue;

            if (dp.equals("*")) {
                if (player.hasPermission("*") || granted.contains("*")) out.add("*");
            } else if (player.hasPermission(dp)) {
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

    private static String wildcardMatch(Set<String> granted, String prefix) {
        if (granted.contains(prefix + ".*")) return prefix + ".*";
        if (granted.contains(prefix + "*")) return prefix + "*";
        if (granted.contains(prefix)) return prefix;
        String below = prefix + ".";
        for (String g : granted) {
            if (g.startsWith(below)) return g;
        }
        return null;
    }
}
