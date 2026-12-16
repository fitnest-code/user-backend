package az.fitnest.user.landing;

import java.util.Locale;

public enum LandingLanguage {
    AZ, EN, RU;

    /** Anything unknown reads as Azerbaijani, the language the content is written in. */
    public static LandingLanguage from(String value) {
        return switch (value == null ? "" : value.trim().toLowerCase(Locale.ROOT)) {
            case "en" -> EN;
            case "ru" -> RU;
            default -> AZ;
        };
    }
}
