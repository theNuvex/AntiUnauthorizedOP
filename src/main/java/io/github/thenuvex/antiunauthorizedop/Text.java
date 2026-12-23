package io.github.thenuvex.antiunauthorizedop;

final class Text {

    private Text() {
    }

    static String color(String s) {
        return s == null ? "" : s.replace('&', '\u00a7');
    }
}
