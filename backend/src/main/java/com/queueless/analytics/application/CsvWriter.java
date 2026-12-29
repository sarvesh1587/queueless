package com.queueless.analytics.application;

import java.util.List;
import java.util.stream.Collectors;

/** Writes rows that spreadsheets open safely. */
public final class CsvWriter {

    private CsvWriter() {
    }

    public static String write(List<List<?>> rows) {
        return rows.stream().map(row -> row.stream().map(CsvWriter::cell).collect(Collectors.joining(",")))
                .collect(Collectors.joining("\r\n", "", "\r\n"));
    }

    /**
     * A name such as "=cmd()" would run as a formula when the file is opened, so an apostrophe goes in front.
     * Numbers are written by us and may start with a minus sign.
     */
    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (value instanceof String && !text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return text.matches("(?s).*[\",\r\n].*") ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }
}
