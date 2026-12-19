package az.fitnest.user.util;

import java.util.Locale;

/** Azerbaijani-safe fold; SQL twin: translate(lower(col), 'ıəöüşçğİ', 'ieouscgi'). */
public final class NameFold {
    private static final Locale AZ = Locale.forLanguageTag("az");

    private NameFold() {}

    public static String normalize(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() > 100) s = s.substring(0, 100).trim();
        return s.isEmpty() ? null : s;
    }

    public static String fold(String s) {
        return s.replace('İ', 'i').replace('I', 'ı').toLowerCase(AZ)
                .replace('ı', 'i').replace('ə', 'e').replace('ö', 'o')
                .replace('ü', 'u').replace('ş', 's').replace('ç', 'c').replace('ğ', 'g');
    }

    public static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
