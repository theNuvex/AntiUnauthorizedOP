package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.entity.Player;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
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

final class TrustList {

    static final String PLACEHOLDER = "change_me";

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
                    logger.warning("Bad date in allowed_names entry '" + entry + "' (use yyyy-MM-dd), ignoring it.");
                    continue;
                }
            }
            key = normalizeKey(key);
            if (key.isEmpty() || key.equals(PLACEHOLDER)) continue;
            if (!isUuid(key) && !key.matches("[a-z0-9_.]{1,32}")) {
                logger.warning("allowed_names entry '" + entry + "' doesn't look like a name or UUID");
            }
            entries.put(key, expiry);
        }

        Map<String, Set<String>> addresses = new HashMap<>();
        for (String binding : bindings) {
            int eq = binding.indexOf('=');
            String key = eq > 0 ? normalizeKey(binding.substring(0, eq)) : "";
            String ip = eq > 0 ? normalizeAddress(binding.substring(eq + 1)) : null;
            if (key.isEmpty() || ip == null) {
                logger.warning("Ignoring trusted_ips entry '" + binding + "', expected name=ip");
                continue;
            }
            addresses.computeIfAbsent(key, k -> new HashSet<>()).add(ip);
        }
        return new TrustList(entries, addresses, log);
    }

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

    String keyFor(Player player) {
        String name = CommandMatcher.lc(player.getName());
        UUID id = player.getUniqueId();
        String uuid = id == null ? null : CommandMatcher.lc(id.toString());

        List<String> listed = new ArrayList<>();
        if (isActive(name)) listed.add(name);
        if (uuid != null && isActive(uuid)) listed.add(uuid);
        if (listed.isEmpty()) return null;

        // a pin on the name or the uuid counts for both
        boolean pinned = false;
        for (String key : listed) {
            if (addresses.containsKey(key)) pinned = true;
        }
        if (!pinned) return listed.get(0);

        String ip = addressOf(player);
        if (ip != null) {
            for (String key : listed) {
                Set<String> allowed = addresses.get(key);
                if (allowed != null && allowed.contains(ip)) return key;
            }
        }
        if (log != null && once(listed.get(0) + "@" + ip)) {
            log.write(player.getName() + " joined from " + (ip == null ? "an unknown address" : ip)
                    + ", not a pinned address for " + listed.get(0) + ". Not trusted.");
        }
        return null;
    }

    boolean isTrusted(Player player) {
        return keyFor(player) != null;
    }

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

    private boolean once(String what) {
        if (reported.size() >= MAX_REPORTED) reported.clear();
        return reported.add(what);
    }

    private boolean isActive(String key) {
        LocalDate expiry = entries.get(key);
        if (expiry == null) return false;
        if (expiry.equals(LocalDate.MAX) || !LocalDate.now().isAfter(expiry)) return true;
        if (log != null && once("expired:" + key)) {
            log.write("Trust for " + key + " expired on " + expiry);
        }
        return false;
    }

    static String addressOf(Player player) {
        InetSocketAddress socket = player.getAddress();
        if (socket == null || socket.getAddress() == null) return null;
        return stripZone(socket.getAddress().getHostAddress());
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
