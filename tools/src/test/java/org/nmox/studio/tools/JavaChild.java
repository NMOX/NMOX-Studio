package org.nmox.studio.tools;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * A program for a test to start that every system has: the Java the tests
 * run on. With {@code /bin/sh} in its place a test cannot run on Windows.
 */
public final class JavaChild {

    private JavaChild() {
    }

    /** The command that runs {@code main}'s own main method; the class must need nothing but the JDK. */
    public static List<String> command(Class<?> main, String... args) {
        List<String> command = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow(), "-cp",
                new File(URI.create(main.getProtectionDomain().getCodeSource().getLocation().toString())).getPath(),
                main.getName()));
        command.addAll(List.of(args));
        return command;
    }

    /** The same command as a task of {@code .vscode/tasks.json} writes it. */
    public static String task(Class<?> main, String... args) {
        List<String> command = command(main, args);
        return "\"command\": " + org.json.JSONObject.quote(command.get(0))
                + ", \"args\": " + new org.json.JSONArray(command.subList(1, command.size()));
    }

    /**
     * It does what each argument says, in their order: {@code err:} and a
     * text for the error stream, {@code exit:} and a number to leave with,
     * {@code wait} for a minute of nothing; anything else is a line it says.
     */
    public static final class Does {

        public static void main(String[] args) throws Exception {
            for (String arg : args) {
                if (arg.startsWith("err:")) {
                    System.err.println(arg.substring(4));
                } else if (arg.startsWith("exit:")) {
                    System.exit(Integer.parseInt(arg.substring(5)));
                } else if (arg.equals("wait")) {
                    Thread.sleep(60_000);
                } else {
                    System.out.println(arg);
                }
            }
        }
    }

    /** Its second argument if the last one is the first with every letter one back: it knows a secret nobody can read in it. */
    public static final class Knows {

        public static void main(String[] args) {
            StringBuilder shifted = new StringBuilder();
            args[2].chars().forEach(c -> shifted.append((char) (Character.isLetter(c) ? c + 1 : c)));
            System.out.println(shifted.toString().equals(args[0]) ? args[1] : "something else arrived");
        }
    }
}
