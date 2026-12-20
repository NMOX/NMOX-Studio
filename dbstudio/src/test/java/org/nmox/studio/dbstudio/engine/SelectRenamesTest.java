package org.nmox.studio.dbstudio.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link SimpleSelectParser#renamedColumns}: the names a select list
 * gives its result columns. The edit gate matches a grid column to a
 * table column by its label, so {@code SELECT owner_id AS id, note FROM
 * memberships} would address an edit of {@code note} by the owner's
 * number, which is another row (3.13.4).
 */
class SelectRenamesTest {

    @Test
    @DisplayName("Every AS name and every trailing name is reported, in order")
    void renamesAreFound() {
        assertThat(SimpleSelectParser.renamedColumns("SELECT owner_id AS id, note FROM memberships"))
                .containsExactly("id");
        assertThat(SimpleSelectParser.renamedColumns("select owner_id id, upper(note) \"Note\" from memberships m"))
                .containsExactly("id", "Note");
        assertThat(SimpleSelectParser.renamedColumns(
                "SELECT m.owner_id AS `id`, CASE WHEN a THEN b ELSE c END kind, 1 one, 'x' label, arr[1] head"
                        + " FROM memberships"))
                .containsExactly("id", "kind", "one", "label", "head");
        assertThat(SimpleSelectParser.renamedColumns("SELECT CAST(note AS text) AS note FROM t"))
                .as("the AS inside the parentheses is the cast's, the one after it is the column's")
                .containsExactly("note");
        assertThat(SimpleSelectParser.renamedColumns("SELECT id, coalesce(a, (b)) AS note, c FROM t; -- done"))
                .containsExactly("note");
    }

    @Test
    @DisplayName("A column under its own name, an operand and a star are not renames")
    void notRenames() {
        assertThat(SimpleSelectParser.renamedColumns("SELECT * FROM users")).isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("SELECT u.*, id, u.name FROM users u")).isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("SELECT id AS id, u.name AS NAME, \"note\" note FROM users u"))
                .as("selected under its own name").isEmpty();
        assertThat(SimpleSelectParser.renamedColumns(
                "SELECT a + b, a - b, flag AND active, NOT flag, note IS NULL, n BETWEEN 1 AND top,"
                        + " note::text, note COLLATE nocase, lower(note), a || b FROM t"))
                .as("the last word of each is an operand, a type or a collation").isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("SELECT CAST(note AS text) FROM t")).isEmpty();
    }

    @Test
    @DisplayName("A rename of one column to another's name is a rename, even when both are selected bare")
    void aSwapIsARename() {
        assertThat(SimpleSelectParser.renamedColumns("SELECT name AS id, id AS name FROM users"))
                .containsExactly("id", "name");
        assertThat(SimpleSelectParser.renamedColumns("SELECT u.owner_id AS id FROM users u"))
                .containsExactly("id");
    }

    @Test
    @DisplayName("A string is an alias too, as MySQL, MariaDB and SQLite read it")
    void aStringIsAnAlias() {
        assertThat(SimpleSelectParser.renamedColumns("SELECT owner_id AS 'id', note 'the note' FROM memberships"))
                .containsExactly("id", "the note");
        assertThat(SimpleSelectParser.renamedColumns("SELECT owner_id AS 'it''s', note FROM t"))
                .containsExactly("it's");
        assertThat(SimpleSelectParser.renamedColumns(
                "SELECT note LIKE 'id', note = 'id', concat(note, 'id'), note || 'id' FROM t"))
                .as("a string that is an operand").isEmpty();
    }

    @Test
    @DisplayName("Text it cannot read names nothing, and never throws")
    void nonsense() {
        assertThat(SimpleSelectParser.renamedColumns(null)).isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("")).isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("UPDATE t SET a = 1")).isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("SELECT 1 AS one")).as("no FROM").isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("SELECT 'open AS id FROM t")).isEmpty();
        assertThat(SimpleSelectParser.renamedColumns("SELECT a) AS id, (b AS c FROM t"))
                .as("unbalanced brackets").isNotNull();
        assertThat(SimpleSelectParser.renamedColumns("SELECT , AS FROM t")).isNotNull();
    }
}
