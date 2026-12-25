package cn.iocoder.yudao.module.rental.service.admin;

import java.util.Locale;
import java.util.regex.Pattern;

public final class RentalConcertName {

    static final int MAX_LENGTH = 64;

    private static final Pattern BLANK_RUN = Pattern.compile("[\\s\\p{Z}]+");

    private RentalConcertName() {
    }

    public static String normalize(String raw) {
        return raw == null ? "" : BLANK_RUN.matcher(raw).replaceAll(" ").strip();
    }

    public static String sameShowKey(String name) {
        return normalize(name).toLowerCase(Locale.ROOT);
    }

    static int length(String normalized) {
        return normalized.codePointCount(0, normalized.length());
    }

}
