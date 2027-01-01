package org.nmox.studio.ui.tasks;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.nmox.studio.core.spi.ProjectAim;
import org.nmox.studio.core.util.SelfWriteTracker;
import org.nmox.studio.rack.service.Heard;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.Lookup;
import org.openide.util.RequestProcessor;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the Task Board asks is answered on the board it was asked over
 * (3.24.13). A dialog runs the event thread, so another project can be
 * opened, or the same board pulled, while it is up. The answer then changed
 * the board that was loaded by that time, most often by position: the column
 * renamed, or deleted with its cards, was whichever stood in that place.
 */
class BoardAnswersTest {

    @TempDir Path tmp;
    private File shop;
    private File blog;
    private final Aim aim = new Aim();
    private final Person person = new Person();
    private final AskedOfThePerson events = new AskedOfThePerson(person);
    private final List<String> refused = new java.util.concurrent.CopyOnWriteArrayList<>();
    private TasksTopComponent window;

    /** Everything on the board that asks before it changes something. */
    enum Gesture {
        NEW_CARD(t -> t.button("New card").doClick()),
        NEW_COLUMN(t -> t.button("New column").doClick()),
        EDIT_CARD(t -> t.cardMenu("Edit…")),
        DELETE_CARD(t -> t.cardMenu("Delete…")),
        SET_LABEL(t -> t.cardMenu("Set Label…")),
        MARK_BLOCKED(t -> t.cardMenu("Mark Blocked…")),
        RENAME_COLUMN(t -> t.columnMenu(1, "Rename…")),
        WIP_LIMIT(t -> t.columnMenu(1, "Set WIP Limit…")),
        DELETE_COLUMN(t -> t.columnMenu(1, "Delete Column…")),
        EDIT_SPRINT(t -> t.call("editSprint")),
        CLOSE_SPRINT(t -> t.call("closeSprint")),
        EDIT_RETRO(t -> t.call("editRetroDialog"));

        /** What a person wrote into its fields, or null where there is nothing to write. */
        String typed() {
            return switch (this) {
                case DELETE_CARD, DELETE_COLUMN, CLOSE_SPRINT -> null;
                case WIP_LIMIT -> "7";
                case NEW_CARD, EDIT_CARD, MARK_BLOCKED -> "typed\ntyped";
                case EDIT_SPRINT -> "typed\n1970-01-01\n1970-01-01";
                default -> "typed";
            };
        }

        final Consumer<BoardAnswersTest> press;

        Gesture(Consumer<BoardAnswersTest> press) {
            this.press = press;
        }
    }

    @BeforeEach
    void twoBoards() throws Exception {
        java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().push(events);
        shop = Files.createDirectory(tmp.resolve("shop")).toFile();
        blog = Files.createDirectory(tmp.resolve("blog")).toFile();
        write(shop, "shop");
        write(blog, "blog");
        assertThat(TasksIO.fileFor(blog).setLastModified(1_700_000_000_000L)).as("two files, two stamps").isTrue();
        aim.at = shop;
        edt(() -> {
            window = new TasksTopComponent();
            window.aims = () -> aim;
            window.componentShowing();
            window.componentHidden(); // no ticker in a test
        });
        settle();
        assertThat(shown()).contains("shop card");
        Heard.into(refused);
    }

    private static void write(File dir, String name) throws Exception {
        TasksIO.save(dir, board(name), new SelfWriteTracker());
    }

    private static TaskBoard board(String name) {
        TaskBoard b = TaskBoard.starter(name + " todo", name + " doing", name + " done");
        b.addCard(0, name + " card", "");
        b.addCard(1, name + " second", "");
        b.setSprint(name + " sprint", 1_000_000L, 2_000_000L);
        return b;
    }

    @AfterEach
    void nobodyListens() throws Exception {
        Heard.stop();
        Heard.offTheLine();
        SwingUtilities.invokeAndWait(events::leave);
    }

    @Test
    @DisplayName("a card the disk refused is still there after the tab was hidden and shown, or its loss is said")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void aRefusedCardAndTheNextLook() throws Exception {
        assertThat(shop.setWritable(false)).isTrue();
        try {
            person.typed = "refused by the disk";
            edt(() -> button("New card").doClick());
            settle();
            assertThat(refused).as("the control: the refusal was said").hasSize(1);
            assertThat(shown()).contains("refused by the disk");
            refused.clear();
            edt(() -> { window.componentShowing(); window.componentHidden(); });
            settle();
            assertThat(shown().contains("refused by the disk") || !refused.isEmpty())
                    .as("on screen: " + shown()).isTrue();
        } finally {
            shop.setWritable(true);
        }
    }

    @Test
    @DisplayName("two cards the disk refused, and a pull over them: both are given back")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void refusedCardsAndAPull() throws Exception {
        assertThat(shop.setWritable(false)).isTrue();
        try {
            for (String t : List.of("first", "second")) {
                person.typed = t;
                edt(() -> button("New card").doClick());
                settle();
            }
        } finally {
            shop.setWritable(true);
        }
        String pulled = board("pulled").toJson();
        put(shop, pulled);
        edt(() -> { window.componentShowing(); window.componentHidden(); });
        settle();
        assertThat(text(shop)).isEqualTo(pulled);
        assertThat(person.givenBack).singleElement().asString().contains("first", "second");
    }

    @Test
    @DisplayName("a card the disk refused is written when the tab is shown again and the disk takes it")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: a folder on Windows has no write bit that Java can take away")
    void aRefusedCardIsTriedAgain() throws Exception {
        assertThat(shop.setWritable(false)).isTrue();
        try {
            person.typed = "refused by the disk";
            edt(() -> button("New card").doClick());
            settle();
            assertThat(text(shop)).doesNotContain("refused by the disk");
        } finally {
            shop.setWritable(true);
        }
        edt(() -> { window.componentShowing(); window.componentHidden(); });
        settle();
        assertThat(text(shop)).contains("refused by the disk");
    }

    @Test
    @DisplayName("control: over the product's own aim and rack, cards twice in a row, a fresh folder, closed and opened, there and back")
    void ordinaryUse() throws Exception {
        org.nmox.studio.rack.model.Rack rack = org.nmox.studio.rack.service.RackService.getDefault().getRack();
        File before = rack.getProjectDir();
        try {
            rack.setProjectDir(shop);
            TasksTopComponent[] w = new TasksTopComponent[1];
            edt(() -> {
                w[0] = new TasksTopComponent();
                assertThat(w[0].aims.get()).as("the rack's aim").isNotNull();
                w[0].componentShowing();
            });
            window = w[0];
            settle();
            for (String t : List.of("one", "two", "three")) {
                person.typed = t;
                edt(() -> button("New card").doClick());
            }
            rack.setProjectDir(blog);
            settle();
            person.typed = "blog one";
            edt(() -> button("New card").doClick());
            File fresh = Files.createDirectory(tmp.resolve("fresh")).toFile();
            rack.setProjectDir(fresh);
            settle();
            person.typed = "fresh one";
            edt(() -> button("New card").doClick());
            person.typed = "fresh two";
            edt(() -> button("New card").doClick());
            settle();
            edt(() -> { window.componentHidden(); window.componentShowing(); });
            person.typed = "fresh three";
            edt(() -> button("New card").doClick());
            rack.setProjectDir(shop);
            settle();
            person.typed = "four";
            edt(() -> button("New card").doClick());
            settle();
            assertThat(text(shop)).contains("\"one\"", "\"two\"", "\"three\"", "\"four\"").doesNotContain("blog", "fresh");
            assertThat(text(blog)).contains("\"blog one\"").doesNotContain("shop");
            assertThat(text(fresh)).contains("fresh one", "fresh two", "fresh three");
            assertThat(refused).isEmpty();
        } finally {
            edt(() -> window.componentHidden());
            rack.setProjectDir(before);
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Gesture.class)
    @DisplayName("another project is opened under the question: neither board is changed, and that is said")
    void anotherProjectUnderTheQuestion(Gesture gesture) throws Exception {
        String shopBefore = text(shop);
        String blogBefore = text(blog);
        person.meanwhile = () -> {
            aim.at = blog;
            readAgain();
        };

        edt(() -> gesture.press.accept(this));
        settle();

        assertWhatWasTypedIsGivenBack(gesture);
        assertThat(shown()).as("the blog's board is on screen").contains("blog card").doesNotContain("shop card");
        assertThat(text(blog)).as("the board nobody was asked about").isEqualTo(blogBefore);
        assertThat(text(shop)).isEqualTo(shopBefore);
        assertThat(refused).as("said over the arrival sentence of the project")
                .containsExactly(Bundle.TasksTopComponent_boardLeft());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Gesture.class)
    @DisplayName("a pull changes the same board under the question: the pulled board stays as it was pulled, and that is said")
    void aPullUnderTheQuestion(Gesture gesture) throws Exception {
        TaskBoard pulled = board("shop");
        pulled.moveColumn(1, 0);
        String before = pulled.toJson();
        person.meanwhile = () -> {
            put(shop, before);
            readAgain();
        };

        edt(() -> gesture.press.accept(this));
        settle();

        assertThat(text(shop)).isEqualTo(before);
        assertThat(refused).containsExactly(Bundle.TasksTopComponent_boardLeft());
        assertWhatWasTypedIsGivenBack(gesture);
    }

    /** One question, and nothing after an answer that came too late but the person's own words. */
    private void assertWhatWasTypedIsGivenBack(Gesture gesture) {
        if (gesture.typed() == null) {
            assertThat(person.asked).hasSize(1);
            assertThat(person.givenBack).isEmpty();
        } else {
            assertThat(person.asked).hasSize(2).last().isEqualTo(Bundle.TasksTopComponent_whatWasTyped());
            assertThat(person.givenBack).singleElement().asString()
                    .matches("(?s)" + gesture.typed().replace("1970-01-01", "19(69|70)-\\d\\d-\\d\\d"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Gesture.class, names = {"DELETE_CARD", "DELETE_COLUMN", "CLOSE_SPRINT"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a pull lands under the question and the window has not seen it yet: the file stays as it was pulled, and the words are given back")
    void aPullNobodyHasSeen(Gesture gesture) throws Exception {
        TaskBoard pulled = board("shop");
        pulled.moveColumn(1, 0);
        String before = pulled.toJson();
        person.meanwhile = () -> put(shop, before);

        edt(() -> gesture.press.accept(this));
        settle();

        assertThat(text(shop)).isEqualTo(before);
        assertThat(refused).containsExactly(Bundle.TasksTopComponent_changedOutside(TasksIO.FILENAME));
        assertWhatWasTypedIsGivenBack(gesture);
    }

    @Test
    @DisplayName("fields that were emptied are nothing to give back, and a title is one line in every place it is written")
    void nothingButSpaces() throws Exception {
        assertThat(WhatWasTyped.since("a title", "  \n ")).isEmpty();
        assertThat(WhatWasTyped.since("a title", "a title")).isEmpty();
        assertThat(WhatWasTyped.since("", " new ")).isEqualTo("new");
        TaskBoard b = board("shop");
        TaskBoard.Card card = b.addCard(0, "one\n two", "");
        assertThat(card.title()).isEqualTo("one two");
        b.editCard(card.id(), "three\n\tfour", "");
        assertThat(card.title()).isEqualTo("three four");
    }

    @Test
    @DisplayName("a card without an id never takes the one a later card already has")
    void anIdIsNotTaken() {
        String bare = "{\"version\":1,\"columns\":[{\"name\":\"todo\",\"cards\":[{\"title\":\"old\"}]}]}";
        String id = TaskBoard.fromJson(bare).columns().get(0).cards().get(0).id();
        TaskBoard both = TaskBoard.fromJson("{\"version\":1,\"columns\":[{\"name\":\"todo\",\"cards\":["
                + "{\"title\":\"new\"},{\"title\":\"old\",\"id\":\"" + id + "\"}]}]}");
        assertThat(both.columns().get(0).cards().get(1).id()).isEqualTo(id);
        assertThat(both.columns().get(0).cards().get(0).id()).isNotEqualTo(id);
    }

    @Test
    @DisplayName("a dialog that was opened and not written in gives nothing back")
    void nothingWasTyped() throws Exception {
        person.writes = false;
        person.meanwhile = () -> {
            aim.at = blog;
            readAgain();
        };
        edt(() -> button("New card").doClick());
        edt(() -> cardMenuOfTheShop());
        settle();
        assertThat(person.givenBack).isEmpty();
    }

    private void cardMenuOfTheShop() {
        aim.at = shop;
        readAgain();
        cardMenu("Edit…");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Gesture.class)
    @DisplayName("a board that is only read is not asked about: the reason is said, and a card or the retro can be read")
    void aBoardThatIsOnlyRead(Gesture gesture) throws Exception {
        String newer = new org.json.JSONObject(text(shop)).put("version", TaskBoard.FORMAT + 1).toString();
        put(shop, newer);
        edt(() -> call("reload"));
        settle();
        assertThat(shown()).as("the control: shown as it was read").contains("shop card");
        edt(() -> org.openide.awt.StatusDisplayer.getDefault().setStatusText("nothing yet"));

        edt(() -> gesture.press.accept(this));
        settle();

        String[] line = new String[1];
        edt(() -> line[0] = org.openide.awt.StatusDisplayer.getDefault().getStatusText());
        assertThat(line[0]).isEqualTo(Bundle.TasksTopComponent_newer(TasksIO.FILENAME,
                String.valueOf(TaskBoard.FORMAT + 1), String.valueOf(TaskBoard.FORMAT)));
        assertThat(text(shop)).isEqualTo(newer);
        if (gesture == Gesture.EDIT_CARD || gesture == Gesture.EDIT_RETRO) {
            assertThat(person.asked).hasSize(1);
            assertThat(person.editable).as("fields to read, not to write in").isFalse();
            assertThat(person.options).containsExactly(NotifyDescriptor.CANCEL_OPTION);
        } else {
            assertThat(person.asked).isEmpty();
        }
    }

    @Test
    @DisplayName("a file that is only touched is the same board, with a card that has no id, two cards of one id, and a title with two spaces")
    void aTouchedFileIsTheSameBoard() throws Exception {
        org.json.JSONObject file = new org.json.JSONObject(text(shop));
        org.json.JSONArray cards = file.getJSONArray("columns").getJSONObject(0).getJSONArray("cards");
        cards.getJSONObject(0).remove("id");
        cards.put(new org.json.JSONObject().put("id", "one").put("title", "a  wide   title"));
        cards.put(new org.json.JSONObject().put("id", "one").put("title", "its twin"));
        cards.put(new org.json.JSONObject().put("title", "no id either"));
        put(shop, file.toString());
        edt(() -> call("reload"));
        settle();
        person.meanwhile = this::readAgain;
        person.typed = "one  more";

        edt(() -> button("New card").doClick());
        settle();

        assertThat(refused).isEmpty();
        assertThat(text(shop)).contains("\"one more\"").contains("its twin");
        assertThat(TasksIO.load(shop).board().columns().get(0).cards()).extracting(TaskBoard.Card::id).doesNotHaveDuplicates().hasSize(5);
        String written = text(shop);
        assertThat(TaskBoard.fromJson(written).toJson()).as("what is written is read as it was").isEqualTo(written.strip());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Gesture.class)
    @DisplayName("the control: nothing happens under the question, and the board is changed; so it is when the file is read again and says the same")
    void nothingUnderTheQuestion(Gesture gesture) throws Exception {
        String before = text(shop);
        person.meanwhile = this::readAgain;

        edt(() -> gesture.press.accept(this));
        settle();

        assertThat(text(shop)).isNotEqualTo(before);
        assertThat(refused).isEmpty();
        assertThat(shown()).contains("shop");
    }

    @Test
    @DisplayName("the next sprint, offered after one is closed, does not start in the project opened under the offer")
    void theNextSprint() throws Exception {
        String blogBefore = text(blog);
        person.meanwhile = () -> {
            if (person.asked.size() == 2) {
                aim.at = blog;
                readAgain();
            }
        };

        edt(() -> call("closeSprint"));
        settle();

        assertThat(person.asked).as("close it?, start the next?, and no dates for the blog").hasSize(2);
        assertThat(text(blog)).isEqualTo(blogBefore);
        assertThat(text(shop)).as("the shop's was closed, as asked").contains("\"sprints\"");
        assertThat(refused).containsExactly(Bundle.TasksTopComponent_boardLeft());
    }

    @Test
    @DisplayName("a menu left open over a project change: no row of it does anything to the other board")
    void aMenuLeftOpen() throws Exception {
        String blogBefore = text(blog);
        List<AbstractButton> rows = new ArrayList<>();
        edt(() -> {
            rows.addAll(rows(header(1).getComponentPopupMenu()));
            JList<?> list = list();
            list.setSelectedIndex(0);
            rows.addAll(rows(list.getComponentPopupMenu()));
        });
        aim.at = blog;
        edt(() -> call("reload"));
        settle();
        assertThat(rows).hasSize(12);

        for (AbstractButton row : rows) {
            refused.clear();
            edt(row::doClick);
            settle();
            assertThat(refused).as(row.getText()).containsExactly(Bundle.TasksTopComponent_boardLeft());
        }
        assertThat(person.asked).as("nothing is asked about a board that is gone").isEmpty();
        assertThat(text(blog)).isEqualTo(blogBefore);
    }

    @Test
    @DisplayName("a change made while the file is being read again is kept, on screen and through the next change")
    void aChangeDuringALoad() throws Exception {
        edt(() -> {
            call("reload");
            laneIdle(); // read, and not yet shown: that waits for this event to end
            person.typed = "first";
            button("New card").doClick();
        });
        settle();
        assertThat(shown()).contains("first");

        person.typed = "second";
        edt(() -> button("New card").doClick());
        settle();

        assertThat(text(shop)).contains("\"first\"").contains("\"second\"").contains("shop card");
    }

    @Test
    @DisplayName("a pulled board that was read and is not shown yet is not written over by a change to the older one")
    void aPullReadAndNotShown() throws Exception {
        TaskBoard pulled = board("shop");
        pulled.addCard(0, "from the pull", "");
        edt(() -> {
            put(shop, pulled.toJson());
            call("reload");
            laneIdle();
            button("New card").doClick();
        });
        settle();

        assertThat(text(shop)).contains("from the pull");
        assertThat(shown()).contains("from the pull");
        assertThat(refused).as("the change was not written, and that is said")
                .containsExactly(Bundle.TasksTopComponent_changedOutside(TasksIO.FILENAME));
    }

    @Test
    @DisplayName("a change made in one project just before another is shown is saved in the first, and not refused as somebody else's")
    void aChangeJustBeforeTheSwitch() throws Exception {
        edt(() -> {
            aim.at = blog;
            call("reload");
            laneIdle();
            Runnable go = holdLane();
            button("New card").doClick();
            EventQueue.invokeLater(go); // after the blog is shown
        });
        settle();

        assertThat(shown()).contains("blog card");
        assertThat(text(shop)).contains("\"typed\"");
        assertThat(refused).isEmpty();
    }

    @Test
    @DisplayName("the lane writes the board of the moment it was changed, not the one that is being changed meanwhile")
    void theLaneGetsACopy() throws Exception {
        Path seen = tmp.resolve("first-write.json");
        edt(() -> {
            Runnable go = holdLane();
            person.typed = "first";
            button("New card").doClick();
            lane().post(() -> copy(TasksIO.fileFor(shop).toPath(), seen));
            person.typed = "second";
            button("New card").doClick();
            go.run();
        });
        settle();

        assertThat(Files.readString(seen)).contains("\"first\"").doesNotContain("\"second\"");
        assertThat(text(shop)).contains("\"first\"").contains("\"second\"");
    }

    // ---- the window as a person finds it ---------------------------------

    private AbstractButton button(String accessibleName) {
        return find(window, AbstractButton.class,
                b -> accessibleName.equals(b.getAccessibleContext().getAccessibleName())).get(0);
    }

    private void cardMenu(String row) {
        JList<?> list = list();
        list.setSelectedIndex(0);
        choose(list.getComponentPopupMenu(), row);
    }

    private void columnMenu(int column, String row) {
        choose(header(column).getComponentPopupMenu(), row);
    }

    private JList<?> list() {
        return find(window, JList.class, l -> true).get(0);
    }

    private JComponent header(int column) {
        return find(window, JLabel.class, l -> l.getComponentPopupMenu() != null).get(column);
    }

    private static List<AbstractButton> rows(JPopupMenu menu) {
        return find(menu, AbstractButton.class, b -> true);
    }

    private static void choose(JPopupMenu menu, String text) {
        rows(menu).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow().doClick();
    }

    private static <T extends Component> List<T> find(Component root, Class<T> type, Predicate<T> which) {
        List<T> out = new ArrayList<>();
        if (type.isInstance(root) && which.test(type.cast(root))) {
            out.add(type.cast(root));
        }
        if (root instanceof Container c) {
            for (Component child : c.getComponents()) {
                out.addAll(find(child, type, which));
            }
        }
        return out;
    }

    /** One of the window's own gestures whose button opens a menu, which needs a screen. */
    private void call(String method) {
        try {
            Method m = TasksTopComponent.class.getDeclaredMethod(method);
            m.setAccessible(true);
            m.invoke(window);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private String shown() throws Exception {
        List<String> out = new ArrayList<>();
        edt(() -> window.searchSnapshot().forEach(s -> out.add(s[0] + " in " + s[1])));
        return String.join("\n", out);
    }

    private static String text(File dir) throws Exception {
        return Files.readString(TasksIO.fileFor(dir).toPath());
    }

    /** What a pull does, a second later: Linux keeps a file's time in steps of up to 4 ms, and a test is faster than that. */
    private static void put(File dir, String json) {
        File file = TasksIO.fileFor(dir);
        long before = file.lastModified();
        try {
            Files.writeString(file.toPath(), json);
            assertThat(file.setLastModified(before + 1000)).isTrue();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void copy(Path from, Path to) {
        try {
            Files.copy(from, to);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---- threads ---------------------------------------------------------

    private void edt(Runnable gesture) throws Exception {
        SwingUtilities.invokeAndWait(gesture);
    }

    /** Who is asked, whichever event asks: a dialog may also come out of the lane's answer. */
    private static final class AskedOfThePerson extends java.awt.EventQueue {

        private final Person person;

        AskedOfThePerson(Person person) {
            this.person = person;
        }

        @Override
        protected void dispatchEvent(java.awt.AWTEvent event) {
            Lookups.executeWith(new ProxyLookup(Lookups.fixed(person), Lookup.getDefault()),
                    () -> super.dispatchEvent(event));
        }

        void leave() {
            pop();
        }
    }

    /** EDT, inside a dialog: the window reads its file, and the other events run as they do under an open question. */
    private void readAgain() {
        call("reload");
        SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        lane().post(() -> EventQueue.invokeLater(loop::exit));
        assertThat(loop.enter()).isTrue();
    }

    private static RequestProcessor lane() {
        try {
            Field f = TasksTopComponent.class.getDeclaredField("IO_RP");
            f.setAccessible(true);
            return (RequestProcessor) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void laneIdle() {
        lane().post(() -> { }).waitFinished();
    }

    private static Runnable holdLane() {
        CountDownLatch go = new CountDownLatch(1);
        lane().post(() -> {
            try {
                go.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        return go::countDown;
    }

    /** Until the lane, what it handed to the event thread, and what that posted again are done. */
    private void settle() throws Exception {
        for (int round = 0; round < 4; round++) {
            laneIdle();
            edt(() -> { });
        }
    }

    /** A person who types into every field and says yes, after {@link #meanwhile}. */
    private static final class Person extends DialogDisplayer {

        final List<String> asked = new ArrayList<>();
        Runnable meanwhile = () -> { };
        String typed = "typed";
        boolean writes = true;
        final List<String> givenBack = new ArrayList<>();
        boolean editable = true;
        Object[] options;

        @Override
        public Object notify(NotifyDescriptor question) {
            asked.add(question.getTitle());
            if (Bundle.TasksTopComponent_whatWasTyped().equals(question.getTitle())) {
                givenBack.add(find((Component) question.getMessage(), JTextComponent.class, f -> true).get(0).getText());
                return NotifyDescriptor.CANCEL_OPTION;
            }
            meanwhile.run();
            if (question instanceof NotifyDescriptor.InputLine in) {
                in.setInputText("WIP Limit".equals(question.getTitle()) ? "7" : typed);
                return NotifyDescriptor.OK_OPTION;
            }
            if (question instanceof DialogDescriptor form) {
                editable = find((Component) form.getMessage(), JTextComponent.class, JTextComponent::isEditable).size() > 0;
                options = form.getOptions();
                if (!editable) {
                    return NotifyDescriptor.CANCEL_OPTION;
                }
                if (!writes) {
                    return NotifyDescriptor.OK_OPTION;
                }
                for (JTextComponent field : find((Component) form.getMessage(), JTextComponent.class, f -> true)) {
                    if (!(field instanceof JTextField) || !field.getText().matches("\\d{4}-\\d\\d-\\d\\d")) {
                        field.setText(typed);
                    }
                }
                return NotifyDescriptor.OK_OPTION;
            }
            return NotifyDescriptor.YES_OPTION;
        }

        @Override
        public java.awt.Dialog createDialog(DialogDescriptor descriptor) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Aim implements ProjectAim {

        volatile File at;

        @Override
        public File projectDir() {
            return at;
        }

        @Override
        public void aim(File dir) {
            at = dir;
        }

        @Override
        public List<File> recentProjects() {
            return List.of();
        }

        @Override
        public void addListener(Listener listener) {
        }

        @Override
        public void removeListener(Listener listener) {
        }

        @Override
        public void addManifestListener(Consumer<List<Path>> listener) {
        }

        @Override
        public void removeManifestListener(Consumer<List<Path>> listener) {
        }
    }
}
