package org.nmox.studio.rack;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * In this module's tests "trusted" means a grant in the store, and a test
 * that stores one starts from a store with none (3.17.0).
 *
 * <p>Two things made a test of trust pass for the wrong reason. With no
 * screen the question answered yes, so
 * {@code gitRunsInATrustedRepository} passed with its grant deleted. And
 * since the fix for that, every test starts with the temporary folder
 * trusted ({@link TrustedTempFolders}), so a test that grants its own
 * folder and asserts a start would pass without the grant again, unless it
 * first empties the store. Both are held here: with no screen the question
 * answers no, in the product as in a test (the test-only switch the first
 * cut needed is gone, and so is its line in rack/pom.xml), and every test
 * that stores a grant clears the store before it, in its
 * {@code @BeforeEach} or in the test itself.
 */
class TrustTestsStartUntrustedTest {

    /** The rule itself (core) or the rack's class that hands it on: the same yes. */
    private static final Pattern TRUST = Pattern.compile("\\b(?:WorkspaceTrust|TrustRule)\\.trust\\(");
    private static final Pattern CLEAR = Pattern.compile("\\b(?:WorkspaceTrust|TrustRule)\\.clearForTest\\(\\)");

    /** Where {@code what} first stands in {@code code}, or -1. */
    private static int at(Pattern what, String code) {
        Matcher m = what.matcher(code);
        return m.find() ? m.start() : -1;
    }

    @Test
    @DisplayName("with no screen the question answers no, by the product's own code: no switch in rack/pom.xml makes it so")
    void nobodyToAskIsNo(@TempDir Path tmp) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(java.awt.GraphicsEnvironment.isHeadless(),
                "only meaningful with no screen");
        String pom = Files.readString(Path.of("pom.xml"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(pom).doesNotContain("nmox.trust.headless");

        WorkspaceTrust.clearForTest();
        try {
            File folder = Files.createDirectory(tmp.resolve("nobody-trusted")).toFile();
            assertThat(WorkspaceTrust.requestTrust(folder))
                    .as("production's own question, with no screen and nobody to ask").isFalse();
            WorkspaceTrust.trust(folder);
            assertThat(WorkspaceTrust.requestTrust(folder)).as("and the store's answer").isTrue();
        } finally {
            WorkspaceTrust.clearForTest();
        }
    }

    @Test
    @DisplayName("every test starts with the temporary folder trusted, so that a test not about trust has a project to work in")
    void theBlanketGrant(@TempDir Path tmp) {
        assertThat(WorkspaceTrust.isTrusted(tmp.toFile())).isTrue();
        assertThat(WorkspaceTrust.isTrusted(TrustedTempFolders.root())).isTrue();
    }

    /** The source with comments, strings and character literals blanked: what is left is code. */
    static String code(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        int n = source.length();
        while (i < n) {
            char c = source.charAt(i);
            if (source.startsWith("//", i)) {
                while (i < n && source.charAt(i) != '\n') {
                    i++;
                }
            } else if (source.startsWith("/*", i)) {
                int end = source.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (source.startsWith("\"\"\"", i)) {
                int end = source.indexOf("\"\"\"", i + 3);
                i = end < 0 ? n : end + 3;
                out.append("\"\"");
            } else if (c == '"' || c == '\'') {
                i++;
                while (i < n && source.charAt(i) != c) {
                    i += source.charAt(i) == '\\' ? 2 : 1;
                }
                i++;
                out.append(c).append(c);
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /** A class's members: each with the annotations and signature before its body, and the body. */
    record Member(String heading, String body) {
    }

    static List<Member> members(String code) {
        List<Member> members = new ArrayList<>();
        int depth = 0;
        int headingFrom = 0;
        int bodyFrom = -1;
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '{') {
                depth++;
                if (depth == 1) {
                    headingFrom = i + 1;
                } else if (depth == 2) {
                    bodyFrom = i;
                }
            } else if (c == '}') {
                if (depth == 2) {
                    members.add(new Member(code.substring(headingFrom, bodyFrom), code.substring(bodyFrom, i + 1)));
                    headingFrom = i + 1;
                }
                depth--;
            } else if (c == ';' && depth == 1) {
                headingFrom = i + 1; // a field: its annotations are not the next member's
            }
        }
        return members;
    }

    /** The test classes that store a grant and do not start from an empty store. */
    static List<String> offenders(String name, String source) {
        List<Member> members = members(code(source));
        boolean clearedBeforeEach = members.stream()
                .anyMatch(m -> m.heading().contains("BeforeEach") && at(CLEAR, m.body()) >= 0);
        List<String> offenders = new ArrayList<>();
        for (Member m : members) {
            int grant = at(TRUST, m.body());
            if (grant < 0 || clearedBeforeEach) {
                continue;
            }
            int clear = at(CLEAR, m.body());
            if (clear < 0 || clear > grant) {
                offenders.add(name + ":" + m.heading().strip().lines().reduce((a, b) -> b).orElse("?").strip());
            }
        }
        return offenders;
    }

    @Test
    @DisplayName("every test that stores a grant starts from an empty store: in its @BeforeEach, or in the test before the grant")
    void whoGrantsClearsFirst() throws IOException {
        TreeSet<String> granting = new TreeSet<>();
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src", "test", "java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString();
                if (name.equals("TrustedTempFolders.java")) {
                    continue; // the blanket grant itself, which clears first too
                }
                String source = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
                if (at(TRUST, code(source)) >= 0) {
                    granting.add(name);
                    offenders.addAll(offenders(name, source));
                }
            }
        }
        assertThat(offenders).as("a grant stored over the blanket one proves nothing: the test passes without it").isEmpty();
        assertThat(granting).as("the population is read from the sources, and it holds the classes about trust")
                .contains("DevicePressesAskTrustTest.java", "GitDeviceTrustTest.java", "StartQuestionTest.java",
                        "CablesAtRestTest.java", "MasterRunAsksOnceTest.java", "ExecAsksTrustTest.java");
    }

    @Test
    @DisplayName("the reader of these sources tells a grant in code from one in a string or a comment, and catches a grant with no clear before it")
    void theReaderIsRight() {
        String granted = """
                class A {
                    @Test
                    void t() {
                        // WorkspaceTrust.clearForTest() in a comment clears nothing
                        String s = "WorkspaceTrust.clearForTest()";
                        WorkspaceTrust.trust(dir);
                    }
                }
                """;
        assertThat(offenders("A.java", granted)).containsExactly("A.java:void t()");
        assertThat(offenders("A.java", granted.replace("WorkspaceTrust.trust(dir)", "TrustRule.trust(dir)")))
                .as("by the rule's own name").containsExactly("A.java:void t()");
        assertThat(offenders("A.java", granted.replace("String s = \"WorkspaceTrust.clearForTest()\";",
                "WorkspaceTrust.clearForTest();"))).isEmpty();
        assertThat(offenders("A.java", granted.replace("    @Test", "    @BeforeEach\n    void b() {\n"
                + "        WorkspaceTrust.clearForTest();\n    }\n\n    @Test"))).isEmpty();
        assertThat(offenders("A.java", granted.replace("    @Test", "    @org.junit.jupiter.api.BeforeEach\n    void b() {\n"
                + "        WorkspaceTrust.clearForTest();\n    }\n\n    @Test"))).as("spelled in full").isEmpty();
        assertThat(offenders("A.java", granted.replace("WorkspaceTrust.trust(dir);",
                "assertThat(src).contains(\"WorkspaceTrust.trust(dir)\");"))).as("a source-reading test").isEmpty();
        assertThat(offenders("A.java", granted.replace("WorkspaceTrust.trust(dir);",
                "WorkspaceTrust.trust(dir);\n        WorkspaceTrust.clearForTest();"))).as("cleared after is not before")
                .hasSize(1);
    }
}
