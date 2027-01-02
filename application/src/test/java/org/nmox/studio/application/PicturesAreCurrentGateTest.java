package org.nmox.studio.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A picture on a front page shows the product as it is (3.24.33). The tour
 * still showed windows of July in December, for a picture does not fail when
 * the window it shows changes. {@code pictures.txt} holds the day each one was
 * painted, with the sum of its bytes, so a new picture needs a new day; and no
 * day may be before the one the list names, which moves when the layout does.
 */
class PicturesAreCurrentGateTest {

    private static final Path ROOT = Path.of("..");
    private static final Path LIST = Path.of("src/test/resources/org/nmox/studio/application/pictures.txt");
    private static final List<String> PAGES = List.of("README.md", "docs/README.md", "docs/quickstart.md", "docs/tour.md",
            "docs/coming-from-vscode.md", "docs/glossary.md", "docs/faq.md", "docs/whats-new.md", "docs/demo-script.md",
            "ui/src/main/release/website/index.html");
    private static final Pattern PICTURE = Pattern.compile(
            "(?:\\]\\(|(?:src|srcset|data-still)=\")([^)\" ]+\\.(?:png|gif))");

    @Test
    @DisplayName("every picture of a front page is in the list as it is now, and none is older than the list allows")
    void current() throws Exception {
        Map<String, String[]> listed = new TreeMap<>();
        LocalDate oldest = null;
        for (String row : Files.readAllLines(LIST)) {
            if (row.startsWith("oldest ")) {
                oldest = LocalDate.parse(row.substring(7).strip());
            } else if (!row.isBlank() && !row.startsWith("#")) {
                String[] of = row.split(" ", 3);
                listed.put(of[2], of);
            }
        }
        assertThat(oldest).isNotNull();
        List<String> wrong = new ArrayList<>();
        for (String picture : linked()) {
            String[] row = listed.remove(picture);
            String sum = sum(ROOT.resolve(picture));
            if (row == null || !row[1].equals(sum)) {
                wrong.add("not in the list as it is now: " + LocalDate.now() + " " + sum + " " + picture);
            } else if (LocalDate.parse(row[0]).isBefore(oldest)) {
                wrong.add("painted before " + oldest + ": " + picture);
            } else if (LocalDate.parse(row[0]).isAfter(LocalDate.now().plusDays(1))) { // a day ahead somewhere on earth
                wrong.add("painted on a day that has not come: " + picture);
            }
        }
        listed.keySet().forEach(p -> wrong.add("in the list, and on no page: " + p));
        assertThat(wrong).as("look at the picture, paint it anew (scripts/docs-shots.sh), and give it its day").isEmpty();
    }

    private static TreeSet<String> linked() throws Exception {
        TreeSet<String> found = new TreeSet<>();
        for (String page : PAGES) {
            Path file = ROOT.resolve(page);
            Matcher m = PICTURE.matcher(Files.readString(file));
            while (m.find()) {
                if (!m.group(1).startsWith("http")) {
                    found.add(ROOT.relativize(file.getParent().resolve(m.group(1)).normalize()).toString().replace('\\', '/'));
                }
            }
        }
        assertThat(found).as("the pages were read").hasSizeGreaterThan(20);
        return found;
    }

    private static String sum(Path picture) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(picture))).substring(0, 12);
    }
}
