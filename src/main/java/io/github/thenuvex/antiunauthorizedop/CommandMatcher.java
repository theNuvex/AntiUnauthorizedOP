// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class CommandMatcher {

    // always treated as "the server is going down", on top of anti_disable.stop_command_keywords
    private static final Set<String> SHUTDOWN = new HashSet<>(Arrays.asList("stop", "restart", "reload", "rl"));

    private final Set<String> blocked;
    private final Set<String> wrappers;
    private final boolean scanWrapped;
    private final List<String> permTriggers;
    private final Set<String> stopWords;

    CommandMatcher(Settings s) {
        blocked = s.blockedCommands;
        wrappers = s.commandWrappers;
        scanWrapped = s.scanWrappedCommands;
        permTriggers = s.permChangeTriggers;
        stopWords = new HashSet<>(s.antiDisableStopKeywords);
    }

    static String lc(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    static String stripSlashes(String s) {
        if (s == null) return "";
        int i = 0;
        while (i < s.length() && s.charAt(i) == '/') i++;
        return s.substring(i);
    }

    // "//WAND" -> "wand", "bukkit:pl" -> "pl"
    static String normalize(String token) {
        String t = stripSlashes(lc(token == null ? "" : token.trim()));
        int colon = t.indexOf(':');
        if (colon >= 0) t = stripSlashes(t.substring(colon + 1));
        return t;
    }

    static String[] tokens(String line) {
        if (line == null) return new String[0];
        String t = line.trim();
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    private boolean isBlockedName(String token) {
        String full = stripSlashes(lc(token));
        if (full.isEmpty()) return false;
        if (blocked.contains(full)) return true;
        String bare = normalize(full);
        return !bare.isEmpty() && blocked.contains(bare);
    }

    // returns the blocked command this line runs (directly or inside a wrapper), or null
    String findBlocked(String line) {
        String[] t = tokens(stripSlashes(lc(line).trim()));
        if (t.length == 0) return null;
        if (isBlockedName(t[0])) return normalize(t[0]);
        if (!scanWrapped) return null;

        String wrapper = normalize(t[0]);
        if (!wrappers.contains(wrapper)) return null;
        boolean isExecute = wrapper.equals("execute");
        for (int i = 1; i < t.length; i++) {
            if (isExecute) {
                if (t[i].equals("run") && i + 1 < t.length && isBlockedName(t[i + 1])) return normalize(t[i + 1]);
            } else if (isBlockedName(t[i])) {
                return normalize(t[i]);
            }
        }
        return null;
    }

    // whole words only, so "shop" does not look like "op"
    boolean changesPermissions(String line) {
        String full = stripSlashes(lc(line).trim());
        String[] t = tokens(full);
        if (t.length == 0) return false;
        String first = normalize(t[0]);

        for (String trigger : permTriggers) {
            if (trigger.isEmpty()) continue;
            if (trigger.indexOf(' ') >= 0) {
                if (full.contains(trigger)) return true;
                continue;
            }
            if (first.equals(trigger) || (trigger.length() >= 4 && first.startsWith(trigger))) return true;
            for (int i = 1; i < t.length; i++) {
                if (t[i].equals(trigger)) return true;
            }
        }
        return false;
    }

    boolean isShutdown(String[] tokens) {
        if (tokens.length == 0) return false;
        String first = normalize(tokens[0]);
        return SHUTDOWN.contains(first) || stopWords.contains(first);
    }
}
