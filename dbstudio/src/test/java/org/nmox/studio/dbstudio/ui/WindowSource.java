package org.nmox.studio.dbstudio.ui;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DB Studio's window as text, for the tests that hold how it is wired: the
 * window and every class that was taken out of it (3.24, package D6), joined.
 * "One gesture applies" is a claim about all of them, so a test that read
 * one file would stop seeing the others.
 *
 * <p>The window comes last. Where it keeps a one-line door to a method that
 * moved, the first declaration found is then the method and not the door.
 */
public final class WindowSource {

    private static final Path UI = Path.of("src/main/java/org/nmox/studio/dbstudio/ui");
    private static final String WINDOW = "DbStudioTopComponent";

    /** The classes the window was split into, in reading order. */
    private static final List<String> PARTS = List.of(
            "PendingConnections",
            "RunHistory",
            "StatementRuns",
            "ConnectionOffers",
            "SavedQueries",
            "ResultsPane",
            "ConnectionsTree");

    private WindowSource() {
    }

    /** All of it, with {@code \n} line ends whatever the checkout has. */
    public static String read() throws IOException {
        try (Stream<Path> files = Files.list(UI)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString().replace(".java", "");
                if (text(name).contains("private final DbStudioTopComponent window;")) {
                    assertThat(PARTS).as("a class that works on the window is read with it").contains(name);
                }
            }
        }
        StringBuilder all = new StringBuilder();
        for (String part : PARTS) {
            all.append(text(part)).append('\n');
        }
        return all.append(text(WINDOW)).toString();
    }

    /**
     * What declares the field or method {@code name}: the window, or the
     * class that was taken out of it. A test that reaches a member by its
     * name asks here, and does not have to know which class it lives in.
     */
    static Object holder(DbStudioTopComponent window, String name) throws IllegalAccessException {
        if (declares(DbStudioTopComponent.class, name)) {
            return window;
        }
        for (Field field : DbStudioTopComponent.class.getDeclaredFields()) {
            if (PARTS.contains(field.getType().getSimpleName()) && declares(field.getType(), name)) {
                field.setAccessible(true);
                return field.get(window);
            }
        }
        throw new AssertionError("neither the window nor a part of it has " + name);
    }

    private static boolean declares(Class<?> type, String name) {
        return Stream.concat(Stream.of(type.getDeclaredFields()), Stream.of(type.getDeclaredMethods()))
                .anyMatch(member -> member.getName().equals(name));
    }

    private static String text(String name) throws IOException {
        return Files.readString(UI.resolve(name + ".java"), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
