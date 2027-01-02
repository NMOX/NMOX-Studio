package org.nmox.studio.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every sentence in which the product promises something on its front pages is
 * listed in {@code promises.txt} with the test that holds it or the item of
 * the debt ledger that limits it. The population is derived from the pages: the
 * README's facts table with the line below it and its paragraph on the laws,
 * SECURITY.md's five promises, and the questions page's section on what leaves
 * the machine. Up to 3.24.8 four such sentences said more than the code does
 * ("Secrets are keychain-only", "Quitting leaves zero orphan processes"),
 * while the ledger items that limit them had been open for weeks.
 *
 * <p>What this cannot do is judge whether the named test holds the sentence.
 * It makes whoever changes a promise look for the answer.
 */
class PromisesLedgerTest {

    private static final Path REPO = Path.of("..");
    private static final String LOCAL = "this machine only";
    private static final Pattern HOLDER = Pattern.compile("[A-Z]\\w+Test|ledger \\d+");

    /** What is between two texts of a page, both of which have to be there. */
    private static String between(String page, String from, String to) throws IOException {
        String text = Files.readString(REPO.resolve(page), StandardCharsets.UTF_8).replace("\r\n", "\n");
        int start = text.indexOf(from);
        assertThat(start).as(page + " still has \"" + from + "\"").isNotNegative();
        int end = text.indexOf(to, start + from.length());
        assertThat(end).as(page + " still has \"" + to + "\" after \"" + from + "\"").isGreaterThan(start);
        return text.substring(start + from.length(), end);
    }

    /** A page's sentences without their markup; a row of a table is one sentence. */
    static List<String> sentences(String markdown) {
        List<String> out = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        for (String line : (markdown + "\n\n").split("\n", -1)) {
            boolean row = line.startsWith("|");
            if (row || line.isBlank() || line.startsWith("- ")) {
                split(paragraph.toString(), out);
                paragraph.setLength(0);
            }
            if (row) {
                String cells = Stream.of(line.split("\\|")).map(String::strip).filter(c -> !c.isEmpty())
                        .collect(Collectors.joining(" | "));
                if (!cells.matches("[-:| ]*") && cells.contains(" | ")) {
                    out.add(plain(cells));
                }
            } else {
                paragraph.append(' ').append(line.startsWith("- ") ? line.substring(2) : line);
            }
        }
        return out;
    }

    private static void split(String paragraph, List<String> out) {
        String text = plain(paragraph);
        if (!text.isEmpty()) {
            out.addAll(List.of(text.split("(?<=[.?!])\\s+(?=\\p{Lu})")));
        }
    }

    private static String plain(String markdown) {
        return markdown.replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1").replace("**", "").replace("`", "")
                .replaceAll("(?<!\\w)\\*|\\*(?!\\w)", "").replaceAll("\\s+", " ").strip();
    }

    /** The promises as the pages make them, each with its page. */
    private static Map<String, String> promised() throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        for (String s : sentences(between("README.md", "| The facts | |\n", "**Then:**"))) {
            out.put(s, "README.md");
        }
        for (String s : sentences(between("README.md", "**The laws are tests, not intentions.**", "**AI you switch on, with your own key.**"))) {
            out.put(s, "README.md");
        }
        for (String s : sentences(between("SECURITY.md", "Breaking one is a vulnerability.", "Not in scope:"))) {
            out.put(s, "SECURITY.md");
        }
        for (String s : sentences(between("docs/faq.md", "## What leaves my machine?", "\n## "))) {
            out.put(s, "docs/faq.md");
        }
        for (String s : sentences(between("docs/tour.md", "## House laws — enforced by tests, not intentions", "**Install:**"))) {
            out.put(s, "docs/tour.md");
        }
        for (String s : sentences(between("docs/features.md", "## ✅ Proven, not promised", "\n## "))) {
            out.put(s, "docs/features.md");
        }
        // the page the app serves and the site shows, whose English is what the other fourteen languages translate
        Matcher law = Pattern.compile("\"site\\.laws\\.l\\d\": \"([^\"]+)\"").matcher(Files.readString(
                REPO.resolve("ui/src/main/release/website/locales/en.json"), StandardCharsets.UTF_8));
        while (law.find()) {
            out.put(law.group(1), "the site");
        }
        assertThat(out).as("the promises were read").containsValues("the site", "docs/features.md", "docs/tour.md")
                .hasSizeGreaterThan(60);
        return out;
    }

    /** The ledger: a sentence, and on the next line, after "=", what holds it. */
    private static Map<String, List<String>> listed() throws IOException {
        Map<String, List<String>> out = new LinkedHashMap<>();
        String sentence = null;
        for (String line : Files.readAllLines(Path.of(
                "src/test/resources/org/nmox/studio/application/promises.txt"), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            if (!line.startsWith("  = ")) {
                assertThat(sentence).as("a sentence without the line that says what holds it").isNull();
                sentence = line;
                continue;
            }
            assertThat(sentence).as("a holder without a sentence: " + line).isNotNull();
            assertThat(out).as("listed twice").doesNotContainKey(sentence);
            out.put(sentence, List.of(line.substring(4).strip().split(",\\s*")));
            sentence = null;
        }
        assertThat(sentence).as("a sentence without the line that says what holds it").isNull();
        return out;
    }

    @Test
    @DisplayName("each promise of the README, SECURITY.md, the tour, the features page, the site and the questions page is listed, and nothing listed is gone from them")
    void everyPromiseIsListed() throws IOException {
        Map<String, String> promised = promised();
        Map<String, List<String>> listed = listed();
        List<String> problems = new ArrayList<>();
        promised.forEach((sentence, page) -> {
            if (!listed.containsKey(sentence)) {
                problems.add(page + " promises, and promises.txt does not list: " + sentence);
            }
        });
        listed.keySet().stream().filter(s -> !promised.containsKey(s))
                .forEach(s -> problems.add("promises.txt lists what no page says any more: " + s));
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("each holder is a test that exists or an item of the debt ledger that exists; \"not held\" says in words why a sentence has neither")
    void everyHolderExists() throws IOException {
        Set<String> tests = new TreeSet<>();
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path module : modules.map(m -> m.resolve("src/test/java")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> files = Files.walk(module)) {
                    files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith("Test.java"))
                            .forEach(n -> tests.add(n.substring(0, n.length() - 5)));
                }
            }
        }
        Set<String> items = new TreeSet<>();
        for (String file : List.of("tech-debt.md", "tech-debt-closed.md")) {
            Matcher heading = Pattern.compile("(?m)^### (\\d+)\\. ")
                    .matcher(Files.readString(REPO.resolve("docs/engineering").resolve(file), StandardCharsets.UTF_8));
            while (heading.find()) {
                items.add("ledger " + heading.group(1));
            }
        }
        assertThat(tests).as("the tests were found").hasSizeGreaterThan(1000);
        assertThat(items).as("the ledger was read").hasSizeGreaterThan(100);
        List<String> problems = new ArrayList<>();
        listed().forEach((sentence, holders) -> {
            if (String.join(", ", holders).matches("not held: .{20,}")) {
                return;
            }
            for (String holder : holders) {
                if (!HOLDER.matcher(holder).matches() || !tests.contains(holder) && !items.contains(holder)) {
                    problems.add("\"" + holder + "\" is no test and no ledger item, for: " + sentence);
                }
            }
        });
        assertThat(problems).isEmpty();
    }

    /** Each class that opens a connection, and the words of the questions page that tell of it. */
    private static final Map<String, String> NETWORK_DOORS = Map.ofEntries(
            Map.entry("apiclient/ApiClient", "API Studio sends the request"),
            Map.entry("core/HttpClientFactory", "network requests the product makes"),
            Map.entry("core/LoopbackUrls", "The fourth may be this machine"),
            Map.entry("dbstudio/CouchBackend", "DB Studio connects to a database"),
            Map.entry("dbstudio/DbClient", "DB Studio connects to a database"),
            Map.entry("dbstudio/DocsDb", LOCAL),
            Map.entry("dbstudio/MongoBackend", "DB Studio connects to a database"),
            Map.entry("editor/DapDebugAction", "attach configuration connects to the address"),
            Map.entry("editor/DapProxy", LOCAL),
            Map.entry("infra/CloudHttp", "DigitalOcean, Hetzner or Cloudflare"),
            Map.entry("rack/BeaconDevice", "BEACON or HTTP device"),
            Map.entry("rack/HttpDevice", "BEACON or HTTP device"),
            Map.entry("rack/KvasirClient", "KVASIR, the AI helper, sends"),
            Map.entry("ui/UpdateCheck", "from api.github.com"),
            Map.entry("ui/IrcClient", "IRC connects when"),
            Map.entry("ui/ReleaseUpdates", "The plugin catalog, updates.xml"),
            Map.entry("web3/JsonRpcClient", "Ordinary JSON-RPC requests"),
            Map.entry("web3/WatchSocket", "over a WebSocket"));

    @Test
    @DisplayName("\"the whole list\": each class of the product that opens a connection is told of on the questions page, or talks to this machine only")
    void everyNetworkDoorIsTold() throws IOException {
        Pattern opens = Pattern.compile("HttpClientFactory|HttpClient\\.new|\\.openConnection\\(|new Socket\\(|SSLSocket|newWebSocketBuilder|DriverManager|MongoClients\\.create|SocketChannel|DatagramSocket");
        Set<String> doors = new TreeSet<>();
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path module : modules.filter(m -> Files.isDirectory(m.resolve("src/main/java")) && !m.endsWith("NMOX-Studio-sample")).toList()) {
                try (Stream<Path> files = Files.walk(module.resolve("src/main/java"))) {
                    for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                        String code = Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
                        if (opens.matcher(code).find()) {
                            doors.add(module.getFileName() + "/" + file.getFileName().toString().replace(".java", ""));
                        }
                    }
                }
            }
        }
        assertThat(doors).as("a class that opens a connection: tell of it in docs/faq.md, What leaves my machine?, and list it here")
                .isEqualTo(new TreeSet<>(NETWORK_DOORS.keySet()));
        String told = plain(between("docs/faq.md", "## What leaves my machine?", "\n## "));
        NETWORK_DOORS.forEach((door, words) -> {
            if (!words.equals(LOCAL)) {
                assertThat(told).as(door).contains(words);
            }
        });
    }
}
