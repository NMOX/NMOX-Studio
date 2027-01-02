package org.nmox.studio.ui.gettingstarted;

import java.util.Set;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GettingStartedTest {

    @Test
    @DisplayName("Three steps, in the order of a first session, counted and phrased as 'n of 3'; what is below them is not counted")
    void arithmetic() {
        assertThat(GettingStarted.STEPS).extracting(GettingStarted.Step::key).containsExactly("project", "run", "change");
        assertThat(GettingStarted.MORE).extracting(GettingStarted.Step::key).containsExactly("learn", "kvasir", "agent");
        assertThat(GettingStarted.progress(Set.of())).isEqualTo("0 of 3");
        assertThat(GettingStarted.progress(Set.of("project", "learn"))).isEqualTo("1 of 3");
        // an unknown key never counts
        assertThat(GettingStarted.done(Set.of("project", "bogus"))).isEqualTo(1);
    }

    @Test
    @DisplayName("The first door is New Project, and the next step is the first untouched one")
    void next() {
        assertThat(GettingStarted.STEPS.get(0).target().id()).endsWith("NewProjectAction");
        assertThat(GettingStarted.next(Set.of()).key()).isEqualTo("project");
        assertThat(GettingStarted.next(Set.of("project", "change")).key()).isEqualTo("run");
        assertThat(GettingStarted.next(Set.of("project", "run", "change"))).isNull();
    }

    @Test
    @DisplayName("The column goes when the three are done: no AI has to be asked and no agent connected first")
    void visibility() {
        assertThat(GettingStarted.visible(Set.of(), false)).isTrue();
        assertThat(GettingStarted.visible(Set.of(), true)).isFalse();
        assertThat(GettingStarted.visible(Set.of("project", "run", "kvasir", "learn", "agent"), false)).isTrue();
        assertThat(GettingStarted.visible(Set.of("project", "run", "change"), false)).isFalse();
    }

    @Test
    @DisplayName("Every step is a door: its target's action id exists in the generated layer, or it names a window or a guide anchor (v2.69.9 — the walk found the rows inert)")
    void everyStepOpensSomething() throws Exception {
        String layer = Files.readString(Path.of("target/classes/META-INF/generated-layer.xml"));
        for (GettingStarted.Step s : java.util.stream.Stream.concat(GettingStarted.STEPS.stream(), GettingStarted.MORE.stream()).toList()) {
            GettingStarted.Target t = s.target();
            assertThat(t).as("step %s has a target", s.key()).isNotNull();
            switch (t.kind()) {
                // the layer nests folders (Actions → category → the .instance
                // file); an action WITH a menu reference also carries its flat
                // path in a shadow attribute, which is all the first cut read —
                // a door with no menu item (the Agent Port's, v2.84.0) is
                // registered just as well
                case ACTION -> assertThat(registered(layer, t.category(), t.id()))
                        .as("step %s: the action %s/%s must be registered — a dead id is a silent dud", s.key(), t.category(), t.id())
                        .isTrue();
                case WINDOW -> assertThat(t.id()).as("step %s names a TopComponent", s.key()).endsWith("TopComponent");
                case GUIDE -> assertThat(t.id()).as("step %s names a guide anchor", s.key()).startsWith("#");
            }
        }
    }

    private static boolean registered(String layer, String category, String id) {
        String instance = id.replace('.', '-') + ".instance";
        if (layer.contains("Actions/" + category + "/" + instance)) {
            return true;
        }
        int actions = layer.indexOf("<folder name=\"Actions\">");
        if (actions < 0) {
            return false;
        }
        int cat = layer.indexOf("<folder name=\"" + category + "\">", actions);
        if (cat < 0) {
            return false;
        }
        int end = layer.indexOf("</folder>", layer.indexOf("<file ", cat) < 0 ? cat : cat);
        // the category folder's own closing tag: the first "</folder>" after
        // its last nested file — scan files until a closing tag at this depth
        int depth = 1;
        int i = cat + 1;
        while (i < layer.length() && depth > 0) {
            int open = layer.indexOf("<folder ", i);
            int close = layer.indexOf("</folder>", i);
            if (close < 0) {
                break;
            }
            if (open >= 0 && open < close) {
                depth++;
                i = open + 1;
            } else {
                depth--;
                end = close;
                i = close + 1;
            }
        }
        return layer.substring(cat, end).contains("name=\"" + instance + "\"");
    }

    @Test
    @DisplayName("The Welcome builds every step row as a link, never a label (source law)")
    void rowsAreLinks() throws Exception {
        String src = Files.readString(Path.of("src/main/java/org/nmox/studio/ui/MainWindow.java"));
        int start = src.indexOf("private void paintGettingStarted(");
        int end = src.indexOf("gettingStarted.revalidate();", start);
        String body = src.substring(start, end);
        assertThat(body).as("rows ride stepLink — a JLabel row is the v2.66.0 dud").contains("stepLink(").doesNotContain("new JLabel(");
    }

    @Test
    @DisplayName("The checklist is FIRST STEPS (START already names the launchpad verbs), and the save tick is listener-driven while the Welcome is open")
    void firstStepsAndTheSavesListener() throws Exception {
        String src = Files.readAllLines(Path.of("src/main/java/org/nmox/studio/ui/MainWindow.java"))
                .stream().filter(l -> !l.strip().startsWith("//") && !l.strip().startsWith("*")).collect(java.util.stream.Collectors.joining("\n"));
        // v2.97.0 (the l10n arc): the heading is a bundle value; read it there
        java.util.Properties english = new java.util.Properties();
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(
                Path.of("target/classes/org/nmox/studio/ui/Bundle.properties"))) {
            english.load(in);
        }
        assertThat(english.getProperty("MainWindow_columnFirstSteps", ""))
                .isEqualTo("FIRST STEPS");
        assertThat(english.values()).as("the old heading is gone").doesNotContain("GETTING STARTED");
        assertThat(src).as("a file is saved while the person looks at the editor: the Welcome listens for its whole OPEN life")
                .contains("FileUtil.removeFileChangeListener(savesListener)").contains("GettingStartedSignals.saved(written.getFile())");
        int opened = src.indexOf("public void componentOpened()");
        int attach = src.indexOf("FileUtil.addFileChangeListener(savesListener)");
        int earlyReturn = src.indexOf("return;", opened);
        assertThat(attach).as("attached in componentOpened").isGreaterThan(opened);
        assertThat(attach).as("… BEFORE the welcomeShown early return, or every later start never listens").isLessThan(earlyReturn);
        assertThat(src.indexOf("public void componentClosed()")).as("detached in componentClosed")
                .isLessThan(src.indexOf("FileUtil.removeFileChangeListener(savesListener)"));
    }
}
