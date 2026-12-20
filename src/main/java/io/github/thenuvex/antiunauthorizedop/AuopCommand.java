// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

final class AuopCommand implements TabExecutor {

    private static final String BORDER = "&8&m                                                  ";
    private static final List<String> SUBCOMMANDS = Arrays.asList("help", "info", "check", "debug", "reload");

    private final AntiUnauthorizedOP plugin;

    AuopCommand(AntiUnauthorizedOP plugin) {
        this.plugin = plugin;
    }

    private static void send(CommandSender to, String message) {
        to.sendMessage(Text.color(message));
    }

    private static boolean allowed(CommandSender s, String sub) {
        String node = "auop." + (sub.equals("help") ? "info" : sub);
        return s.hasPermission(node) || s.hasPermission("auop.admin");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (!SUBCOMMANDS.contains(sub)) {
            send(sender, "&cUnknown sub-command. Use &e/auop help&c.");
            return true;
        }
        if (!allowed(sender, sub)) {
            send(sender, "&cYou don't have permission to do that.");
            return true;
        }

        switch (sub) {
            case "help":
                help(sender);
                break;
            case "info":
                info(sender);
                break;
            case "reload":
                reload(sender);
                break;
            case "debug":
                plugin.setDebug(!plugin.debug());
                send(sender, "&7Debug logging is now " + (plugin.debug() ? "&aenabled" : "&cdisabled") + "&7.");
                break;
            default:
                check(sender, args);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = CommandMatcher.lc(args[0]);
            for (String sub : SUBCOMMANDS) {
                if (sub.startsWith(prefix) && allowed(sender, sub)) out.add(sub);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("check") && allowed(sender, "check")) {
            String prefix = CommandMatcher.lc(args[1]);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (CommandMatcher.lc(p.getName()).startsWith(prefix)) out.add(p.getName());
            }
        }
        return out;
    }

    private void reload(CommandSender sender) {
        String problem = plugin.reloadSettings(sender);
        if (problem != null) {
            send(sender, "&c" + problem);
            return;
        }
        plugin.startTasks();
        plugin.guard().auditOperators();
        send(sender, "&aConfig reloaded from &7" + plugin.configPath());
    }

    private void help(CommandSender to) {
        send(to, BORDER);
        send(to, "&6&lAntiUnauthorizedOP &7v" + plugin.version());
        send(to, "&e/auop info &8- &7current settings and status");
        send(to, "&e/auop check <player> &8- &7detailed scan of an online player");
        send(to, "&e/auop reload &8- &7reload config.yml");
        send(to, "&e/auop debug &8- &7toggle debug logging");
        send(to, BORDER);
    }

    private void info(CommandSender to) {
        Settings s = plugin.settings();
        send(to, BORDER);
        send(to, "&6&lAntiUnauthorizedOP &7v" + plugin.version());
        send(to, "&bPunishments&8: " + (plugin.punishmentsActive() ? "&aactive"
                : s.enablePunish ? "&cMONITOR-ONLY &7(allowed_names is not configured)" : "&eMONITOR-ONLY &7(enable_punish: false)"));
        send(to, "&bConfig file&8: &7" + plugin.configPath());
        send(to, "&bTrusted&8: &7" + plugin.trust().describe());
        send(to, "&bBlocked commands&8: &7" + String.join(", ", new TreeSet<>(s.blockedCommands)));
        send(to, "&bDangerous permissions&8: &7" + String.join(", ", new TreeSet<>(s.dangerousPermissions)));
        send(to, "&bScan&8: &7full " + s.scanIntervalTicks + "t, OP "
                + (s.opScanIntervalTicks > 0 ? s.opScanIntervalTicks + "t" : "off") + ", cooldown " + s.cooldownSeconds + "s");
        send(to, "&bWrapped-command scan&8: &7" + s.scanWrappedCommands + " " + new TreeSet<>(s.commandWrappers));
        send(to, "&bTab control&8: &7" + s.tabEnabled + " (" + (s.tabWhitelist ? "whitelist" : "blacklist") + ")");
        send(to, "&bAnti-disable&8: &7" + s.antiDisableEnabled + " &8| &bSecurity log&8: &7" + s.logEnabled
                + " &8| &bDebug&8: &7" + plugin.debug());
        send(to, BORDER);
    }

    private void check(CommandSender to, String[] args) {
        if (args.length < 2) {
            send(to, "&cUsage: &7/auop check <player>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            send(to, "&cPlayer not found or not online: &7" + args[1]);
            return;
        }

        long started = System.nanoTime();
        Settings s = plugin.settings();
        String name = target.getName();
        String trustKey = plugin.trust().keyFor(target);
        boolean trusted = trustKey != null;
        Set<String> granted = PermissionAnalyzer.granted(target);
        List<String> matches = trusted ? Collections.<String>emptyList()
                : PermissionAnalyzer.matches(target, granted, s.dangerousPermissions, false);
        boolean dangerous = !trusted && (target.isOp() || !matches.isEmpty());

        Long joined = plugin.guard().joinedAt(name);
        Long punished = plugin.guard().lastPunishAt(name);
        LocalDate expiry = plugin.trust().expiryOf(trustKey);

        send(to, BORDER);
        send(to, "&6&lFull scan &8- &f" + name + " &8| &bOnline for&8: &7"
                + (joined == null ? "unknown" : duration(System.currentTimeMillis() - joined)));
        send(to, "&bTrust&8: " + (trusted ? "&ain allowed_names"
                + (expiry == null || expiry.equals(LocalDate.MAX) ? "" : " &8(until " + expiry + ")")
                + (plugin.trust().isPinned(trustKey) ? " &8(ip-pinned)" : "") : "&7not trusted"));
        send(to, "&bOP&8: " + (target.isOp() ? "&c&lTRUE" : "&afalse"));
        send(to, "&bGranted permissions&8: &f" + granted.size());
        if (trusted) {
            send(to, "&7Dangerous-permission check skipped (trusted).");
        } else if (matches.isEmpty()) {
            send(to, "&7No dangerous_permissions pattern matched.");
        } else {
            send(to, "&c" + matches.size() + " dangerous pattern(s) matched&8:");
            for (String m : matches) send(to, "  &8- &c" + m);
        }
        send(to, "&bBlocked-command attempts&8: &7" + plugin.probes().recent(CommandMatcher.lc(name))
                + " in the last " + s.alertWindowSeconds + "s");
        send(to, "&bLast punishment&8: &7" + (punished == null ? "none within the cooldown window"
                : duration(System.currentTimeMillis() - punished) + " ago"));
        send(to, "&lVerdict&8: " + (trusted ? "&a&lTRUSTED" : dangerous ? "&c&lDANGEROUS" : "&a&lSAFE")
                + " &8(" + (System.nanoTime() - started) / 1000L + "\u00b5s)");
        send(to, BORDER);

        plugin.securityLog().write("/auop check on '" + name + "' by " + to.getName() + ": "
                + (trusted ? "TRUSTED" : dangerous ? "DANGEROUS" : "SAFE") + ", granted=" + granted.size()
                + ", matched=" + matches.size());
    }

    private static String duration(long millis) {
        long sec = Math.max(0, millis / 1000);
        if (sec < 60) return sec + "s";
        long min = sec / 60;
        return min < 60 ? min + "m " + sec % 60 + "s" : min / 60 + "h " + min % 60 + "m";
    }
}
