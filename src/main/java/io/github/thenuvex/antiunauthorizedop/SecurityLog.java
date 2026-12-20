// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

final class SecurityLog {

    private static final int MAX_LINE = 2000;
    private static final int PREVIEW = 40;

    private final File folder;
    private final boolean enabled;
    private final String filename;
    private final long maxBytes;
    private final Logger logger;

    SecurityLog(File folder, Settings s, Logger logger) {
        this.folder = folder;
        this.enabled = s.logEnabled;
        this.filename = s.logFilename;
        this.maxBytes = s.logMaxBytes;
        this.logger = logger;
    }

    synchronized void write(String message) {
        if (!enabled) return;
        try {
            if (!folder.exists() && !folder.mkdirs()) return;
            File file = new File(folder, filename);
            if (maxBytes > 0 && file.exists() && file.length() > maxBytes) {
                File old = new File(folder, filename + ".1");
                if (old.exists()) old.delete();
                file.renameTo(old);
            }
            String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            try (Writer w = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8)) {
                w.write("[" + time + "] " + sanitize(message) + System.lineSeparator());
            }
        } catch (IOException ex) {
            logger.warning("Could not write security log: " + ex.getMessage());
        }
    }

    // player controlled text ends up in here, so no line breaks and no endless lines
    static String sanitize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(s.length(), MAX_LINE));
        for (int i = 0; i < s.length() && sb.length() < MAX_LINE; i++) {
            char c = s.charAt(i);
            sb.append(c < 0x20 || c == 0x7f ? '?' : c);
        }
        if (s.length() > MAX_LINE) sb.append("...(truncated)");
        return sb.toString();
    }

    static String summarize(Set<String> nodes) {
        List<String> sorted = new ArrayList<>(nodes);
        Collections.sort(sorted);
        if (sorted.size() <= PREVIEW) return sorted.toString();
        return sorted.subList(0, PREVIEW) + " ...(+" + (sorted.size() - PREVIEW) + " more)";
    }
}
