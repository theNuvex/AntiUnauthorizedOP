// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

final class Text {

    private Text() {
    }

    static String color(String s) {
        return s == null ? "" : s.replace('&', '\u00a7');
    }
}
