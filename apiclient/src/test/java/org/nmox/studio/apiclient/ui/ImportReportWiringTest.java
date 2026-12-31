package org.nmox.studio.apiclient.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ONE path from every importer to the import report, source-gated.
 *
 * <p>Seven importers each ended in their own copy of "join the notes with
 * spaces and put them on the strip", and the strip clears after 2.5 seconds.
 * A dialog for one of them would have left six silent. So the population is
 * derived: every {@code import…} method the window has, and every place a
 * codec's {@code notes()} is read — a new importer that puts its notes
 * anywhere but the report fails here.
 */
class ImportReportWiringTest {

    private static String source() throws Exception {
        // a Windows checkout has CRLF line ends, and one assertion below spans two lines
        return WindowSource.read();
    }

    /** The body of the method declared at {@code at}, by brace depth. */
    private static String body(String s, int at) {
        int open = s.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return s.substring(open, i + 1);
            }
        }
        throw new IllegalStateException("unbalanced method at " + at);
    }

    @Test
    @DisplayName("every importer the window has ends in the report path")
    void everyImporterReports() throws Exception {
        String s = source();
        Matcher m = Pattern.compile("(?m)^    (?:private |public static )?void (import[A-Z]\\w*|apply\\w*Import)\\(").matcher(s);
        List<String> importers = new ArrayList<>();
        List<String> silent = new ArrayList<>();
        while (m.find()) {
            String name = m.group(1);
            importers.add(name);
            String body = body(s, m.start());
            // a chooser method hands on to another importer; an apply method
            // (or curl, which has no file to read) reports itself
            boolean reports = body.contains("reportImport(") || body.contains("applyCollectionImport(")
                    || body.contains("applyHttpImport(") || body.contains("applyHarImport(")
                    || body.contains("applyEnvironmentImport(")
                    || body.contains(name.replaceFirst("^importHttpFile.*", "importHttp") + "From");
            if (!reports) {
                silent.add(name);
            }
        }
        assertThat(importers).as("the importers were found").contains("importCurl", "importHttpFile", "importHttpFrom",
                "importOpenApi", "importPostman", "importPostmanEnv", "importInsomnia", "importHar",
                "importOpenApiFrom", "importPostmanFrom", "importPostmanEnvFrom", "importInsomniaFrom", "importHarFrom",
                "applyCollectionImport", "applyEnvironmentImport", "applyHarImport", "applyHttpImport");
        assertThat(silent).as("an importer that never reaches the import report").isEmpty();
    }

    @Test
    @DisplayName("a codec's notes are read only on their way to the report, and never joined into the strip")
    void notesOnlyRideTheReport() throws Exception {
        String s = source();
        List<String> wrong = new ArrayList<>();
        Matcher m = Pattern.compile("[^\\n]*\\.notes\\(\\)[^\\n]*").matcher(s);
        int reads = 0;
        while (m.find()) {
            reads++;
            String line = m.group().strip();
            if (!(line.contains("reportImport(") || line.contains("notes.addAll(")
                    || line.contains("applyCollectionImport(")
                    || line.startsWith("got.variables(), got.notes(), ")
                    || line.startsWith("got.variables(), got.secrets(), got.notes(), ")
                    || line.contains("new java.util.ArrayList<>(merged.notes())"))) {
                wrong.add(line);
            }
        }
        assertThat(reads).as("the notes are read somewhere").isGreaterThanOrEqualTo(7);
        assertThat(wrong).as("notes read on a line that is not the report's").isEmpty();
        assertThat(s).as("the strip's joined-notes idiom").doesNotContain("String.join(\" \", got.notes())");
        assertThat(s).doesNotContain("notesSuffix").doesNotContain("importedWithNotes");
    }

    @Test
    @DisplayName("the report is shown from exactly one place, off the strip's 2.5-second clock")
    void oneDialogSite() throws Exception {
        String s = source();
        assertThat(s.split("ImportReport::show", -1)).as("the dialog's one site").hasSize(2);
        assertThat(s.split("reportDialog\\.accept\\(", -1)).hasSize(2);
        int at = s.indexOf("private void reportImport(");
        String body = body(s, at);
        assertThat(body).contains("status(ImportReport.stripLine(summary, notes))")
                .contains("if (!notes.isEmpty())").contains("reportDialog.accept(summary, notes)");
        assertThat(s).as("the notice clock is what the report exists to outlive").contains("NOTICE_MILLIS = 2_500");
    }

    @Test
    @DisplayName("the environment selector is rebuilt by every path that can add an environment")
    void theSelectorIsRebuilt() throws Exception {
        String s = source();
        for (String method : new String[]{"void applyEnvironmentImport(", "private Environment newEnvironment()",
            // the delete's confirm and its work are two methods since secret
            // variables: the work is the one a test can call without a dialog
            "private void renameEnvironment()", "void removeEnvironment(Environment env)"}) {
            int at = s.indexOf(method);
            assertThat(at).as(method).isGreaterThan(-1);
            assertThat(body(s, at)).as(method).contains("rebuildEnvironments();");
        }
        assertThat(body(s, s.indexOf("private void deleteEnvironment()")))
                .as("the confirmed delete goes through the one method that also empties the keychain")
                .contains("removeEnvironment(env);");
        assertThat(body(s, s.indexOf("void removeEnvironment(Environment env)")))
                .as("a deleted environment's secrets leave the keychain with it, after the file is written")
                .contains("commitSecrets(env, org.nmox.studio.apiclient.api.SecretVariables.forgetAll(env));");
        // the second declaration: the first only fills in "no variable is marked secret by its source"
        String collection = body(s, s.lastIndexOf("void applyCollectionImport("));
        assertThat(collection).contains("if (merged.environmentsChanged()) {\n            rebuildEnvironments();");
    }
}
