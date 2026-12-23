package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrustListTest {

    private static final Logger LOG = Logger.getAnonymousLogger();

    private static Player player(String name, UUID id) {
        return TestSupport.player(name, id, false, Collections.<String, Boolean>emptyMap());
    }

    private static TrustList parse(String... entries) {
        return TrustList.parse(Arrays.asList(entries), Collections.<String>emptyList(), null, LOG);
    }

    @Test
    void caseInsensitive() {
        TrustList trust = parse("Admin");
        assertTrue(trust.isTrusted(player("ADMIN", UUID.randomUUID())));
        assertFalse(trust.isTrusted(player("Other", UUID.randomUUID())));
    }

    @Test
    void uuidFormats() {
        UUID id = UUID.randomUUID();
        assertTrue(parse(id.toString()).isTrusted(player("Renamed", id)));
        assertTrue(parse(id.toString().replace("-", "").toUpperCase()).isTrusted(player("Renamed", id)));
        assertFalse(parse(id.toString()).isTrusted(player("Renamed", UUID.randomUUID())));
    }

    @Test
    void expiry() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        TrustList trust = parse("Old:" + yesterday, "New:" + tomorrow, "Forever");
        assertFalse(trust.isTrusted(player("Old", UUID.randomUUID())));
        assertTrue(trust.isTrusted(player("New", UUID.randomUUID())));
        assertTrue(trust.isTrusted(player("Forever", UUID.randomUUID())));
        assertEquals(tomorrow, trust.expiryOf("new"));
    }

    @Test
    void placeholder() {
        assertFalse(parse("CHANGE_ME").isConfigured());
        assertFalse(parse("change_me").isTrusted(player("change_me", UUID.randomUUID())));
        TrustList broken = parse("Admin:2026-13-45");
        assertFalse(broken.isTrusted(player("Admin", UUID.randomUUID())));
        assertNull(broken.keyFor(player("Admin", UUID.randomUUID())));
    }

    private static Player account(String name, UUID id, String address) {
        return TestSupport.player(name, id, false, Collections.<String, Boolean>emptyMap(), address);
    }

    @Test
    void namePinCoversUuid() {
        UUID id = UUID.randomUUID();
        TrustList trust = TrustList.parse(Arrays.asList("Admin", id.toString()),
                Arrays.asList("Admin=10.0.0.5"), null, LOG);
        assertFalse(trust.isTrusted(account("Admin", id, "192.168.1.9")));
        assertTrue(trust.isTrusted(account("Admin", id, "10.0.0.5")));
    }

    @Test
    void uuidPinCoversName() {
        UUID id = UUID.randomUUID();
        TrustList trust = TrustList.parse(Arrays.asList("Admin", id.toString()),
                Arrays.asList(id + "=10.0.0.5"), null, LOG);
        assertFalse(trust.isTrusted(account("Admin", id, "192.168.1.9")));
        assertTrue(trust.isTrusted(account("Admin", id, "10.0.0.5")));
    }

    @Test
    void twoPins() {
        UUID id = UUID.randomUUID();
        TrustList trust = TrustList.parse(Arrays.asList("Admin", id.toString()),
                Arrays.asList("Admin=10.0.0.5", id + "=10.0.0.6"), null, LOG);
        assertTrue(trust.isTrusted(account("Admin", id, "10.0.0.5")));
        assertTrue(trust.isTrusted(account("Admin", id, "10.0.0.6")));
        assertFalse(trust.isTrusted(account("Admin", id, "10.0.0.7")));
    }

    @Test
    void unpinnedUuid() {
        UUID id = UUID.randomUUID();
        TrustList trust = TrustList.parse(Arrays.asList(id.toString()), Collections.<String>emptyList(), null, LOG);
        assertTrue(trust.isTrusted(account("Whatever", id, "192.168.1.9")));
    }

    @Test
    void brokenDate() {
        TrustList trust = parse("Admin:2026-13-45", "Other:nonsense");
        assertFalse(trust.isConfigured());
        assertFalse(trust.isTrusted(player("Other:nonsense", UUID.randomUUID())));
        assertFalse(trust.isTrusted(player("Admin:2026-13-45", UUID.randomUUID())));
    }

    @Test
    void manyAddresses() {
        SecurityLog quiet = new SecurityLog(new File("."), TestSupport.settings("security_log:\n  enabled: false\n"), LOG);
        TrustList trust = TrustList.parse(Arrays.asList("Admin"), Arrays.asList("Admin=10.0.0.5"), quiet, LOG);
        for (int i = 0; i < 3000; i++) {
            assertFalse(trust.isTrusted(playerAt("Admin", "192.168." + (i / 250) + "." + (i % 250 + 1))));
        }
        assertTrue(trust.reportedSize() <= 512);
        assertTrue(trust.isTrusted(playerAt("Admin", "10.0.0.5")));
    }

    private static Player playerAt(String name, String address) {
        return TestSupport.player(name, UUID.randomUUID(), false, Collections.<String, Boolean>emptyMap(), address);
    }

    private static TrustList pinned(String entry, String... bindings) {
        return TrustList.parse(Arrays.asList(entry), Arrays.asList(bindings), null, LOG);
    }

    @Test
    void pinned() {
        TrustList trust = pinned("Admin", "Admin=10.0.0.5", "admin=2001:db8::1");
        assertTrue(trust.isTrusted(playerAt("Admin", "10.0.0.5")));
        assertTrue(trust.isTrusted(playerAt("ADMIN", "2001:db8:0:0:0:0:0:1")));
        assertFalse(trust.isTrusted(playerAt("Admin", "6.6.6.6")));
        assertTrue(trust.isPinned("admin"));
    }

    @Test
    void noAddress() {
        assertFalse(pinned("Admin", "Admin=10.0.0.5").isTrusted(playerAt("Admin", null)));
    }

    @Test
    void unpinned() {
        assertTrue(parse("Admin").isTrusted(playerAt("Admin", "6.6.6.6")));
        assertTrue(parse("Admin").isTrusted(playerAt("Admin", null)));
    }

    @Test
    void badBindings() {
        TrustList trust = pinned("Admin", "Admin", "=10.0.0.5", "Admin=");
        assertTrue(trust.isTrusted(playerAt("Admin", "6.6.6.6")));
    }

    @Test
    void offlinePlayers() {
        UUID id = UUID.randomUUID();
        TrustList trust = pinned("Admin", "Admin=10.0.0.5");
        assertTrue(trust.isListed("admin", null));
        assertFalse(trust.isListed("Other", id));
        assertTrue(parse(id.toString()).isListed(null, id));
    }

    @Test
    void addressParsing() {
        assertEquals("2001:db8:0:0:0:0:0:1", TrustList.normalizeAddress("2001:DB8::1"));
        assertEquals("10.0.0.5", TrustList.normalizeAddress(" 10.0.0.5 "));
        assertNull(TrustList.normalizeAddress("example.com"));
        assertNull(TrustList.normalizeAddress(""));
        assertNull(TrustList.normalizeAddress("999.1.1.1"));
    }

    @Test
    void nameEntries() {
        assertTrue(parse("Admin").hasNameEntries());
        assertFalse(parse(UUID.randomUUID().toString()).hasNameEntries());
    }

    @Test
    void emptyList() {
        assertFalse(parse().isConfigured());
        assertTrue(parse("Admin").isConfigured());
    }
}
