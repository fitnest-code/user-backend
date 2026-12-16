package az.fitnest.user.service.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** CSV that Excel opens correctly: UTF-8 mark, quoted text, and no cell that runs as a formula. */
final class Csv {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private Csv() {
    }

    static String of(List<String> header, Stream<String> rows) {
        return "﻿" + Stream.concat(Stream.of(row(header.toArray())), rows)
                .collect(Collectors.joining("\r\n", "", "\r\n"));
    }

    static String row(Object... cells) {
        return Stream.of(cells).map(Csv::cell).collect(Collectors.joining(","));
    }

    /** At most two decimals, without trailing zeros. */
    static String number(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String cell(Object value) {
        return switch (value) {
            case null -> "";
            case Double d -> number(d);
            case Number n -> n.toString();
            case LocalDateTime time -> time.format(DATE);
            default -> {
                String text = value.toString();
                // Names come from customers: "=..." would be a formula in the admin's Excel.
                String safe = !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0 ? "'" + text : text;
                yield "\"" + safe.replace("\"", "\"\"") + "\"";
            }
        };
    }
}
