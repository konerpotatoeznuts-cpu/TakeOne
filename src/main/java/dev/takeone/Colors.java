package dev.takeone;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;
import java.util.Locale;

final class Colors {
    private Colors() { }

    static NamedTextColor parse(String s) {
        if (s == null) return null;
        return NamedTextColor.NAMES.value(s.toLowerCase(Locale.ROOT).replace('-', '_'));
    }

    static List<String> names() {
        return List.copyOf(NamedTextColor.NAMES.keys());
    }
}
