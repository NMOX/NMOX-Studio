package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A checked-in list of numbers that may fall and may not quietly rise,
 * read by {@link StructureRatchetGateTest}.
 *
 * <p>One entry is one line, {@code <name> <number>}. A raised entry keeps
 * its first number and adds the raise and the reason on the same line,
 * {@code <name> <number> +<more> <why>}, so a reader of the list sees what
 * was given up and for what.
 *
 * <p>The entries are sorted and a blank line stands between two of them.
 * The blank line is for git: several units land on one day, and git
 * reports a conflict when two branches change neighbouring lines
 * (measured with {@code git merge-file}), and none when an unchanged line
 * lies between them.
 */
final class RatchetList {

    /** The entry's place in the file, its first number, what was added to it, and why. */
    record Entry(int line, int base, int raise, String reason) {

        int ceiling() {
            return base + raise;
        }
    }

    private static final Pattern ENTRY = Pattern.compile("(\\S+) (\\d+)(?: \\+(\\d+)(?: (\\S.*))?)?");
    /** Where a printed line leaves room for the reason; a line pasted with it still there gives none. */
    private static final String PLACEHOLDER = "<why";
    private static final String WHY = PLACEHOLDER + ", in a few words>";
    private static final Pattern THREE_WORDS = Pattern.compile("\\S+\\s+\\S+\\s+\\S.*");

    private final String file;
    private final Map<String, Entry> entries = new TreeMap<>();
    private final List<String> malformed = new ArrayList<>();

    private RatchetList(String file) {
        this.file = file;
    }

    /** Reads a list from this module's test resources. */
    static RatchetList read(String name) throws IOException {
        Path path = Path.of("src", "test", "resources", "org", "nmox", "studio", "application", name);
        return parse("application/" + path.toString().replace('\\', '/'), Files.readString(path));
    }

    /** The same from text: what is wrong with the list itself is kept, and reported by {@link #problems}. */
    static RatchetList parse(String file, String text) {
        RatchetList list = new RatchetList(file);
        String previous = null;
        boolean spaced = true;
        int number = 0;
        for (String raw : text.replace("\r\n", "\n").split("\n", -1)) {
            number++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                spaced = true;
                continue;
            }
            String at = file + " line " + number + ": ";
            Matcher m = ENTRY.matcher(line);
            if (!m.matches()) {
                list.malformed.add(at + "not <name> <number>, nor <name> <number> +<more> <why>: " + line);
                continue;
            }
            String name = m.group(1);
            if (m.group(3) != null && (m.group(4) == null || !THREE_WORDS.matcher(m.group(4)).matches())) {
                list.malformed.add(at + "a raise says why on its line, in three words or more: " + line);
            } else if (m.group(4) != null && m.group(4).contains(PLACEHOLDER)) {
                list.malformed.add(at + "write the reason where the printed line says " + WHY + ": " + line);
            }
            if (!spaced) {
                list.malformed.add(at + "put a blank line above this entry, so that two branches can change neighbours");
            }
            if (previous != null && previous.compareTo(name) >= 0) {
                list.malformed.add(at + "the list is sorted and names each entry once; this one belongs above " + previous);
            }
            list.entries.put(name, new Entry(number, Integer.parseInt(m.group(2)),
                    m.group(3) == null ? 0 : Integer.parseInt(m.group(3)), m.group(4)));
            previous = name;
            spaced = false;
        }
        return list;
    }

    Map<String, Entry> entries() {
        return entries;
    }

    /** The first numbers above {@code unlisted}, added up: a raise written over a first number shows here. */
    int recorded(int unlisted) {
        return entries.values().stream().mapToInt(Entry::base).filter(base -> base > unlisted).sum();
    }

    /**
     * Everything wrong between the list and what was measured, each with
     * the line to write.
     *
     * @param measured name to number, everything the tree holds
     * @param unlisted the ceiling of a name the list does not have
     * @param slack how far below its ceiling an entry may be before the list must follow it down
     * @param unit what is counted, for the message
     * @param instead what to do rather than raise
     * @param total the constant that holds {@link #recorded}, for the message: it follows the first numbers down
     */
    List<String> problems(Map<String, Integer> measured, int unlisted, int slack, String unit, String instead,
            String total) {
        List<String> out = new ArrayList<>(malformed);
        measured.forEach((name, now) -> {
            Entry entry = entries.get(name);
            int ceiling = entry == null ? unlisted : entry.ceiling();
            if (now > ceiling) {
                int base = entry == null ? unlisted : entry.base();
                String said = entry == null || entry.reason() == null ? "" : entry.reason() + "; ";
                out.add(name + " has " + now + " " + unit + " and its ceiling is " + ceiling + ". " + instead
                        + " If it has to grow, " + (entry == null
                                ? "add this line to " + file + " " + place(name) + " (blank line between entries)"
                                : "change " + file + " line " + entry.line() + " to")
                        + ":\n    " + name + " " + base + " +" + (now - base) + " " + said + WHY);
            }
        });
        entries.forEach((name, entry) -> {
            Integer now = measured.get(name);
            if (now == null) {
                out.add(name + " is no longer in the tree. Give the entry in " + file + " line " + entry.line()
                        + " its new name, or delete it" + lower(entry, unlisted, unlisted, total) + ".");
            } else if (now <= entry.ceiling() - slack || now == 0 && entry.ceiling() > 0) {
                out.add(name + " is down to " + now + " " + unit + " from a ceiling of " + entry.ceiling()
                        + ". Keep what was won: " + edit(name, entry, now, unlisted, total));
            }
        });
        return out;
    }

    /** The edit that brings an entry down; a raise that is still partly used keeps its first number and its reason. */
    private String edit(String name, Entry entry, int now, int unlisted, String total) {
        String line = file + " line " + entry.line();
        if (now <= unlisted) {
            return "delete " + line + lower(entry, unlisted, unlisted, total) + ".";
        }
        if (now > entry.base()) {
            return "change " + line + " to:\n    " + name + " " + entry.base() + " +" + (now - entry.base()) + " "
                    + entry.reason();
        }
        return "change " + line + " to the line below" + lower(entry, now, unlisted, total) + ":\n    " + name + " " + now;
    }

    /** What goes off the total when an entry's first number falls to {@code now}; nothing when it was never in it. */
    private static String lower(Entry entry, int now, int unlisted, String total) {
        if (entry.base() <= unlisted) {
            return "";
        }
        int left = now > unlisted ? now : 0;
        return entry.base() == left ? "" : ", and take " + (entry.base() - left) + " off " + total;
    }

    /** Where a new entry goes, so that nobody has to find it in a sorted list by eye. */
    private String place(String name) {
        Entry above = null;
        for (Map.Entry<String, Entry> e : entries.entrySet()) {
            if (e.getKey().compareTo(name) < 0) {
                above = e.getValue();
            }
        }
        return above == null ? "as the first entry" : "below line " + above.line();
    }
}
