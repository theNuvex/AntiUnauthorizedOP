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
import java.util.ArrayList;
import java.util.List;

public class AntiUnauthorizedOP extends JavaPlugin {

    private volatile Settings settings;
    private volatile TrustList trust;
    private volatile CommandMatcher matcher;
    private volatile SecurityLog securityLog;
    private volatile boolean debug;
    private volatile boolean started;
    private volatile String configPath = "?";

    private final Guard guard = new Guard(this);
    private final ProbeTracker probes = new ProbeTracker(this);
    private final AntiDisable antiDisable = new AntiDisable(this);

    private BukkitTask scanTask;
    private BukkitTask opScanTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        guard.reset();
        reloadSettings(null);
        guard.recoverWhitelist();

        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(new GuardListener(this), this);
        try {
            pm.registerEvents(new TabListener(this), this);
        } catch (LinkageError ex) {
            warn("No PlayerCommandSendEvent here, tab_control is disabled.");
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
        if (started) antiDisable.onDisable();
        started = false;
    }

    // not using getConfig(): with a broken file it silently falls back to the jar defaults
    String reloadSettings(CommandSender requester) {
        File file = new File(getDataFolder(), "config.yml");
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            String reason = String.valueOf(ex.getMessage()).split("\n")[0];
            if (settings != null) {
                warn("Couldn't read config.yml (" + reason + "), keeping the old settings.");
                return "config.yml has errors, still using the old one (see console).";
            }
            warn("Couldn't read config.yml (" + reason + "), running in monitor-only mode.");
            yaml = new YamlConfiguration();
        }

        Settings s = new Settings(yaml);
        SecurityLog log = new SecurityLog(getDataFolder(), s, getLogger());
        TrustList list = TrustList.parse(s.allowedNames, s.trustedIps, log, getLogger());

        if (requester instanceof Player && trust != null) {
            Player who = (Player) requester;
            if (trust.isTrusted(who) && list.isConfigured() && !list.isTrusted(who)) {
                return "Not reloaded, this config would remove your own trust. Check allowed_names / trusted_ips.";
            }
        }

        this.settings = s;
        this.securityLog = log;
        this.trust = list;
        this.matcher = new CommandMatcher(s);
        this.debug = s.debug;
        this.configPath = file.getAbsolutePath();

        for (String warning : s.warnings) warn("config.yml: " + warning);
        getLogger().info("Loaded " + configPath + " (" + list.size() + " trusted)");

        if (!list.isConfigured()) {
            warn("allowed_names is empty, monitor-only mode. Add your name or UUID to config.yml and run /auop reload.");
        } else if (!Bukkit.getOnlineMode() && list.hasNameEntries()) {
            warn("Offline mode: anyone can join with a trusted name. Use trusted_ips or a login plugin "
                    + "(ignore this behind an online-mode proxy).");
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

    boolean punishmentsActive() {
        return settings.enablePunish && trust.isConfigured();
    }

    void info(String message) {
        if (!settings.silent) getLogger().info(message);
    }

    void debugLog(String message) {
        if (debug) getLogger().info("[debug] " + message);
    }

    void warn(String message) {
        getLogger().warning(message);
    }

    void console(String command, String label) {
        try {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) {
                securityLog.write(label + " command didn't run: " + command);
            }
        } catch (RuntimeException ex) {
            securityLog.write(label + " command failed (" + ex + "): " + command);
        }
    }

    @SuppressWarnings("deprecation")
    String version() {
        return getDescription().getVersion();
    }

    List<Player> onlinePlayers() {
        return new ArrayList<Player>(Bukkit.getOnlinePlayers());
    }
}
