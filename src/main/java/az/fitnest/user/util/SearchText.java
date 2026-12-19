package az.fitnest.user.util;

import java.util.Locale;

/** Search-term normalisation shared with the SQL side: translate(lower(col), 'ıəöüşçğİ', 'ieouscgi'). */
public final class SearchText {
    public static final int MAX_LENGTH = 100;
    private static final Locale AZ = Locale.forLanguageTag("az");

    private SearchText() {
    }

    /** Folded, LIKE-escaped "%term%" pattern, or null when the term is blank. */
    public static String likePattern(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() > MAX_LENGTH) {
            s = s.substring(0, MAX_LENGTH).trim();
        }
        if (s.isEmpty()) {
            return null;
        }
        String folded = s.replace('İ', 'i').replace('I', 'ı').toLowerCase(AZ)
                .replace('ı', 'i').replace('ə', 'e').replace('ö', 'o')
                .replace('ü', 'u').replace('ş', 's').replace('ç', 'c').replace('ğ', 'g');
        return "%" + folded.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
