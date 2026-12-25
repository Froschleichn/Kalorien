package de.froschleichn.nebel;

import android.content.ComponentName;
import android.content.pm.LauncherActivityInfo;
import android.os.UserHandle;

import java.text.Normalizer;
import java.util.Locale;

/** Eine startbare App (je Nutzerprofil). */
final class AppEntry {
    final LauncherActivityInfo info;
    final ComponentName component;
    final UserHandle user;
    final String label;
    final String key;
    /** Kleingeschrieben und ohne Akzente, fuer Suche und Buchstabenleiste. */
    final String plain;

    AppEntry(LauncherActivityInfo info, long userSerial) {
        this.info = info;
        this.component = info.getComponentName();
        this.user = info.getUser();
        this.label = String.valueOf(info.getLabel()).trim();
        this.key = component.flattenToString() + "|" + userSerial;
        this.plain = plain(label);
    }

    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    char letter() {
        if (plain.isEmpty()) return '#';
        char c = Character.toUpperCase(plain.charAt(0));
        return Character.isLetter(c) ? c : '#';
    }
}
