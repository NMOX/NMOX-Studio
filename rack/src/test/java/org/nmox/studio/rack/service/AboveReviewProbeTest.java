package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule.Above;
import org.nmox.studio.core.trust.TrustRuleFixtures;

/**
 * The probes of the one independent review of what lies above a trusted
 * project (3.23.0), kept: each was red on the code it was written against.
 */
class AboveReviewProbeTest {

    @TempDir
    Path tmp;
    private String homeBefore;
    private Path home;
    private Path outer;
    private Path project;

    @BeforeEach
    void setUp() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        WorkspaceTrust.trust(project.toFile());
    }

    @AfterEach
    void restore() {
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("a folder's name cannot reorder what the question says")
    void bidi() throws Exception {
        Path odd = Files.createDirectories(home.resolve("x\u202Ecod/clone"));
        Files.createFile(odd.getParent().resolve("package.json"));
        Files.createDirectory(odd.getParent().resolve("node_modules"));
        WorkspaceTrust.trust(odd.toFile());
        var start = WorkspaceTrust.start(odd.toFile(), true);
        String text = WorkspaceTrust.aboveText(odd.toFile(), start.above());
        assertThat(text).doesNotContain("\u202E").contains("x\uFFFDcod");
        assertThat(WorkspaceTrust.sentence(odd.toFile(), start)).doesNotContain("\u202E").contains("x\uFFFDcod");
        assertThat(WorkspaceTrust.questionText(odd.toFile(), null, null)).doesNotContain("\u202E").contains("x\uFFFDcod");
    }

    @Test
    @DisplayName("everything the yes covers fits a screen: twelve folders with every name, and a long path")
    void size() throws Exception {
        List<String> all = TrustRuleFixtures.namesAbove();
        List<Above> many = new ArrayList<>();
        for (int i = 12; i > 0; i--) {
            many.add(new Above(new File("/w" + "/d".repeat(i)), all));
        }
        var tall = WorkspaceTrust.shown(WorkspaceTrust.aboveText(new File("/w/p"), many)).getPreferredSize();
        String longPath = "/w/" + ("a".repeat(200) + "/").repeat(4) + "x";
        var wide = WorkspaceTrust.shown(WorkspaceTrust.aboveText(new File("/w/p"),
                List.of(new Above(new File(longPath), List.of("package.json"))))).getPreferredSize();
        var one = WorkspaceTrust.shown(WorkspaceTrust.aboveText(new File("/w/p"),
                List.of(new Above(new File("/w"), all)))).getPreferredSize();
        assertThat(tall.height).isLessThanOrEqualTo(WorkspaceTrust.TALLEST);
        assertThat(one.height).isLessThanOrEqualTo(WorkspaceTrust.TALLEST);
        assertThat(tall.width).isLessThan(1100);
        assertThat(wide.width).isLessThan(1100);
        String text = WorkspaceTrust.aboveText(new File("/w/p"), List.of(new Above(new File(longPath), List.of("package.json"))));
        assertThat(text.replace("<br>\u200E", "").replace('\\', '/')).as("broken over lines, and none of it left out").contains(longPath);
        assertThat(WorkspaceTrust.shown(WorkspaceTrust.aboveText(new File("/w/p"), many)))
                .as("scrolled, and all of it there").isInstanceOfSatisfying(javax.swing.JScrollPane.class, pane -> {
                    assertThat(((javax.swing.JLabel) pane.getViewport().getView()).getText().replace('\\', '/'))
                            .contains("/w" + "/d".repeat(12), all.getLast());
                    assertThat(pane.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).size()).isEqualTo(4);
                });
    }
}
