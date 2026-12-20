// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class AntiUnauthorizedOP extends JavaPlugin {

    private volatile Settings settings;
    private volatile TrustList trust;
    private volatile CommandMatcher matcher;
    private volatile SecurityLog securityLog;
    private volatile boolean debug;
    private volatile boolean started;
    private volatile String configPath = "?";

    // these live as long as the plugin object, so cooldowns and the re-enable limit survive an automatic re-enable
    private final Guard guard = new Guard(this);
    private final ProbeTracker probes = new ProbeTracker(this);
    private final AntiDisable antiDisable = new AntiDisable(this);

    private BukkitTask scanTask;
    private BukkitTask opScanTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadSettings(null);
        guard.recoverWhitelist();

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(new GuardListener(this), this);
        try {
            pm.registerEvents(new TabListener(this), this);
        } catch (LinkageError ex) {
            warn("This server has no PlayerCommandSendEvent, tab_control will not do anything.");
        }

        PluginCommand command = getCommand("auop");
        if (command != null) {
            AuopCommand executor = new AuopCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        startTasks();
        Bukkit.getScheduler().runTask(this, guard::auditOperators);
        started = true;
        info("v" + version() + " enabled.");
    }

    @Override
    public void onDisable() {
        guard.restoreWhitelist();
        // if onEnable never got through there is nothing to protect yet
        if (started) antiDisable.onDisable();
        started = false;
    }

    // reads config.yml from disk, returns null on success or a message for the sender. getConfig() is not
    // used on purpose: if the file can't be parsed it quietly falls back to the copy in the jar, where
    // allowed_names is CHANGE_ME
    String reloadSettings(CommandSender requester) {
        File file = new File(getDataFolder(), "config.yml");
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            String reason = String.valueOf(ex.getMessage()).split("\n")[0];
            if (settings != null) {
                warn("config.yml could not be read (" + reason + "). Keeping the previous settings.");
                return "config.yml has errors, the previous settings are still active. See the console.";
            }
            warn("config.yml could not be read (" + reason + "). Using built-in defaults, so the plugin is MONITOR-ONLY.");
            yaml = new YamlConfiguration();
        }

        Settings s = new Settings(yaml);
        SecurityLog log = new SecurityLog(getDataFolder(), s, getLogger());
        TrustList list = TrustList.parse(s.allowedNames, s.trustedIps, log, getLogger());

        // reloading a config that does not trust you would get you punished on the next scan
        if (requester instanceof Player && trust != null) {
            Player who = (Player) requester;
            if (trust.isTrusted(who) && list.isConfigured() && !list.isTrusted(who)) {
                warn("Reload cancelled, " + who.getName() + " would not be trusted by the new allowed_names.");
                return "Reload cancelled: with this config.yml you would no longer be trusted and would be punished. "
                        + "Check allowed_names (and trusted_ips).";
            }
        }

        this.settings = s;
        this.securityLog = log;
        this.trust = list;
        this.matcher = new CommandMatcher(s);
        this.debug = s.debug;
        this.configPath = file.getAbsolutePath();

        for (String warning : s.warnings) warn("config.yml: " + warning);
        getLogger().info("Loaded " + configPath + " (modified "
                + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(file.lastModified()))
                + "), " + list.size() + " trusted entr" + (list.size() == 1 ? "y" : "ies") + ".");

        if (!list.isConfigured()) {
            warn("allowed_names is not configured. Running in MONITOR-ONLY mode: nobody will be punished "
                    + "until you add your own name or UUID to allowed_names in config.yml and run /auop reload.");
        } else if (!Bukkit.getOnlineMode() && list.hasNameEntries()) {
            warn("The server is in offline mode, so anyone can join under a trusted name. Pin the names to "
                    + "addresses with trusted_ips or make sure a login plugin protects them "
                    + "(ignore this if the server runs behind an online-mode proxy).");
        }
        return null;
    }

    String configPath() {
        return configPath;
    }

    void startTasks() {
        if (scanTask != null) scanTask.cancel();
        if (opScanTask != null) opScanTask.cancel();
        opScanTask = null;

        scanTask = Bukkit.getScheduler().runTaskTimer(this, guard::scanAll, 0L, settings.scanIntervalTicks);
        if (settings.opScanIntervalTicks > 0) {
            opScanTask = Bukkit.getScheduler().runTaskTimer(this, guard::scanOps, 1L, settings.opScanIntervalTicks);
        }
    }

    Settings settings() { return settings; }
    TrustList trust() { return trust; }
    CommandMatcher matcher() { return matcher; }
    SecurityLog securityLog() { return securityLog; }
    Guard guard() { return guard; }
    ProbeTracker probes() { return probes; }
    AntiDisable antiDisable() { return antiDisable; }

    boolean debug() { return debug; }
    void setDebug(boolean value) { debug = value; }

    // punishing needs enable_punish and at least one trusted entry, otherwise a fresh install could ban its owner
    boolean punishmentsActive() {
        return settings.enablePunish && trust.isConfigured();
    }

    void info(String message) {
        if (!settings.silent) getLogger().info(message);
    }

    // debug is something the admin switched on by hand, so "silent" does not apply
    void debugLog(String message) {
        if (debug) getLogger().info("[debug] " + message);
    }

    void warn(String message) {
        getLogger().warning(message);
    }

    void runAsConsole(String command, String label) {
        try {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) {
                securityLog.write(label + " command returned false: " + command);
            }
        } catch (RuntimeException ex) {
            securityLog.write(label + " command failed (" + ex + "): " + command);
        }
    }

    @SuppressWarnings("deprecation")
    String version() {
        try {
            return getDescription().getVersion();
        } catch (LinkageError | RuntimeException ex) {
            return "unknown";
        }
    }

    List<Player> onlinePlayers() {
        return new ArrayList<Player>(Bukkit.getOnlinePlayers());
    }
}
