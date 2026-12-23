package io.github.thenuvex.antiunauthorizedop;

import be.seeseemelk.mockbukkit.MockBukkit;
import be.seeseemelk.mockbukkit.ServerMock;
import be.seeseemelk.mockbukkit.entity.PlayerMock;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AntiUnauthorizedOPIntegrationTest {

    private ServerMock server;
    private AntiUnauthorizedOP plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(AntiUnauthorizedOP.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private boolean cancelled(PlayerMock player, String message) {
        PlayerCommandPreprocessEvent event = new PlayerCommandPreprocessEvent(player, message);
        server.getPluginManager().callEvent(event);
        return event.isCancelled();
    }

    private void auop(PlayerMock sender, String... args) {
        PluginCommand command = plugin.getCommand("auop");
        assertNotNull(command);
        command.getExecutor().onCommand(sender, command, "auop", args);
    }

    private String messages(PlayerMock player) {
        StringBuilder sb = new StringBuilder();
        String next;
        while ((next = player.nextMessage()) != null) sb.append(next).append('\n');
        return sb.toString();
    }

    @Test
    void pluginEnables() {
        assertTrue(plugin.isEnabled());
    }

    @Test
    void defaultConfigDoesNotPunish() {
        assertFalse(plugin.punishmentsActive());
    }

    @Test
    void blockedCommands() {
        PlayerMock player = server.addPlayer("Notch");
        assertTrue(cancelled(player, "/op Steve"));
        assertTrue(cancelled(player, "/plugins"));
        assertTrue(cancelled(player, "/minecraft:op Steve"));
        assertTrue(cancelled(player, "/execute as @s run op Notch"));
    }

    @Test
    void otherCommands() {
        PlayerMock player = server.addPlayer("Notch");
        assertFalse(cancelled(player, "/spawn"));
        assertFalse(cancelled(player, "/ "));
        assertFalse(cancelled(player, "/"));
    }

    @Test
    void checkDangerous() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        PlayerMock target = server.addPlayer("Griefer");
        target.setOp(true);

        auop(admin, "check", "Griefer");
        assertTrue(messages(admin).contains("DANGEROUS"));
    }

    @Test
    void checkSafe() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        server.addPlayer("Regular");

        auop(admin, "check", "Regular");
        assertTrue(messages(admin).contains("SAFE"));
    }

    @Test
    void checkShowsMatches() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        PlayerMock target = server.addPlayer("Offender");
        target.addAttachment(plugin, "luckperms.user.modifygroup", true);
        target.addAttachment(plugin, "worldedit.wand", true);
        target.addAttachment(plugin, "essentials.fly", true);

        auop(admin, "check", "Offender");
        String out = messages(admin);
        assertTrue(out.contains("luckperms.*"));
        assertTrue(out.contains("worldedit.*"));
        assertFalse(out.contains("essentials.fly"));
    }

    @Test
    void noPermission() {
        PlayerMock user = server.addPlayer("User");
        auop(user, "reload");
        assertTrue(messages(user).contains("permission"));
    }

    @Test
    void tabComplete() {
        PlayerMock admin = server.addPlayer("Admin");
        admin.setOp(true);
        PluginCommand command = plugin.getCommand("auop");
        List<String> out = command.getTabCompleter().onTabComplete(admin, command, "auop", new String[]{"c"});
        assertTrue(out.contains("check"));
    }
}
