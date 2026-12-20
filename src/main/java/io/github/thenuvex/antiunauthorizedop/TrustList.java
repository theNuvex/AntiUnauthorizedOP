// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.entity.Player;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.regex.Pattern;

// who is never scanned. an entry is a name or UUID, optionally ":yyyy-MM-dd", and can be pinned to IPs
final class TrustList {

    static final String PLACEHOLDER = "change_me";

    // the "already logged" set is keyed by things a stranger controls (addresses), so keep it small
    private static final int MAX_REPORTED = 512;

    private static final Pattern UUID_DASHED =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern UUID_PLAIN = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern IPV4 =
            Pattern.compile("(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}");

    private final Map<String, LocalDate> entries;
    private final Map<String, Set<String>> addresses;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final SecurityLog log;

    TrustList(Map<String, LocalDate> entries, Map<String, Set<String>> addresses, SecurityLog log) {
        this.entries = Collections.unmodifiableMap(new HashMap<>(entries));
        this.addresses = Collections.unmodifiableMap(new HashMap<>(addresses));
        this.log = log;
    }

    static TrustList parse(List<String> names, List<String> bindings, SecurityLog log, Logger logger) {
        Map<String, LocalDate> entries = new HashMap<>();
        for (String entry : names) {
            String key = entry;
            LocalDate expiry = LocalDate.MAX;
            int idx = entry.lastIndexOf(':');
            if (idx > 0 && idx < entry.length() - 1) {
                try {
                    expiry = LocalDate.parse(entry.substring(idx + 1).trim());
                    key = entry.substring(0, idx);
                } catch (DateTimeParseException ex) {
                    // dropping it is safer than keeping "name:garbage" as a name nobody can have
                    logger.warning("allowed_names entry '" + entry + "' has an invalid date (expected yyyy-MM-dd), "
                            + "ignoring the entry.");
                    continue;
                }
            }
            key = normalizeKey(key);
            if (key.isEmpty() || key.equals(PLACEHOLDER)) continue;
            if (!isUuid(key) && !key.matches("[a-z0-9_.]{1,32}")) {
                logger.warning("allowed_names entry '" + entry + "' does not look like a Minecraft name or UUID. "
                        + "Check the spelling and that each entry is written as '- name' on its own line.");
            }
            entries.put(key, expiry);
        }

        Map<String, Set<String>> addresses = new HashMap<>();
        for (String binding : bindings) {
            int eq = binding.indexOf('=');
            String key = eq > 0 ? normalizeKey(binding.substring(0, eq)) : "";
            String ip = eq > 0 ? normalizeAddress(binding.substring(eq + 1)) : null;
            if (key.isEmpty() || ip == null) {
                logger.warning("trusted_ips entry '" + binding + "' is not in the form name=ip-address and was ignored.");
                continue;
            }
            addresses.computeIfAbsent(key, k -> new HashSet<>()).add(ip);
        }
        return new TrustList(entries, addresses, log);
    }

    // canonical text of an IPv4/IPv6 literal, or null. no dns lookups
    static String normalizeAddress(String raw) {
        String text = raw.trim();
        boolean v4 = IPV4.matcher(text).matches();
        boolean v6 = text.indexOf(':') >= 0 && text.matches("[0-9a-fA-F:.%]+");
        if (!v4 && !v6) return null;
        try {
            return stripZone(InetAddress.getByName(text).getHostAddress());
        } catch (UnknownHostException ex) {
            return null;
        }
    }

    private static String stripZone(String host) {
        int zone = host.indexOf('%');
        return CommandMatcher.lc(zone >= 0 ? host.substring(0, zone) : host);
    }

    private static String normalizeKey(String raw) {
        String key = CommandMatcher.lc(raw).trim();
        if (UUID_PLAIN.matcher(key).matches()) {
            return key.substring(0, 8) + "-" + key.substring(8, 12) + "-" + key.substring(12, 16) + "-"
                    + key.substring(16, 20) + "-" + key.substring(20);
        }
        return key;
    }

    private static boolean isUuid(String key) {
        return UUID_DASHED.matcher(key).matches();
    }

    int size() {
        return entries.size();
    }

    boolean isConfigured() {
        return !entries.isEmpty();
    }

    boolean hasNameEntries() {
        for (String key : entries.keySet()) {
            if (!isUuid(key)) return true;
        }
        return false;
    }

    // the key (lowercase name or UUID) this player is trusted under right now, or null
    String keyFor(Player player) {
        String name = CommandMatcher.lc(player.getName());
        if (isActive(name) && addressAllowed(name, player)) return name;
        UUID id = player.getUniqueId();
        if (id != null) {
            String uuid = CommandMatcher.lc(id.toString());
            if (isActive(uuid) && addressAllowed(uuid, player)) return uuid;
        }
        return null;
    }

    boolean isTrusted(Player player) {
        return keyFor(player) != null;
    }

    // for players that are not online, so no address to compare
    boolean isListed(String name, UUID id) {
        return (name != null && isActive(CommandMatcher.lc(name)))
                || (id != null && isActive(CommandMatcher.lc(id.toString())));
    }

    LocalDate expiryOf(String key) {
        return key == null ? null : entries.get(key);
    }

    boolean isPinned(String key) {
        return key != null && addresses.containsKey(key);
    }

    int reportedSize() {
        return reported.size();
    }

    private boolean firstTime(String what) {
        if (reported.size() >= MAX_REPORTED) reported.clear();
        return reported.add(what);
    }

    private boolean isActive(String key) {
        LocalDate expiry = entries.get(key);
        if (expiry == null) return false;
        if (expiry.equals(LocalDate.MAX) || !LocalDate.now().isAfter(expiry)) return true;
        if (log != null && firstTime("expired:" + key)) {
            log.write("allowed_names entry '" + key + "' expired on " + expiry + "; normal checks now apply.");
        }
        return false;
    }

    private boolean addressAllowed(String key, Player player) {
        Set<String> allowed = addresses.get(key);
        if (allowed == null) return true;
        String ip = addressOf(player);
        if (ip != null && allowed.contains(ip)) return true;
        if (log != null && firstTime(key + "@" + ip)) {
            log.write("'" + player.getName() + "' is listed in allowed_names but connected from " + ip
                    + ", which is not one of the addresses pinned to '" + key + "'. Not trusted.");
        }
        return false;
    }

    static String addressOf(Player player) {
        try {
            InetSocketAddress socket = player.getAddress();
            if (socket == null || socket.getAddress() == null) return null;
            return stripZone(socket.getAddress().getHostAddress());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    String describe() {
        if (entries.isEmpty()) return "(none)";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, LocalDate> e : new TreeMap<>(entries).entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getKey());
            if (!e.getValue().equals(LocalDate.MAX)) sb.append(" (until ").append(e.getValue()).append(')');
            if (addresses.containsKey(e.getKey())) sb.append(" [ip-pinned]");
        }
        return sb.toString();
    }
}
