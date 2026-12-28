package org.nmox.studio.rack;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * A program for a test to start that every system has: a {@code main} of
 * the test's own, run by the Java the tests run on. A test that starts
 * {@code /bin/sh} instead cannot run on Windows, and what it proves about
 * the product is then proven nowhere but on a Mac and on Linux.
 */
public final class JavaChild {

    private JavaChild() {
    }

    /** The command that runs {@code main}'s own main method; the class must need nothing but the JDK. */
    public static List<String> command(Class<?> main, String... args) {
        List<String> command = new ArrayList<>(List.of(
                new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp",
                new File(URI.create(main.getProtectionDomain().getCodeSource().getLocation().toString())).getPath(),
                main.getName()));
        command.addAll(List.of(args));
        return command;
    }

    /** It prints each variable it is asked for as {@code NAME=value}, all on one line; one that is not set is empty. */
    public static final class Prints {

        public static void main(String[] names) {
            StringBuilder line = new StringBuilder();
            for (String name : names) {
                String value = System.getenv(name);
                line.append(line.isEmpty() ? "" : " ").append(name).append('=').append(value == null ? "" : value);
            }
            System.out.println(line);
        }
    }
}
