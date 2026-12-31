package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every question asked by a window that follows the project says what
 * happens when the project changes under it (3.24.13).
 *
 * <p>A modal dialog runs the event thread, and a balloon stays up for as
 * long as nobody clicks it. The project can change under both, and then the
 * answer reaches a window that shows another project. That defect was fixed
 * window by window from 3.4 to 3.24, each time after somebody had met it.
 * This test holds the list, {@code asked-in.txt}, against the compiled
 * classes, so a new question fails the build until it is classed:
 *
 * <ul>
 * <li>{@code guarded}: the answer is compared through
 * {@code core.util.AskedIn} after the question. The test sees the
 * comparison and where it stands; without it the row is wrong.</li>
 * <li>{@code captured}: the answer needs no comparison. What it acts on was
 * taken before the question and is handed along. The test cannot see that:
 * the row's words are a reader's claim.</li>
 * <li>{@code display}: nothing follows from the answer.</li>
 * <li>{@code open <n> by <item>}: the defect is known, and the item of
 * {@code tech-debt.md} is open.</li>
 * </ul>
 *
 * <p><b>Who is asked.</b> The followers: a class that listens to
 * {@code ProjectAim} or to the {@code Rack}, or makes an
 * {@code AimFollower}, and every subclass of one. Their parts: a class of
 * the same module that holds a follower in a field, one that a follower or a
 * part makes, and one that raises a follower's balloon. The windows are not
 * named here, so a new one is in the population when it is written.
 *
 * <p><b>What counts.</b> A dialog (the platform's, and a {@code JDialog}
 * where one is made, modal or not), a file chooser and a balloon; not
 * the platform's plain message, which has nothing to answer. A
 * method that asks and returns the answer (a <i>door</i>) counts where it is
 * called, unless it compares the answer itself. The same for a method that
 * raises a balloon with a click it was given, and for a dialog class outside
 * the population that asks and acts.
 *
 * <p><b>What does not.</b> The trust question: it names its folder, and
 * {@code StartedIn.start} refuses a start anywhere else
 * ({@link SpawnSiteTrustLedgerTest}). A popup menu: its items read the
 * window when they are chosen, and most open a question that is counted
 * here. A question behind a field that a test may replace is counted where
 * the field is set, so its row speaks for every caller of the field.
 *
 * <p><b>What the test cannot tell.</b> That there is a comparison after the
 * question is seen; that its verdict is heeded, and that the folder it
 * compares with was taken before the question, is not.
 */
class AskedInLedgerTest {

    private static final Path LEDGER = Path.of("..", "docs", "engineering", "tech-debt.md");
    private static final Path ROWS =
            Path.of("src", "test", "resources", "org", "nmox", "studio", "application", "asked-in.txt");

    private static final Set<String> FOLLOWS = Set.of(
            "org/nmox/studio/core/spi/ProjectAim.addListener",
            "org/nmox/studio/rack/model/Rack.addListener",
            "org/nmox/studio/core/util/AimFollower.<init>");
    private static final String AIM_FOLLOWER = "org.nmox.studio.core.util.AimFollower";

    private static final Set<String> QUESTIONS = Set.of(
            "org/openide/DialogDisplayer.notify", "org/openide/DialogDisplayer.notifyLater",
            "org/openide/DialogDisplayer.notifyFuture", "org/openide/DialogDisplayer.createDialog",
            "org/openide/filesystems/FileChooserBuilder.showOpenDialog",
            "org/openide/filesystems/FileChooserBuilder.showSaveDialog",
            "org/openide/filesystems/FileChooserBuilder.showMultiOpenDialog",
            "javax/swing/JFileChooser.showOpenDialog", "javax/swing/JFileChooser.showSaveDialog",
            "javax/swing/JFileChooser.showDialog",
            "javax/swing/JOptionPane.showConfirmDialog", "javax/swing/JOptionPane.showInputDialog",
            "javax/swing/JDialog.<init>",
            "javax/swing/JOptionPane.showOptionDialog", "javax/swing/JOptionPane.showMessageDialog");
    /** The platform's dialog that only tells. */
    private static final String MESSAGE = "org/openide/NotifyDescriptor$Message.<init>";
    private static final String BALLOON = "org/openide/awt/NotificationDisplayer.notify";
    private static final String COMPARES = "org/nmox/studio/core/util/AskedIn.left";
    private static final Set<String> TRUST_QUESTIONS = Set.of("org.nmox.studio.rack.service.WorkspaceTrust",
            "org.nmox.studio.rack.service.TrustAnswers");

    /** What a reader of the list needs to know about one method. */
    private record Found(List<String> through, int compared) {

        int sites() {
            return through.size();
        }

        Found plus(Found other) {
            List<String> both = new ArrayList<>(through);
            both.addAll(other.through);
            return new Found(both, compared + other.compared);
        }
    }

    /** One row: how many of a method's questions are in each class, and why. */
    private record Row(int guarded, int captured, int display, int open, String item, String why) {

        int sites() {
            return guarded + captured + display + open;
        }
    }

    @Test
    @DisplayName("every question of a window that follows the project is classed in asked-in.txt, and the guarded ones are compared")
    void everyQuestionIsClassed() throws IOException {
        Map<String, Found> found = new Questions(ClassCensus.ofModules(Path.of(".."), SpawnSiteTrustLedgerTest.modules()))
                .found();
        List<String> malformed = new ArrayList<>();
        Map<String, Row> rows = parse(Files.readString(ROWS), malformed);

        assertThat(malformed).as("rows of asked-in.txt that cannot be read").isEmpty();
        assertThat(problems(found, rows)).as("a question is asked over a window that follows the project: say in "
                + "asked-in.txt what happens to the answer when the project has changed").isEmpty();
    }

    @Test
    @DisplayName("an open row names an item of the debt ledger that is open")
    void everyOpenRowHasAnOpenItem() throws IOException {
        String ledger = Files.readString(LEDGER).replace("\r\n", "\n");
        List<String> wrong = new ArrayList<>();
        parse(Files.readString(ROWS), new ArrayList<>()).forEach((method, row) -> {
            if (row.open() > 0 && !Pattern.compile("(?m)^### " + row.item() + "\\. .*\\nStatus: open ")
                    .matcher(ledger).find()) {
                wrong.add(method + " waits for item " + row.item() + ", which is not open in tech-debt.md");
            }
        });
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("the control: a question with no comparison, one compared too early, a balloon without and a part's own are named, the guarded ones are not")
    void aQuestionLeftUnguardedIsNamed() throws IOException {
        Path classes = Path.of("target", "test-classes", "org", "nmox", "studio", "application");
        ClassCensus census = new ClassCensus();
        for (String type : List.of("AskedInFixture", "AskedInFixture$Part", "AskedInFixture$OwnWindow", "AskedInBystander")) {
            census.scan("fixture", Files.readAllBytes(classes.resolve(type + ".class")));
        }
        Map<String, Found> found = new Questions(census).found();
        String fixture = "application.AskedInFixture.";
        Map<String, Row> allGuarded = new LinkedHashMap<>();
        for (String method : List.of("guarded", "unguarded", "comparedTooEarly", "balloonGuarded", "balloonUnguarded",
                "asksForItsWindow")) {
            allGuarded.put(fixture + method, new Row(1, 0, 0, 0, null, "claimed"));
        }
        allGuarded.put(fixture + "ownWindow", new Row(2, 0, 0, 0, null, "claimed"));

        assertThat(found.keySet()).as("a class that follows nothing is left out, a window's part is not")
                .containsExactlyInAnyOrderElementsOf(allGuarded.keySet());
        assertThat(problems(found, allGuarded)).extracting(p -> p.substring(0, p.indexOf(':')))
                .containsExactlyInAnyOrder(fixture + "unguarded", fixture + "comparedTooEarly",
                        fixture + "balloonUnguarded", fixture + "asksForItsWindow", fixture + "ownWindow");

        assertThat(found.get(fixture + "ownWindow").sites()).as("each window once, where it is made").isEqualTo(2);

        allGuarded.remove(fixture + "guarded");
        assertThat(problems(found, allGuarded)).as("a question nobody has classed")
                .anyMatch(p -> p.startsWith(fixture + "guarded: 1 question, not in the list"));
        allGuarded.put(fixture + "gone", new Row(0, 1, 0, 0, null, "claimed"));
        assertThat(problems(found, allGuarded)).as("a row whose question is gone")
                .anyMatch(p -> p.startsWith(fixture + "gone: "));
    }

    private static List<String> problems(Map<String, Found> found, Map<String, Row> rows) {
        List<String> problems = new ArrayList<>();
        found.forEach((method, is) -> {
            Row row = rows.get(method);
            if (row == null) {
                problems.add(method + ": " + is.sites() + " question" + (is.sites() == 1 ? "" : "s")
                        + ", not in the list (through " + is.through() + ", " + is.compared() + " compared)");
            } else if (row.sites() != is.sites()) {
                problems.add(method + ": " + is.sites() + " questions (through " + is.through()
                        + "), and the row classes " + row.sites());
            } else if (row.guarded() != is.compared()) {
                problems.add(method + ": the row says " + row.guarded() + " guarded, and " + is.compared()
                        + " answers are compared through AskedIn after the question");
            }
        });
        rows.keySet().stream().filter(method -> !found.containsKey(method))
                .forEach(method -> problems.add(method + ": in the list, and asks nothing any more"));
        return problems;
    }

    private static final Pattern ROW = Pattern.compile("(\\S+) \\| ([^|]+) \\| (\\S.*)");
    private static final Pattern PART = Pattern.compile("(guarded|captured|display) ([1-9]\\d*)|(open) ([1-9]\\d*) by (\\d+[a-z]?)");

    private static Map<String, Row> parse(String text, List<String> malformed) {
        Map<String, Row> rows = new TreeMap<>();
        for (String line : text.replace("\r\n", "\n").split("\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            Matcher m = ROW.matcher(line);
            if (!m.matches()) {
                malformed.add("not <class>.<method> | <classes> | <why>: " + line);
                continue;
            }
            Map<String, Integer> n = new TreeMap<>();
            String item = null;
            for (String part : m.group(2).split(", ")) {
                Matcher p = PART.matcher(part);
                if (!p.matches()) {
                    malformed.add("neither guarded, captured, display <n> nor open <n> by <item>: " + line);
                    continue;
                }
                boolean open = p.group(3) != null;
                n.merge(open ? "open" : p.group(1), Integer.parseInt(open ? p.group(4) : p.group(2)), Integer::sum);
                item = open ? p.group(5) : item;
            }
            if (rows.put(m.group(1), new Row(n.getOrDefault("guarded", 0), n.getOrDefault("captured", 0),
                    n.getOrDefault("display", 0), n.getOrDefault("open", 0), item, m.group(3))) != null) {
                malformed.add("listed twice: " + m.group(1));
            }
        }
        return rows;
    }

    /** The questions of a census: who asks, and where an answer is compared. */
    private static final class Questions {

        private final ClassCensus census;
        /** {@code type.method} as compiled, a lambda's body apart → its sites in the order of the code. */
        private final Map<String, List<ClassCensus.Site>> bodies = new LinkedHashMap<>();
        private final Map<String, String> sourceOfBody = new LinkedHashMap<>();
        private final Set<String> declared = new TreeSet<>();
        /** Declared with an answer: anything but nothing, and no window or component. */
        private final Set<String> answers = new TreeSet<>();
        private final Set<String> takesAClick = new TreeSet<>();

        private final Set<String> compares = new TreeSet<>();
        private final Set<String> handsOnAComparison = new TreeSet<>();
        private final Set<String> askers = new TreeSet<>();
        private final Set<String> asksAtOnce = new TreeSet<>();
        private final Set<String> settled = new TreeSet<>();
        /** They only tell: a balloon, raised by a method that answers nothing. */
        private final Set<String> tells = new TreeSet<>();
        private final Set<String> raises = new TreeSet<>();
        private final Set<String> population = new TreeSet<>();

        Questions(ClassCensus census) {
            this.census = census;
            for (ClassCensus.Site site : census.sites()) {
                bodies.computeIfAbsent(site.from(), k -> new ArrayList<>()).add(site);
                sourceOfBody.put(site.from(), site.source());
            }
            for (ClassCensus.Declared method : census.declared()) {
                String name = method.type() + "." + method.method();
                declared.add(name);
                String result = method.descriptor().substring(method.descriptor().indexOf(')') + 1);
                if (!result.equals("V") && !result.startsWith("Ljavax/swing/") && !result.startsWith("Ljava/awt/")) {
                    answers.add(name);
                }
                if (method.descriptor().contains("Ljava/awt/event/ActionListener;)")
                        || method.descriptor().contains("Ljava/lang/Runnable;)")) {
                    takesAClick.add(name);
                }
            }
            whoCompares();
            whoAsks();
            whoFollows();
        }

        private static boolean lambda(String body) {
            return body.substring(body.lastIndexOf('.') + 1).startsWith("lambda$");
        }

        /** {@code type.method} where the method is declared, going up from the class it was called on. */
        private String target(ClassCensus.Site site) {
            if (site.ref().name().equals("<init>") && isADialog(site.ref().owner())) {
                // a window of our own, counted once: where it is made, not where it calls its parent
                return isADialog(site.type()) ? "super" : "javax/swing/JDialog.<init>";
            }
            for (String type = site.ref().owner(); type != null; type = census.superOf(type)) {
                if (declared.contains(type + "." + site.ref().name())) {
                    return type + "." + site.ref().name();
                }
            }
            return site.ref().owner() + "." + site.ref().name();
        }

        private boolean isADialog(String type) {
            String up = type;
            while (up != null && !up.equals("javax/swing/JDialog")) {
                up = census.superOf(up);
            }
            return up != null;
        }

        /** The sites of a method in order, each lambda's in the place where the lambda is made. */
        private void walk(String body, boolean inLambda, Set<String> seen, java.util.function.BiConsumer<String, Boolean> visit) {
            if (!seen.add(body)) {
                return;
            }
            for (ClassCensus.Site site : bodies.getOrDefault(body, List.of())) {
                String target = target(site);
                if (site.how().equals("handle") && lambda(target) && site.ref().owner().equals(site.type())) {
                    walk(target, true, seen, visit);
                } else {
                    visit.accept(target, inLambda);
                }
            }
        }

        private void walk(String body, java.util.function.BiConsumer<String, Boolean> visit) {
            walk(body, false, new TreeSet<>(), visit);
        }

        private Set<String> methods() {
            Set<String> methods = new TreeSet<>(bodies.keySet());
            methods.removeIf(Questions::lambda);
            return methods;
        }

        private void whoCompares() {
            // one that asks as well compares the answer to its own question, not to a caller's
            for (String method : methods()) {
                boolean[] asks = {false};
                boolean[] here = {false};
                walk(method, (target, inLambda) -> {
                    asks[0] |= QUESTIONS.contains(target) || target.equals(BALLOON);
                    here[0] |= target.equals(COMPARES);
                });
                if (here[0] && !asks[0]) {
                    compares.add(method);
                }
            }
            // one step further: a method that asks nothing and makes the click that compares
            for (String method : methods()) {
                boolean[] asks = {false};
                boolean[] comparesInTheClick = {false};
                walk(method, (target, inLambda) -> {
                    asks[0] |= QUESTIONS.contains(target) || target.equals(BALLOON);
                    comparesInTheClick[0] |= inLambda && compares.contains(target);
                });
                if (comparesInTheClick[0] && !asks[0] && census.declared().stream().anyMatch(d ->
                        method.equals(d.type() + "." + d.method()) && d.descriptor().endsWith("Ljava/awt/event/ActionListener;"))) {
                    handsOnAComparison.add(method);
                }
            }
        }

        /** The methods that ask, by themselves or through another; the ones that compare the answer are settled. */
        private void whoAsks() {
            boolean grew = true;
            while (grew) {
                grew = false;
                for (String method : methods()) {
                    String source = sourceOfBody.get(method);
                    if (askers.contains(method) || settled.contains(method) || TRUST_QUESTIONS.contains(source)) {
                        continue;
                    }
                    boolean answering = answers.contains(method);
                    boolean[] asks = {false};
                    boolean[] atOnce = {false};
                    boolean[] message = {false};
                    boolean[] balloon = {false};
                    walk(method, (target, inLambda) -> {
                        if (target.equals(MESSAGE)) {
                            message[0] = true;
                        } else if (QUESTIONS.contains(target)) {
                            asks[0] |= !message[0];
                            atOnce[0] |= !message[0] && !inLambda;
                            message[0] = false;
                        }
                        boolean own = source.equals(sourceOfBody.get(target));
                        // an answer comes back before the method returns: a question somebody
                        // else will ask, out of a listener made on the way, is not this one's
                        boolean now = !inLambda && (asksAtOnce.contains(target) && own
                                || askers.contains(target) && answers.contains(target) && (own || answering));
                        atOnce[0] |= now;
                        asks[0] |= now || !answering && own && askers.contains(target);
                        balloon[0] |= target.equals(BALLOON);
                    });
                    if (balloon[0] && !answering) {
                        (takesAClick.contains(method) ? raises : tells).add(method);
                    }
                    if (asks[0]) {
                        boolean compared = count(method).compared() > 0;
                        (compared ? settled : askers).add(method);
                        if (atOnce[0] && !compared) {
                            asksAtOnce.add(method);
                        }
                        grew = true;
                    }
                }
            }
        }

        private void whoFollows() {
            for (ClassCensus.Site site : census.sites()) {
                if (FOLLOWS.contains(site.ref().owner() + "." + site.ref().name()) && !site.source().equals(AIM_FOLLOWER)) {
                    population.add(site.source());
                }
            }
            for (String type : census.types()) {
                for (String up = census.superOf(type); up != null; up = census.superOf(up)) {
                    if (census.sourceOf(up) != null && population.contains(census.sourceOf(up))) {
                        population.add(census.sourceOf(type));
                    }
                }
            }
            Map<String, String> moduleOf = new TreeMap<>();
            census.types().forEach(type -> moduleOf.put(census.sourceOf(type), census.moduleOf(type)));
            boolean grew = true;
            while (grew) {
                grew = false;
                for (Map.Entry<String, Set<String>> fields : census.fieldsOf().entrySet()) {
                    String module = moduleOf.get(fields.getKey());
                    grew |= fields.getValue().stream().map(census::sourceOf)
                            .anyMatch(held -> held != null && population.contains(held) && module.equals(moduleOf.get(held)))
                            && population.add(fields.getKey());
                }
            }
            Set<String> parts = new TreeSet<>();
            for (ClassCensus.Site site : census.sites()) {
                String other = census.sourceOf(site.ref().owner());
                if (site.ref().name().equals("<init>") && other != null && population.contains(site.source())
                        && site.module().equals(moduleOf.get(other))) {
                    parts.add(other);
                }
                if (raises.contains(target(site)) && population.contains(other)) {
                    parts.add(site.source());
                }
            }
            population.addAll(parts);
        }

        private boolean isAQuestionTo(String from, String target) {
            if (QUESTIONS.contains(target)) {
                return true;
            }
            String source = sourceOfBody.get(target);
            if (source == null || target.equals(from)) {
                return false;
            }
            boolean outside = !population.contains(source);
            return askers.contains(target) && (answers.contains(target) || outside) || tells.contains(target) && outside;
        }

        /**
         * A comparison settles the question before it. A balloon's comparison
         * is in its click, and the click is made before the balloon is raised.
         */
        private Found count(String method) {
            List<String> sites = new ArrayList<>();
            boolean[] message = {false};
            int[] compared = {0};
            boolean[] waiting = {false};
            int[] clicks = {0};
            walk(method, (target, inLambda) -> {
                if (target.equals(MESSAGE)) {
                    message[0] = true;
                } else if (message[0] && QUESTIONS.contains(target)) {
                    message[0] = false;
                } else if (isAQuestionTo(method, target)) {
                    sites.add(target.substring(target.lastIndexOf('/') + 1));
                    waiting[0] = true;
                } else if (target.equals(BALLOON) || raises.contains(target)) {
                    sites.add(target.substring(target.lastIndexOf('/') + 1));
                    if (clicks[0] > 0) {
                        clicks[0]--;
                        compared[0]++;
                    }
                } else if (target.equals(COMPARES) || compares.contains(target) || handsOnAComparison.contains(target)) {
                    if (waiting[0]) {
                        waiting[0] = false;
                        compared[0]++;
                    } else if (inLambda || handsOnAComparison.contains(target)) {
                        clicks[0]++;
                    }
                }
            });
            return new Found(sites, compared[0]);
        }

        /** {@code <module and package>.<Class>.<method>} → its questions. A door that somebody here calls is counted there. */
        Map<String, Found> found() {
            Set<String> called = new TreeSet<>();
            for (String method : methods()) {
                if (population.contains(sourceOfBody.get(method))) {
                    walk(method, (target, inLambda) -> {
                        if (!target.equals(method) && (raises.contains(target) || answers.contains(target))) {
                            called.add(target);
                        }
                    });
                }
            }
            Map<String, Found> found = new TreeMap<>();
            for (String method : methods()) {
                String source = sourceOfBody.get(method);
                if (!population.contains(source) || TRUST_QUESTIONS.contains(source)
                        || called.contains(method) && (raises.contains(method) || askers.contains(method))) {
                    continue;
                }
                Found here = count(method);
                if (here.sites() > 0) {
                    String name = method.substring(method.lastIndexOf('.') + 1);
                    found.merge(source.replaceFirst("^org\\.nmox\\.studio\\.", "") + "."
                            + (name.equals("<init>") ? "new" : name.equals("<clinit>") ? "static" : name), here, Found::plus);
                }
            }
            return found;
        }
    }
}
