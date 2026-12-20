// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityLogTest {

    @TempDir
    File dir;

    private SecurityLog log(String yaml) {
        return new SecurityLog(dir, TestSupport.settings(yaml), Logger.getAnonymousLogger());
    }

    @Test
    void writesUtf8() throws IOException {
        log("").write("blocked: /op \u0633\u0644\u0627\u0645");
        String text = new String(Files.readAllBytes(new File(dir, "security.log").toPath()), StandardCharsets.UTF_8);
        assertTrue(text.contains("\u0633\u0644\u0627\u0645"));
    }

    @Test
    void rotatesWhenTooLarge() {
        SecurityLog log = log("security_log:\n  max_size_kb: 1\n");
        for (int i = 0; i < 60; i++) log.write("line " + i + " " + "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx");
        assertTrue(new File(dir, "security.log.1").exists());
        assertTrue(new File(dir, "security.log").length() < 4096);
    }

    @Test
    void disabledLogWritesNothing() {
        log("security_log:\n  enabled: false\n").write("hello");
        assertFalse(new File(dir, "security.log").exists());
    }

    @Test
    void controlCharactersAreNeutralised() {
        assertEquals("a?b?c", SecurityLog.sanitize("a\nb\rc"));
    }

    @Test
    void grantedSummaryIsTruncated() {
        HashSet<String> nodes = new HashSet<>();
        for (int i = 0; i < 100; i++) nodes.add("node." + i);
        assertTrue(SecurityLog.summarize(nodes).contains("more"));
        assertEquals("[a, b]", SecurityLog.summarize(new HashSet<>(Arrays.asList("b", "a"))));
    }
}
