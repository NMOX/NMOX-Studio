package org.nmox.studio.rack.devices;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What KVASIR's LCD shows of a model's markdown answer.
 *
 * <p>MEASURED 2026-12-23 on a photographed answer from a real provider:
 * the faceplate read {@code **Diagnosis:** The `/health` endpoint and the
 * test disagre…}, and under it {@code **Fix:**} with nothing after it,
 * because the fix was on the next line of the answer. The LCD is plain
 * text; the marks were noise and the one line a person looks for was
 * missing.
 */
class KvasirLcdTextTest {

    private static final String GLOB = "**" + "/*.js";

    @Test
    @DisplayName("THE PHOTOGRAPHED ANSWER: the LCD reads 'Diagnosis: …' and 'Fix: …', the first sentence of each, with no marks")
    void thePhotographedAnswer() {
        String answer = "**Diagnosis:** The `/health` endpoint and the test disagree on the status. It returns 503 "
                + "while the pool warms up.\n\n**Fix:**\n- Change `expect(200)` in `health_check.test.js`. "
                + "Or wait for the pool.\n\nRun `npm test` again.";
        assertThat(KvasirLcdText.glance(answer)).isEqualTo(
                "Diagnosis: The /health endpoint and the test disagree on\nthe status.\n"
                + "Fix: Change expect(200) in health_check.test.js.");
    }

    @Test
    @DisplayName("a fix that is a numbered list shows its first step, not the number (photographed as 'Fix: 1.')")
    void aNumberedFix() {
        String expected = "Diagnosis: The discount is wrong.\nFix: Open cart.js and take ten percent off.";
        assertThat(KvasirLcdText.glance("**Diagnosis:** The discount is wrong.\n\n**Fix:** 1. Open `cart.js` and take ten"
                + " percent off. 2. Run the tests.")).isEqualTo(expected);
        assertThat(KvasirLcdText.glance("**Diagnosis:** The discount is wrong.\n\n**Fix:**\n1. Open `cart.js` and take ten"
                + " percent off.\n2. Run the tests.")).isEqualTo(expected);
        assertThat(KvasirLcdText.glance("Diagnosis: x\nFix:")).as("an empty section keeps its label")
                .isEqualTo("Diagnosis: x\nFix:");
    }

    @Test
    @DisplayName("a number that is the answer stays: only where a list begins is it a mark")
    void aNumberThatIsTheAnswer() {
        for (String label : new String[] {"Exit code: 1.", "Exit code: 127.", "Expected: 36.", "Line: 12.", "Node: 18."}) {
            assertThat(KvasirLcdText.glance(label + " The program was not found.\nFix: Install it."))
                    .isEqualTo(label + "\nFix: Install it.");
        }
    }

    @Test
    @DisplayName("one bold line alone is a command or a name, not a title: it keeps its row")
    void oneBoldLineIsNoTitle() {
        assertThat(KvasirLcdText.glance("The module is missing.\n**npm install**\nThen press GO again."))
                .isEqualTo("The module is missing.\nnpm install\nThen press GO again.");
        assertThat(KvasirLcdText.glance("The file is wrong:\n**Cart**\nis not exported."))
                .isEqualTo("The file is wrong:\nCart\nis not exported.");
    }

    @Test
    @DisplayName("a step of a section's own list is not a section, whatever colon it has (photographed in Spanish: '3. Vuelve a ejecutar: npm test' took the third row)")
    void aStepWithAColonIsNotASection() {
        assertThat(KvasirLcdText.glance("**Diagnosis:** The discount is wrong.\n\n**Fix:**\n1. Open `cart.js`.\n"
                + "2. Take ten percent off.\n3. Run again: `npm test`\n- Note: it is quick"))
                .isEqualTo("Diagnosis: The discount is wrong.\nFix: Open cart.js.");
        assertThat(KvasirLcdText.glance("1. **Diagnosis:** One. Two.\n2. **Fix:** Three. Four."))
                .as("an answer that is a list of its sections keeps them")
                .isEqualTo("1. Diagnosis: One.\n2. Fix: Three.");
    }

    @Test
    @DisplayName("a label written as a heading, or bold on a line of its own, stands before its text (photographed in Hebrew: three rows, and the fix was a bare word)")
    void aLabelThatIsATitle() {
        assertThat(KvasirLcdText.glance("## \u05D0\u05D1\u05D7\u05E0\u05D4\n\none two.\n\n## \u05EA\u05D9\u05E7\u05D5\u05DF\n\nthree."))
                .isEqualTo("\u05D0\u05D1\u05D7\u05E0\u05D4: one two.\n\u05EA\u05D9\u05E7\u05D5\u05DF: three.");
        assertThat(KvasirLcdText.glance("**Diagnosis**\nIt is off.\n**Fix**\n1. Turn it on."))
                .isEqualTo("Diagnosis: It is off.\nFix: Turn it on.");
        assertThat(KvasirLcdText.glance("## \u0938\u092E\u0938\u094D\u092F\u093E (Diagnosis)\none.\n## \u0938\u0941\u0927\u093E\u0930 (Fix)\ntwo."))
                .as("the English word beside it is left out").isEqualTo("\u0938\u092E\u0938\u094D\u092F\u093E: one.\n\u0938\u0941\u0927\u093E\u0930: two.");
        assertThat(KvasirLcdText.glance("## What went wrong in this run\nIt is off.")).as("a heading that is a sentence is no label")
                .isEqualTo("What went wrong in this run\nIt is off.");
        assertThat(KvasirLcdText.glance("Stopped\nport 3000 is taken")).as("a plain word on a line is no label")
                .isEqualTo("Stopped\nport 3000 is taken");
    }

    @Test
    @DisplayName("a title of more than three words, or with a gloss before its colon, is a title (photographed: 'Cách sửa' alone on the last row in Vietnamese, no fix at all in Hindi)")
    void aLongTitleIsATitle() {
        assertThat(KvasirLcdText.glance("## Nguyên nhân có khả năng nhất\nMã SAVE10 trừ 10 đơn vị.\n\n## Cách sửa\nMở cart.js."))
                .isEqualTo("Nguyên nhân có khả năng nhất: Mã SAVE10 trừ 10 đơn vị.\nCách sửa: Mở cart.js.");
        assertThat(KvasirLcdText.glance("**Nguyên nhân có khả năng nhất**\nMã sai.\nThêm.\n**Cách sửa**\nMở cart.js."))
                .isEqualTo("Nguyên nhân có khả năng nhất: Mã sai.\nCách sửa: Mở cart.js.");
        assertThat(KvasirLcdText.glance("**निदान (क्या गलत हुआ):**\nटेस्ट अलग है।\n- और\n- भी\n\n**समाधान (क्या करें):**\ncart.js खोलें।"))
                .isEqualTo("निदान: टेस्ट अलग है।\nसमाधान: cart.js खोलें।");
        // running text keeps its three words: this is a sentence with a colon in it
        assertThat(KvasirLcdText.glance("The test at line eight says: 36.\nThe code then says: 30.\nOpen cart.js.\nMore."))
                .isEqualTo("The test at line eight says: 36.\nThe code then says: 30.\nOpen cart.js.");
    }

    @Test
    @DisplayName("labels and full stops as French, Hindi and Chinese write them")
    void labelsOfOtherScripts() {
        assertThat(KvasirLcdText.glance("**Diagnostic :** Faux. Encore.\n**Correctif\u00A0:** Corrigez. Relancez."))
                .isEqualTo("Diagnostic : Faux.\nCorrectif\u00A0: Corrigez.");
        assertThat(KvasirLcdText.glance("**\u0928\u093F\u0926\u093E\u0928:** \u0915\u094B\u0921 \u0964 a\n**\u0938\u0941\u0927\u093E\u0930:** b"))
                .isEqualTo("\u0928\u093F\u0926\u093E\u0928: \u0915\u094B\u0921 \u0964\n\u0938\u0941\u0927\u093E\u0930: b");
        assertThat(KvasirLcdText.glance("**\u8BCA\u65AD\uFF1A** \u9519\u3002\u53C8\n**\u4FEE\u590D\uFF1A**\n\u6539\u3002\u597D"))
                .isEqualTo("\u8BCA\u65AD\uFF1A \u9519\u3002\n\u4FEE\u590D\uFF1A \u6539\u3002");
    }

    @Test
    @DisplayName("the row two sections leave empty takes the end of the one that is too wide; three sections keep a row each")
    void theSpareRow() {
        String wide = "word ".repeat(15).strip() + ".";
        assertThat(KvasirLcdText.glance("Diagnosis: ok.\nFix: " + wide).split("\n")).hasSize(3)
                .allSatisfy(row -> assertThat(row.length()).isLessThanOrEqualTo(KvasirDevice.LCD_COLUMNS));
        assertThat(KvasirLcdText.glance("Diagnosis: " + wide + "\nFix: " + wide).split("\n"))
                .as("both too wide: the fix is the one that is whole").hasSize(3).startsWith("Diagnosis: " + wide)
                .satisfies(rows -> assertThat(rows[1] + " " + rows[2]).isEqualTo("Fix: " + wide));
        String unbroken = "x".repeat(KvasirDevice.LCD_COLUMNS);
        assertThat(KvasirLcdText.glance("Diagnosis: ok.\nFix: " + unbroken + " y").split("\n"))
                .as("a label never stands alone").containsExactly("Diagnosis: ok.", "Fix: " + unbroken + " y");
        assertThat(KvasirLcdText.glance("Diagnosis: " + wide + "\nCause: no.\nFix: yes.").split("\n"))
                .containsExactly("Diagnosis: " + wide, "Cause: no.", "Fix: yes.");
    }

    @Test
    @DisplayName("an ideograph takes two columns and a row may end after any of them (photographed in Chinese: the middle of the fix was lost behind an ellipsis)")
    void theSpareRowOfChinese() {
        String ten = "\u6253\u5F00\u6587\u4EF6\u6539\u6298\u6263\u7684\u8BA1\u7B97"; // ten ideographs
        String fix = "\u4FEE\u590D\uFF1A " + ten + ten + ten + "\uFF0C\u597D";
        String[] rows = KvasirLcdText.glance("\u8BCA\u65AD\uFF1A \u9519\n" + fix).split("\n");
        assertThat(rows).as("the fix goes on in the spare row").hasSize(3);
        assertThat(rows[1] + rows[2]).as("nothing is lost where it is cut").isEqualTo(fix);
        assertThat(KvasirLcdText.columns(rows[1])).isBetween(KvasirDevice.LCD_COLUMNS - 4, KvasirDevice.LCD_COLUMNS);
        assertThat(KvasirLcdText.columns("abc \u9519\uFF0C")).isEqualTo(8);
        String comma = "\u4FEE\u590D\uFF1A " + "\u6539".repeat((KvasirDevice.LCD_COLUMNS - 7) / 2) + "\uFF0C\u597D\u597D";
        assertThat(KvasirLcdText.glance("\u8BCA\u65AD\uFF1A \u9519\n" + comma).split("\n")[2])
                .as("a comma does not open a row").doesNotStartWith("\uFF0C").endsWith("\uFF0C\u597D\u597D");
    }

    @Test
    @DisplayName("bold: **x** and __x__ become x, also around a code span, in brackets, and before a colon")
    void boldMarksAreRemoved() {
        assertThat(KvasirLcdText.plain("**Diagnosis:** the port is taken")).isEqualTo("Diagnosis: the port is taken");
        assertThat(KvasirLcdText.plain("__Fix:__ stop the other server")).isEqualTo("Fix: stop the other server");
        assertThat(KvasirLcdText.plain("It is **not** a bug (**really**).")).isEqualTo("It is not a bug (really).");
        assertThat(KvasirLcdText.plain("**Note**: __read this__, then go")).isEqualTo("Note: read this, then go");
        assertThat(KvasirLcdText.plain("**Run `npm test` again**")).isEqualTo("Run npm test again");
        assertThat(KvasirLcdText.plain("**`build.sh`** fails")).isEqualTo("build.sh fails");
        assertThat(KvasirLcdText.plain("**one** and **two**")).isEqualTo("one and two");
        assertThat(KvasirLcdText.plain("**/health** answers 503")).as("a bold path").isEqualTo("/health answers 503");
    }

    @Test
    @DisplayName("heading marks: a leading # to ###### and its space are dropped; #include, #1 and a bare # are not headings")
    void headingMarksAreDropped() {
        assertThat(KvasirLcdText.plain("# Diagnosis")).isEqualTo("Diagnosis");
        assertThat(KvasirLcdText.plain("###  The fix")).isEqualTo("The fix");
        assertThat(KvasirLcdText.plain("###### Deep")).isEqualTo("Deep");
        assertThat(KvasirLcdText.plain("## **Fix**")).isEqualTo("Fix");
        for (String asWritten : List.of("#include <stdio.h>", "#1 on the list", "#", "####### seven is not a heading",
                "issue #12 is open", "a # b")) {
            assertThat(KvasirLcdText.plain(asWritten)).isEqualTo(asWritten);
        }
    }

    @Test
    @DisplayName("inline code: the ticks go, and what was between them is never touched")
    void codeTicksAreDroppedAndCodeIsKept() {
        assertThat(KvasirLcdText.plain("Call `get_user_name()` first")).isEqualTo("Call get_user_name() first");
        assertThat(KvasirLcdText.plain("Use `a**b` or `__init__`")).isEqualTo("Use a**b or __init__");
        assertThat(KvasirLcdText.plain("Match `" + GLOB + "` and `**bold**`")).isEqualTo("Match " + GLOB + " and **bold**");
        assertThat(KvasirLcdText.plain("run `npm run **build**` now")).isEqualTo("run npm run **build** now");
        assertThat(KvasirLcdText.plain("`x **y` z** w")).as("marks that would open inside code open nothing")
                .isEqualTo("x **y z** w");
        assertThat(KvasirLcdText.plain("**a `b** c` d")).as("marks inside code close nothing")
                .isEqualTo("**a b** c d");
        assertThat(KvasirLcdText.plain("``a`b`` is odd")).as("a span opened by two ticks holds a single one").isEqualTo("a`b is odd");
        assertThat(KvasirLcdText.plain("`# not a heading`")).isEqualTo("# not a heading");
        assertThat(KvasirLcdText.plain("a lone ` tick stays")).isEqualTo("a lone ` tick stays");
        assertThat(KvasirLcdText.plain("an empty `` pair stays")).isEqualTo("an empty `` pair stays");
    }

    @Test
    @DisplayName("SURVIVORS: a * or _ in a word, a path, a glob or arithmetic is not emphasis and is not touched")
    void whatIsNotEmphasisSurvives() {
        for (String asWritten : List.of(
                "rename snake_case_name to camelCase",
                "the file my__double__name.py",
                "2**10 is 1024 and a**b**c is odd",
                "x ** y ** z",
                // marks that START inside a word open nothing, even where a closer would fit
                "2**3** is not bold",
                "a snake__case__ name ends there",
                GLOB,
                "src/" + GLOB + " and lib/**" + "/*.ts",
                GLOB + " and **" + "/*.ts",
                "**" + "/build/** is ignored",
                "*.js and *.ts",
                "*emphasis with one star* is left alone",
                "_one underscore_ is left alone",
                "**unclosed bold",
                "** spaced ** stars",
                "****",
                "***three***",
                "C:\\dir\\**\\file")) {
            assertThat(KvasirLcdText.plain(asWritten)).as(asWritten).isEqualTo(asWritten);
        }
    }

    @Test
    @DisplayName("PYTHON'S NAMES: __init__ around one identifier is a name, not bold, and stays whole; __two words__ is bold")
    void dunderNamesAreNotBold() {
        assertThat(KvasirLcdText.plain("__init__ is missing")).isEqualTo("__init__ is missing");
        assertThat(KvasirLcdText.plain("add __init__.py and __main__.py")).isEqualTo("add __init__.py and __main__.py");
        assertThat(KvasirLcdText.plain("if __name__ == \"__main__\":")).isEqualTo("if __name__ == \"__main__\":");
        assertThat(KvasirLcdText.plain("__very important__ and __init__")).isEqualTo("very important and __init__");
    }

    @Test
    @DisplayName("list bullets and numbers stay; so does everything else on the line")
    void bulletsStay() {
        assertThat(KvasirLcdText.plain("- **Stop** the server")).isEqualTo("- Stop the server");
        assertThat(KvasirLcdText.plain("* **Stop** the server")).isEqualTo("* Stop the server");
        assertThat(KvasirLcdText.plain("1. Run `npm ci`")).isEqualTo("1. Run npm ci");
        assertThat(KvasirLcdText.plain("  + nested  spacing   kept")).isEqualTo("  + nested  spacing   kept");
        assertThat(KvasirLcdText.plain("> quoted [link](http://x) ~~struck~~")).isEqualTo("> quoted [link](http://x) ~~struck~~");
        assertThat(KvasirLcdText.plain("")).isEmpty();
    }

    @Test
    @DisplayName("ROWS: blank lines and fence marks take no row, and an answer with no labels shows its first three lines")
    void rowsOfAnUnlabelledAnswer() {
        assertThat(KvasirLcdText.glance("The port is taken. Stop the other server."))
                .as("a one-line answer is shown whole: nothing is cut to a sentence").isEqualTo("The port is taken. Stop the other server.");
        assertThat(KvasirLcdText.glance("One.\n\nTwo.\r\n\r\n   \nThree.\nFour.")).isEqualTo("One.\nTwo.\nThree.");
        assertThat(KvasirLcdText.glance("Run this command.\n```sh\nnpm run **build**\n```\nthen **retry**"))
                .as("fenced code is shown as written, and its marks take no row")
                .isEqualTo("Run this command.\nnpm run **build**\nthen retry");
        assertThat(KvasirLcdText.glance("~~~\n# a shell comment\n~~~")).isEqualTo("# a shell comment");
        assertThat(KvasirLcdText.glance("Error: the port is taken.\nStop the other server."))
                .as("ONE label is prose, not a labelled answer").isEqualTo("Error: the port is taken.\nStop the other server.");
        assertThat(KvasirLcdText.glance("")).isEmpty();
        assertThat(KvasirLcdText.glance(null)).isEmpty();
    }

    @Test
    @DisplayName("A LABEL ALONE ON ITS LINE is joined to the line under it, so 'Fix:' is never a row by itself")
    void aLabelOnItsOwnLineTakesTheNextLine() {
        assertThat(KvasirLcdText.glance("## Diagnosis:\nThe port is taken.\n\n## Fix:\n\n- Stop the other server."))
                .isEqualTo("Diagnosis: The port is taken.\nFix: Stop the other server.");
        assertThat(KvasirLcdText.glance("Fix:\n1. Stop the other server\n2. Run again"))
                .as("one label: the rows come as written, the label joined to its first line")
                .isEqualTo("Fix: 1. Stop the other server\n2. Run again");
        assertThat(KvasirLcdText.glance("Fix:")).isEqualTo("Fix:");
    }

    @Test
    @DisplayName("TWO OR MORE LABELLED SECTIONS: one row each, label and first sentence; the lines between them are skipped")
    void labelledSectionsShowTheirFirstSentence() {
        assertThat(KvasirLcdText.glance("Diagnosis: A is wrong. It has been since B.\nMore about A.\nStill more.\n"
                + "Fix: Change A! Then C.\nWhy: Because D? Yes.\nNote: a fourth section"))
                .isEqualTo("Diagnosis: A is wrong.\nFix: Change A!\nWhy: Because D?");
        assertThat(KvasirLcdText.glance("1. **Diagnosis:** The cache is stale. It was built last week.\n"
                + "2. **Fix:** Run `npm ci`. Then test."))
                .as("a list number's full stop is not the end of the sentence")
                .isEqualTo("1. Diagnosis: The cache is stale.\n2. Fix: Run npm ci.");
        assertThat(KvasirLcdText.glance("Root cause: v1.2 of e.g. the driver is too old\nFix: upgrade it"))
                .as("a full stop inside a version, or before a lower-case word, ends nothing")
                .isEqualTo("Root cause: v1.2 of e.g. the driver is too old\nFix: upgrade it");
    }

    @Test
    @DisplayName("what a label is: one to three words, short, then a colon and a space or the end; a URL, a drive and a time are not")
    void whatALabelIs() {
        for (String yes : List.of("Fix: x", "Root cause: x", "Step 2: x", "- Fix: x", "3) Fix: x", "Fix:")) {
            assertThat(KvasirLcdText.labelled(yes)).as(yes).isTrue();
        }
        for (String no : List.of("http://localhost:3000 answered", "C:\\dir is missing", "At 12:30 it failed",
                "12: twelve", "one two three four: too many words", "Fix:x", "no label here",
                "Averyveryverylonglabelword: x")) {
            assertThat(KvasirLcdText.labelled(no)).as(no).isFalse();
        }
        assertThat(KvasirLcdText.labelOnly("Fix:")).isTrue();
        assertThat(KvasirLcdText.labelOnly("- Fix:")).isTrue();
        assertThat(KvasirLcdText.labelOnly("Fix: x")).isFalse();
    }

    // ---- the work it does, counted ------------------------------------------

    /** A line that counts how often it is read. */
    private static final class Counted implements CharSequence {

        private final String text;
        private long reads;

        Counted(String text) {
            this.text = text;
        }

        @Override
        public char charAt(int index) {
            // over the budget is a failure NOW: a scan that went quadratic
            // again would otherwise be found by a test that never ends
            // (mutant Q01 ran for five minutes before it was stopped)
            if (++reads > 20L * text.length()) {
                throw new AssertionError("the scan has read " + reads + " characters of a line of "
                        + text.length() + ": more than 20 reads a character");
            }
            return text.charAt(index);
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return text.subSequence(start, end);
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static long readsPerCharacter(String line, String expected) {
        Counted counted = new Counted(line);
        assertThat(KvasirLcdText.plain(counted)).isEqualTo(expected);
        return counted.reads / line.length();
    }

    @Test
    @DisplayName("THE EMPHASIS SCAN READS A LINE ONCE: 200,000 pairs that never close, and a 200,000-star run, cost a few reads a character, not a read of the rest of the line for each")
    void theEmphasisScanReadsALineOnce() {
        // measured 2026-12-23: 200 kB of "**a " on one line took 12 s here.
        // Every "**a" opens, nothing closes, and each opener read to the end
        // of the line: 100,000 reads a character for this input. The work is
        // counted, not timed, so the test means the same on any machine.
        String neverCloses = "**a ".repeat(200_000);
        assertThat(readsPerCharacter(neverCloses, neverCloses)).as("opener after opener, none closed")
                .isLessThan(20);
        String underscores = "__a ".repeat(200_000);
        assertThat(readsPerCharacter(underscores, underscores)).isLessThan(20);
        // a closer looked for through one long run of marks: counting the
        // run from every place inside it is quadratic in the run
        String longRun = "**a" + "*".repeat(200_000) + " then **b** ends";
        assertThat(readsPerCharacter(longRun, "a" + "*".repeat(200_000) + " then **b ends"))
                .as("a closer sought across a long run of stars: the first place that closes is after b")
                .isLessThan(20);
        // and the scan still pairs what does close, after pairs that did
        assertThat(KvasirLcdText.plain("**a** and **b** and **c")).isEqualTo("a and b and **c");
        assertThat(KvasirLcdText.plain("**a and **b** and **c**")).as("the first closer closes the first opener")
                .isEqualTo("a and **b and c");
    }

    @Test
    @DisplayName("GLANCE READS THE HEAD OF AN ANSWER: its first 16,384 characters, each line to 2,000; eight megabytes of unclosed emphasis come back at once")
    void glanceReadsTheHeadOfAnAnswer() {
        String huge = "Diagnosis: the port is taken.\n" + "**a ".repeat(2_000_000);
        assertThat(huge.length()).isGreaterThan(8_000_000);
        String shown = org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(20), () -> KvasirLcdText.glance(huge));
        assertThat(shown).isEqualTo(KvasirLcdText.glance(huge.substring(0, KvasirLcdText.MAX_CHARS)));
        assertThat(shown).startsWith("Diagnosis: the port is taken.\n**a **a ");
        assertThat(shown.split("\n")[1]).as("one line is read to 2,000 characters; the LCD cuts the row to its width")
                .hasSize(KvasirLcdText.MAX_LINE_CHARS - 1); // the trailing space of the cut is stripped

        // DECIDED: what lies past the head is not looked at, so a second
        // labelled section 17,000 characters down does not make the LCD show
        // sections; it shows the first rows, as for any answer
        String farFix = "Diagnosis: one.\n" + "word ".repeat(3_400) + "\nFix: two.";
        assertThat(KvasirLcdText.glance(farFix)).startsWith("Diagnosis: one.\nword word");
        String nearFix = "Diagnosis: one.\n" + "word ".repeat(300) + "\nFix: two.";
        assertThat(KvasirLcdText.glance(nearFix)).isEqualTo("Diagnosis: one.\nFix: two.");
    }
}
