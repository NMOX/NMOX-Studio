package org.nmox.studio.ui.report;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Help ▸ Ask a Question…: one page, nothing of this machine in its address, never a dead click. */
class AskQuestionActionTest {

    private Predicate<URI> real;
    private final List<URI> asked = new ArrayList<>();

    @BeforeEach
    void standIn() {
        real = AskQuestionAction.browser;
    }

    @AfterEach
    void restore() {
        AskQuestionAction.browser = real;
    }

    @Test
    @DisplayName("it opens the project's question form, once, and says nothing was sent")
    void opensTheQuestionForm() {
        AskQuestionAction.browser = uri -> asked.add(uri);
        String said = AskQuestionAction.ask();
        assertThat(asked).containsExactly(
                URI.create("https://github.com/NMOX/NMOX-Studio/discussions/new?category=q-a"));
        assertThat(said).isEqualTo("Opened the questions page in your browser. Nothing was sent from here.");
    }

    @Test
    @DisplayName("the address carries a category and nothing about this machine or its user")
    void theAddressCarriesNothingOfThisMachine() {
        URI page = URI.create(AskQuestionAction.QUESTIONS);
        assertThat(page.getScheme()).isEqualTo("https");
        assertThat(page.getHost()).isEqualTo("github.com");
        assertThat(page.getQuery()).as("the whole query").isEqualTo("category=q-a");
        assertThat(AskQuestionAction.QUESTIONS)
                .doesNotContain(System.getProperty("user.name"))
                .doesNotContain(System.getProperty("os.name").replace(' ', '+'));
    }

    @Test
    @DisplayName("no browser: the status line gives the address instead of a dead click")
    void noBrowserGivesTheAddress() {
        AskQuestionAction.browser = uri -> false;
        assertThat(AskQuestionAction.ask())
                .isEqualTo("No browser could be opened. Ask at " + AskQuestionAction.QUESTIONS);
    }

    @Test
    @DisplayName("a desktop that throws is a desktop with no browser")
    void aBrowserThatThrowsIsNoBrowser() {
        AskQuestionAction.browser = uri -> {
            throw new UnsupportedOperationException("no BROWSE action on this desktop");
        };
        assertThat(AskQuestionAction.ask()).startsWith("No browser could be opened.");
    }
}
