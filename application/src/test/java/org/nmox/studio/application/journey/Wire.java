package org.nmox.studio.application.journey;

import java.util.ArrayList;
import java.util.List;

/**
 * One line of the conversation between the {@link Runner} and the
 * {@link Agent}: fields separated by tabs, with the characters that would
 * break a line written as escapes.
 */
final class Wire {

    private Wire() {
    }

    static String line(List<String> fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append('\t');
            }
            sb.append(fields.get(i).replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r"));
        }
        return sb.toString();
    }

    /** What a line says, without where its text was broken: a long path before a sentence moves the break into it. */
    static String words(String line) {
        return String.join(" ", fields(line)).replaceAll("\\s+", " ");
    }

    static List<String> fields(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\t') {
                out.add(field.toString());
                field.setLength(0);
            } else if (c == '\\' && i + 1 < line.length()) {
                char next = line.charAt(++i);
                field.append(switch (next) {
                    case 't' -> '\t';
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    default -> next;
                });
            } else {
                field.append(c);
            }
        }
        out.add(field.toString());
        return out;
    }
}
