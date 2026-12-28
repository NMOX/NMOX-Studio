package org.nmox.studio.dbstudio.engine;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The editability gate: a grid edits only when the backend speaks a
 * modeled SQL dialect, the statement is a simple single-table SELECT,
 * the table is a base table with a primary key, and every key column
 * is in the grid — every other outcome carries one short honest
 * reason. EXPLAIN output is pinned read-only here.
 */
class EditGateTest {

    private static final TableInfo USERS = new TableInfo("", "public", "users", "TABLE");
    private static final TableInfo V_USERS = new TableInfo("", "public", "v_users", "VIEW");
    private static final List<TableInfo> CONTAINERS = List.of(USERS, V_USERS);
    private static final List<ColumnInfo> WITH_PK = List.of(
            new ColumnInfo("id", "INTEGER", 10, false, true),
            new ColumnInfo("name", "TEXT", 0, true, false));
    private static final List<ColumnInfo> NO_PK = List.of(
            new ColumnInfo("id", "INTEGER", 10, false, false),
            new ColumnInfo("name", "TEXT", 0, true, false));

    private static QueryResult grid(String statement) {
        return grid(statement, List.of("id", "name"));
    }

    /**
     * A grid as a PostgreSQL driver hands it over: the rows came from the
     * table the statement names, in {@code public}.
     */
    private static QueryResult grid(String statement, List<String> columns) {
        TableOrigin origin = SimpleSelectParser.singleTable(statement)
                .map(name -> name.substring(name.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT))
                .map(table -> new TableOrigin("", "public", table)).orElse(null);
        return grid(statement, columns, origin);
    }

    private static QueryResult grid(String statement, List<String> columns, TableOrigin origin) {
        return new QueryResult(columns, List.of(List.of("1", "ada")),
                1, -1, false, 1, null, statement, origin);
    }

    @Test
    @DisplayName("A single-table SELECT on a PK'd table is editable — no reason, armed session")
    void happyPathEditable() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM users;"), CONTAINERS, t -> WITH_PK);

        assertThat(decision.editable()).isTrue();
        assertThat(decision.reason()).isNull();
        assertThat(decision.session().table()).isEqualTo(USERS);
    }

    /** The seventh review: 20 grids on a server 100 ms away outlasted the Cancel's limit, and the session was closed. */
    @Test
    @DisplayName("once Cancel was pressed the server is asked nothing more about a grid, which is read-only and says why; what needs no question keeps its own reason")
    void aCancelledRunAsksNothing() {
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.POSTGRES, DbEngine.SQLITE)) {
            DbBackend asked = (DbBackend) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{DbBackend.class}, (proxy, method, args) -> {
                        throw new AssertionError(engine + " was asked " + method.getName());
                    });
            assertThat(EditGate.decide(engine, DbEngine.Kind.SQL, grid("SELECT * FROM users"), CONTAINERS,
                    EditGate.Source.of(asked, () -> true))).isEqualTo(new EditGate.Decision(null,
                    "Read-only \u2014 run the query again to edit: Cancel was pressed before DB Studio had checked this grid"));
            assertThat(EditGate.decide(engine, DbEngine.Kind.SQL, grid("SELECT 1"), CONTAINERS,
                    EditGate.Source.of(asked, () -> true)).reason()).doesNotContain("Cancel");
        }
    }

    @Test
    @DisplayName("Document engines stay read-only")
    void documentEngineReadOnly() {
        EditGate.Decision decision = EditGate.decide(DbEngine.MONGODB,
                DbEngine.Kind.DOCUMENT, grid("{\"find\": \"users\"}"),
                List.of(), t -> WITH_PK);

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only — document engine");
    }

    @Test
    @DisplayName("A Services connection without a modeled dialect stays read-only")
    void unmodeledDialectReadOnly() {
        EditGate.Decision decision = EditGate.decide(null, DbEngine.Kind.SQL,
                grid("SELECT * FROM users"), CONTAINERS, t -> WITH_PK);

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only — SQL dialect not modeled");
    }

    @Test
    @DisplayName("Joins are not a single-table SELECT")
    void joinReadOnly() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM users u JOIN orders o ON o.user_id = u.id;"),
                CONTAINERS, t -> WITH_PK);

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only — not a single-table SELECT");
    }

    @Test
    @DisplayName("An EXPLAIN result never qualifies for editing")
    void explainReadOnly() {
        EditGate.Decision plain = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid(ExplainQueries.explain(DbEngine.POSTGRES, "SELECT * FROM users;")),
                CONTAINERS, t -> WITH_PK);
        EditGate.Decision sqlite = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL,
                grid(ExplainQueries.explain(DbEngine.SQLITE, "SELECT * FROM users;")),
                CONTAINERS, t -> WITH_PK);

        assertThat(plain.editable()).isFalse();
        assertThat(plain.reason()).isEqualTo("Read-only — not a single-table SELECT");
        assertThat(sqlite.editable()).isFalse();
        assertThat(sqlite.reason()).isEqualTo("Read-only — not a single-table SELECT");
    }

    @Test
    @DisplayName("Errors and update counts are not editable grids")
    void nonGridsReadOnly() {
        QueryResult error = new QueryResult(List.of(), List.of(), 0, -1, false, 1,
                "boom", "SELECT * FROM users;");
        QueryResult update = new QueryResult(List.of(), List.of(), 0, 3, false, 1,
                null, "UPDATE users SET name = 'x';");

        assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, error,
                List.of(), t -> WITH_PK).reason()).isEqualTo("Read-only — not a result grid");
        assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, update,
                List.of(), t -> WITH_PK).reason()).isEqualTo("Read-only — not a result grid");
        assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, null,
                List.of(), t -> WITH_PK).reason()).isEqualTo("Read-only — not a result grid");
    }

    @Test
    @DisplayName("Views stay read-only when the container list knows them")
    void viewReadOnly() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM v_users;"), CONTAINERS, t -> WITH_PK);

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only — v_users is a view");
    }

    /**
     * 3.13.3 put PostgreSQL's materialized views in the tree. One has no
     * primary key, so the gate already refused it, in words about a key it
     * can never have. It is refused as what it is, and its columns are not
     * read to find that out.
     */
    @Test
    @DisplayName("A materialized, temporary or system view is a view; a partitioned or virtual table is not")
    void everyKindOfViewIsReadOnlyAsAView() {
        for (String kind : List.of("MATERIALIZED VIEW", "TEMPORARY VIEW", "SYSTEM VIEW", "materialized view ")) {
            TableInfo totals = new TableInfo("", "public", "totals", kind);
            boolean[] asked = {false};
            EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                    grid("SELECT * FROM totals;"), List.of(USERS, totals), t -> {
                        asked[0] = true;
                        return NO_PK;
                    });

            assertThat(decision.editable()).as(kind).isFalse();
            assertThat(decision.reason()).as(kind).isEqualTo("Read-only — totals is a view");
            assertThat(asked[0]).as("%s: refused before its columns are read", kind).isFalse();
        }
        for (String kind : List.of("TABLE", "PARTITIONED TABLE", "VIRTUAL TABLE", "FOREIGN TABLE",
                "TEMPORARY TABLE", "LOCAL TEMPORARY")) {
            TableInfo events = new TableInfo("", "public", "events", kind);
            assertThat(events.isView()).as(kind).isFalse();
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                    grid("SELECT * FROM events;"), List.of(events), t -> WITH_PK).editable())
                    .as("%s with its key in the grid takes an edit", kind).isTrue();
        }
        assertThat(new TableInfo("", "", "x", null).isView()).isFalse();
    }

    @Test
    @DisplayName("Unreachable metadata stays read-only")
    void noMetadataReadOnly() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM users;"), CONTAINERS, t -> List.of());

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only — no column metadata for users");
    }

    @Test
    @DisplayName("A table without a primary key stays read-only")
    void noPrimaryKeyReadOnly() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM users;"), CONTAINERS, t -> NO_PK);

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only — no primary key on users");
    }

    @Test
    @DisplayName("A grid missing a primary-key column stays read-only, and says which")
    void pkNotSelectedReadOnly() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT name FROM users;", List.of("name")), CONTAINERS, t -> WITH_PK);

        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo(
                "Read-only — primary key column id not in the result (SELECT * always works)");
    }

    @Test
    @DisplayName("A qualified table resolves to the container's real TableInfo")
    void qualifiedNameResolvesFromContainers() {
        AtomicReference<TableInfo> asked = new AtomicReference<>();
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM public.users;"), CONTAINERS,
                t -> {
                    asked.set(t);
                    return WITH_PK;
                });

        assertThat(decision.editable()).isTrue();
        assertThat(asked.get()).isEqualTo(USERS); // catalog/schema/type recovered
    }

    @Test
    @DisplayName("Resolution is case-insensitive, like SQL identifiers")
    void caseInsensitiveResolution() {
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM USERS;"), CONTAINERS, t -> WITH_PK);

        assertThat(decision.editable()).isTrue();
        assertThat(decision.session().table()).isEqualTo(USERS);
    }

    @Test
    @DisplayName("A cold container cache is asked for the exact table the driver named")
    void coldCacheSynthesizesLookup() {
        AtomicReference<TableInfo> asked = new AtomicReference<>();
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM public.users;"), List.of(),
                t -> {
                    asked.set(t);
                    return WITH_PK;
                });

        assertThat(decision.editable()).isTrue();
        assertThat(asked.get().name()).isEqualTo("users");
        assertThat(asked.get().schema()).isEqualTo("public");
        assertThat(asked.get().catalog()).isEmpty();
    }

    // ---- which table (3.13.4) -----------------------------------------

    private static final String NOT_CONFIRMED =
            "Read-only — the server did not say which table named acct these rows came from";

    /**
     * Measured on PostgreSQL 16 before 3.13.4: with {@code acct} in two
     * schemas the gate took the first container of that name, the grid
     * showed {@code public.acct} and Apply rewrote {@code aaa_tenant.acct}.
     * The same with a temporary {@code acct} over a real one.
     */
    @Test
    @DisplayName("PostgreSQL: the table is the one the driver reported, not the first of that name")
    void theRowsOwnTableWinsOverASameNamedOne() {
        TableInfo tenant = new TableInfo("postgres", "aaa_tenant", "acct", "TABLE");
        TableInfo shared = new TableInfo("postgres", "public", "acct", "TABLE");
        TableInfo temp = new TableInfo("postgres", "pg_temp_3", "acct", "TEMPORARY TABLE");
        List<TableInfo> listed = List.of(tenant, shared, temp);

        for (TableInfo source : listed) {
            AtomicReference<TableInfo> asked = new AtomicReference<>();
            EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                    grid("SELECT * FROM acct", List.of("id", "name"),
                            new TableOrigin("", source.schema(), "acct")),
                    listed, t -> {
                        asked.set(t);
                        return WITH_PK;
                    });

            assertThat(decision.editable()).as(source.schema()).isTrue();
            assertThat(asked.get()).as("the key is read from %s.acct", source.schema()).isEqualTo(source);
            assertThat(decision.session().table()).as("and the UPDATE names it").isEqualTo(source);
        }

        AtomicReference<TableInfo> asked = new AtomicReference<>();
        EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM acct", List.of("id", "name"), new TableOrigin("", "made_later", "acct")),
                listed, t -> {
                    asked.set(t);
                    return WITH_PK;
                });
        assertThat(asked.get()).as("a schema the tree has not listed yet is still the one asked")
                .isEqualTo(new TableInfo("", "made_later", "acct", "TABLE"));
    }

    @Test
    @DisplayName("PostgreSQL, MySQL, MariaDB: no table reported, or another one, and the grid is read-only")
    void anUnconfirmedTableIsReadOnly() {
        List<TableInfo> listed = List.of(new TableInfo("shop", "public", "acct", "TABLE"));
        for (DbEngine engine : List.of(DbEngine.POSTGRES, DbEngine.MYSQL, DbEngine.MARIADB)) {
            for (TableOrigin origin : java.util.Arrays.asList(
                    null,                                       // the driver named no table
                    new TableOrigin("", "", "acct"),            // a name and nothing to place it
                    new TableOrigin("shop", "public", "acct_archive"))) { // not the table the statement names
                boolean[] columnsRead = {false};
                EditGate.Decision decision = EditGate.decide(engine, DbEngine.Kind.SQL,
                        grid("SELECT * FROM acct", List.of("id", "name"), origin), listed, t -> {
                            columnsRead[0] = true;
                            return WITH_PK;
                        });

                assertThat(decision.editable()).as("%s %s", engine, origin).isFalse();
                assertThat(decision.reason()).as("%s %s", engine, origin).isEqualTo(NOT_CONFIRMED);
                assertThat(columnsRead[0]).as("refused before any table's columns are read").isFalse();
            }
        }
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT * FROM acct", List.of("id", "name"), new TableOrigin("postgres", "", "acct")),
                listed, t -> WITH_PK).reason())
                .as("PostgreSQL needs the schema; a catalog does not place a table").isEqualTo(NOT_CONFIRMED);
        assertThat(EditGate.decide(DbEngine.MARIADB, DbEngine.Kind.SQL,
                grid("SELECT * FROM acct", List.of("id", "name"), new TableOrigin("", "public", "acct")),
                listed, t -> WITH_PK).reason())
                .as("MariaDB needs the database; it has no schemas").isEqualTo(NOT_CONFIRMED);
    }

    /**
     * Measured on MariaDB 11.8 and MySQL 8.4 before 3.13.4: {@code SELECT *
     * FROM nmox_other.acct}, and {@code SELECT * FROM acct} after
     * {@code USE nmox_other}, each took the key of {@code acct} in the
     * connection's own database. One cell edited, two rows rewritten.
     */
    @Test
    @DisplayName("MySQL, MariaDB: the table is in the database the driver reported; a temporary one wins")
    void theDatabaseTheRowsCameFrom() {
        TableInfo live = new TableInfo("nmox_live", "", "acct", "TABLE");
        TableInfo temp = new TableInfo("nmox_live", "", "acct", "LOCAL TEMPORARY");
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            for (String statement : List.of("SELECT * FROM acct", "SELECT * FROM nmox_other.acct")) {
                AtomicReference<TableInfo> asked = new AtomicReference<>();
                EditGate.Decision decision = EditGate.decide(engine, DbEngine.Kind.SQL,
                        grid(statement, List.of("id", "name"), new TableOrigin("nmox_other", "", "acct")),
                        List.of(live), t -> {
                            asked.set(t);
                            return WITH_PK;
                        });

                assertThat(decision.editable()).isTrue();
                assertThat(asked.get()).as("%s: %s", engine, statement)
                        .isEqualTo(new TableInfo("nmox_other", "", "acct", "TABLE"));
            }
            assertThat(EditGate.target(engine, "acct", new TableOrigin("NMOX_LIVE", "", "ACCT"), List.of(live)))
                    .as("names are matched without case, as the server may fold them").isEqualTo(live);
            for (List<TableInfo> listed : List.of(List.of(live, temp), List.of(temp, live))) {
                assertThat(EditGate.target(engine, "acct", new TableOrigin("nmox_live", "", "acct"), listed))
                        .as("a temporary table hides the real one on the server, so it is the one described")
                        .isEqualTo(temp);
            }
        }
    }

    @Test
    @DisplayName("SQLite: a bare name is looked up as before, a name with its schema keeps the schema")
    void sqliteKeepsTheWrittenSchema() {
        TableInfo acct = new TableInfo("", "", "acct", "TABLE");
        assertThat(EditGate.target(DbEngine.SQLITE, "acct", null, List.of(acct)))
                .as("sqlite-jdbc reports no schema, and none is needed").isEqualTo(acct);
        assertThat(EditGate.target(DbEngine.SQLITE, "other.acct", new TableOrigin("", "", "acct"), List.of(acct)))
                .as("an attached database's table is asked for in its own schema")
                .isEqualTo(new TableInfo("", "other", "acct", "TABLE"));
    }

    // ---- a result column that only looks like the key (3.13.4) --------

    @Test
    @DisplayName("A value renamed onto a real column's name makes the grid read-only; other renames do not")
    void aRenameOntoARealColumnIsReadOnly() {
        for (String statement : List.of(
                "SELECT owner_id AS id, name FROM users",
                "SELECT owner_id id, name FROM users",
                "SELECT id, upper(name) AS name FROM users",
                "SELECT id, lower(name) \"NAME\" FROM users")) {
            EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                    grid(statement), CONTAINERS, t -> WITH_PK);

            assertThat(decision.editable()).as(statement).isFalse();
            assertThat(decision.reason()).as(statement).startsWith("Read-only — the ")
                    .endsWith(" column of the table");
        }
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT owner_id AS id, name FROM users"), CONTAINERS, t -> WITH_PK).reason())
                .isEqualTo("Read-only — the id shown here is not the id column of the table");

        for (String statement : List.of(
                "SELECT id AS id, name FROM users",
                "SELECT u.id AS id, u.name name FROM users u",
                "SELECT id, name, upper(name) AS shout FROM users",
                "SELECT id, name, length(name) FROM users")) {
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                    grid(statement), CONTAINERS, t -> WITH_PK).editable()).as(statement).isTrue();
        }
    }

    /**
     * PostgreSQL labels {@code length(name)} as {@code length}, and a
     * table can have a column of that name. The driver says which result
     * columns no table gave ({@link TableOrigin#computed}).
     */
    @Test
    @DisplayName("A computed value under a label the table also has makes the grid read-only")
    void aComputedValueUnderARealColumnsName() {
        List<ColumnInfo> withLength = List.of(
                new ColumnInfo("id", "int4", 10, false, true),
                new ColumnInfo("name", "text", 0, true, false),
                new ColumnInfo("length", "int4", 10, true, false));
        String statement = "SELECT id, name, length(name) FROM users";

        EditGate.Decision computed = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid(statement, List.of("id", "name", "length"), new TableOrigin("", "public", "users", List.of(2))),
                CONTAINERS, t -> withLength);
        assertThat(computed.editable()).isFalse();
        assertThat(computed.reason()).isEqualTo("Read-only — the length shown here is not the length column of the table");

        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid("SELECT id, name, length FROM users", List.of("id", "name", "length"),
                        new TableOrigin("", "public", "users")), CONTAINERS, t -> withLength).editable())
                .as("the table's own length column").isTrue();
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid(statement, List.of("id", "name", "LENGTH"), new TableOrigin("", "public", "users", List.of(2))),
                CONTAINERS, t -> withLength).editable())
                .as("the label is matched without case, as the edit session matches it").isFalse();
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL,
                grid(statement, List.of("id", "name", "length"), new TableOrigin("", "public", "users", List.of(2, 9, -1))),
                CONTAINERS, t -> WITH_PK).editable())
                .as("a computed column the table has no column for costs nothing; a position off the grid is ignored")
                .isTrue();
        assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL,
                grid("SELECT id, name FROM users", List.of("id", "name"), new TableOrigin("", "", "users", List.of(0))),
                CONTAINERS, t -> WITH_PK).reason())
                .as("the key itself, computed: SQLite's driver says so too")
                .isEqualTo("Read-only — the id shown here is not the id column of the table");
    }

    // ---- a connection Apply does not own, names by case, rules --------

    /** A source that answers as a backend would, with the three later questions set per test. */
    private static EditGate.Source source(List<ColumnInfo> columns, boolean shared, String rule, int[] askedMode) {
        return new EditGate.Source() {
            @Override
            public List<ColumnInfo> columns(TableInfo table) {
                return columns;
            }

            @Override
            public boolean backslashEscapes() {
                askedMode[0]++;
                return true;
            }

            @Override
            public boolean sharesConnection() {
                return shared;
            }

            @Override
            public String insteadOfUpdateRule(TableInfo table) {
                return rule;
            }
        };
    }

    static final String SHARED = "Read-only — to edit, add this database as a connection in DB Studio: this one is"
            + " shared with the Services window and the SQL editor, so a change made here could not be promised whole";

    @Test
    @DisplayName("A grid on a connection DB Studio does not own is read-only on every engine, with one sentence that says why and what to do; it is said only of a grid that would otherwise be editable")
    void aSharedConnectionIsReadOnly() {
        TableOrigin shopUsers = new TableOrigin("shop", "", "users");
        List<TableInfo> listed = List.of(new TableInfo("shop", "", "users", "TABLE"));
        for (DbEngine engine : List.of(DbEngine.POSTGRES, DbEngine.SQLITE, DbEngine.MYSQL, DbEngine.MARIADB)) {
            boolean mySql = engine == DbEngine.MYSQL || engine == DbEngine.MARIADB;
            QueryResult grid = mySql ? grid("SELECT * FROM users", List.of("id", "name"), shopUsers)
                    : grid("SELECT * FROM users");
            List<TableInfo> containers = mySql ? listed : CONTAINERS;
            int[] askedMode = {0};

            EditGate.Decision shared = EditGate.decide(engine, DbEngine.Kind.SQL, grid, containers,
                    source(WITH_PK, true, "", askedMode));

            assertThat(shared.editable()).as("%s", engine).isFalse();
            assertThat(shared.session()).as("no session is armed: there is nothing to Apply").isNull();
            assertThat(shared.reason()).as("%s", engine).isEqualTo(SHARED);
            assertThat(askedMode[0]).as("and the session is not asked a question for a grid it will not edit").isZero();
            assertThat(EditGate.decide(engine, DbEngine.Kind.SQL, grid, containers,
                    source(WITH_PK, false, "", askedMode)).editable())
                    .as("%s: the same grid on a connection of DB Studio's own", engine).isTrue();
            assertThat(EditGate.decide(engine, DbEngine.Kind.SQL, grid, containers,
                    source(NO_PK, true, "", askedMode)).reason())
                    .as("%s: a grid nobody could edit keeps its own reason; adding the database would not help", engine)
                    .isEqualTo("Read-only — no primary key on users");
        }
    }

    @Test
    @DisplayName("Two columns whose names differ only by letter case make the grid read-only on any engine, and the sentence names both")
    void namesThatDifferOnlyByCaseAreReadOnly() {
        List<ColumnInfo> twinKeys = List.of(
                new ColumnInfo("ID", "int4", 10, false, true),
                new ColumnInfo("id", "int4", 10, false, false),
                new ColumnInfo("note", "text", 0, true, false));
        List<ColumnInfo> twinNotes = List.of(
                new ColumnInfo("id", "int4", 10, false, true),
                new ColumnInfo("Note", "text", 0, true, false),
                new ColumnInfo("note", "text", 0, true, false));
        for (DbEngine engine : List.of(DbEngine.POSTGRES, DbEngine.SQLITE)) {
            assertThat(EditGate.decide(engine, DbEngine.Kind.SQL,
                    grid("SELECT * FROM users", List.of("ID", "id", "note")), CONTAINERS, t -> twinKeys).reason())
                    .as("%s", engine).isEqualTo("Read-only — the columns ID and id of users differ only by letter"
                    + " case, and an edit could be written to the wrong one");
            assertThat(EditGate.decide(engine, DbEngine.Kind.SQL,
                    grid("SELECT * FROM users", List.of("id", "Note", "note")), CONTAINERS, t -> twinNotes).reason())
                    .as("%s", engine).isEqualTo("Read-only — the columns Note and note of users differ only by"
                    + " letter case, and an edit could be written to the wrong one");
        }
    }

    @Test
    @DisplayName("PostgreSQL matches a grid label to a column exactly: a key the grid shows under another case is not the key; the other engines match without case")
    void postgresMatchesNamesExactly() {
        List<ColumnInfo> upperKey = List.of(
                new ColumnInfo("ID", "int4", 10, false, true),
                new ColumnInfo("name", "text", 0, true, false));
        QueryResult labelled = grid("SELECT * FROM users", List.of("id", "name"));

        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, labelled, CONTAINERS, t -> upperKey).reason())
                .isEqualTo("Read-only — primary key column ID not in the result (SELECT * always works)");
        EditGate.Decision sqlite = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, labelled, CONTAINERS,
                t -> upperKey);
        assertThat(sqlite.editable()).as("SQLite's ID and id are one column").isTrue();
        sqlite.session().edit(0, 1, "x");
        assertThat(sqlite.session().statements(DbEngine.SQLITE))
                .containsExactly("UPDATE \"public\".\"users\" SET \"name\" = 'x' WHERE \"ID\" = 1;");

        // and inside an armed PostgreSQL session a label that is no column's, by case, takes no edit
        List<ColumnInfo> mixed = List.of(
                new ColumnInfo("id", "int4", 10, false, true),
                new ColumnInfo("Name", "text", 0, true, false));
        EditGate.Decision pg = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, labelled, CONTAINERS, t -> mixed);
        assertThat(pg.editable()).isTrue();
        assertThat(pg.session().editableColumn(1)).as("\"name\" is not \"Name\" on PostgreSQL").isFalse();
    }

    @Test
    @DisplayName("PostgreSQL: a table with a rule that runs in place of an UPDATE is read-only and names the rule; a table whose rules could not be read is read-only too; nobody else is asked")
    void anInsteadRuleIsReadOnly() {
        int[] askedMode = {0};
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid("SELECT * FROM users"), CONTAINERS,
                source(WITH_PK, false, "quietly", askedMode)).reason())
                .isEqualTo("Read-only — users has a rule (quietly) that runs in place of an UPDATE, so an edit made"
                + " here would not change the row it shows");
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid("SELECT * FROM users"), CONTAINERS,
                source(WITH_PK, false, null, askedMode)).reason())
                .as("unread is not 'none'")
                .isEqualTo("Read-only — DB Studio could not read whether users has a rule that runs in place of an"
                + " UPDATE");
        assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid("SELECT * FROM users"), CONTAINERS,
                source(WITH_PK, false, "", askedMode)).editable()).isTrue();
        assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid("SELECT * FROM users"), CONTAINERS,
                source(WITH_PK, false, null, askedMode)).editable())
                .as("rules are PostgreSQL's: no other engine's grid waits on the answer").isTrue();
    }

    // ---- how the session reads a backslash (3.13.4) -------------------

    @Test
    @DisplayName("a MySQL or MariaDB table on an engine without transactions is read-only and named; one whose engine nobody could read is edited, and the preview is told")
    void anEngineWithoutTransactions() {
        TableOrigin shopUsers = new TableOrigin("shop", "", "users");
        List<TableInfo> listed = List.of(new TableInfo("shop", "", "users", "TABLE"));
        Undo unknown = new Undo(Undo.Promise.UNKNOWN, "ROCKSDB");
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB, DbEngine.SQLITE)) {
            for (Undo undo : List.of(Undo.WHOLE, unknown, new Undo(Undo.Promise.NONE, "MyISAM"))) {
                EditGate.Decision decision = EditGate.decide(engine, DbEngine.Kind.SQL,
                        grid("SELECT * FROM users", List.of("id", "name"), shopUsers), listed, new EditGate.Source() {
                            @Override
                            public List<ColumnInfo> columns(TableInfo table) {
                                return WITH_PK;
                            }

                            @Override
                            public boolean backslashEscapes() {
                                return true;
                            }

                            @Override
                            public Undo undo(TableInfo table) {
                                assertThat(table.name()).isEqualTo("users");
                                return undo;
                            }
                        });
                if (engine == DbEngine.SQLITE) {
                    assertThat(decision.session().undo()).as("not asked").isEqualTo(Undo.WHOLE);
                } else if (undo.promise() == Undo.Promise.NONE) {
                    assertThat(decision.reason()).isEqualTo("Read-only \u2014 users is stored by the MyISAM engine, which"
                            + " has no transactions, so an edit made here could overwrite a newer value or stop half done;"
                            + " change it with an UPDATE in the console");
                } else {
                    assertThat(decision.session().undo()).isEqualTo(undo);
                }
            }
        }
    }

    @Test
    @DisplayName("the engine a backend names is the one the gate hears of")
    void theBackendsWordOnTheEngineReachesTheGate() {
        Undo said = new Undo(Undo.Promise.NONE, "MEMORY");
        DbBackend backend = (DbBackend) java.lang.reflect.Proxy.newProxyInstance(EditGateTest.class.getClassLoader(),
                new Class<?>[]{DbBackend.class}, (proxy, method, args) -> method.getName().equals("undo") ? said : null);
        assertThat(EditGate.Source.of(backend).undo(new TableInfo("shop", "", "users", "TABLE"))).isSameAs(said);
    }

    @Test
    @DisplayName("The backslash mode is asked once, of MySQL and MariaDB only, and only for an editable grid")
    void theBackslashModeIsAskedWhenItMatters() {
        TableOrigin shopUsers = new TableOrigin("shop", "", "users");
        List<TableInfo> listed = List.of(new TableInfo("shop", "", "users", "TABLE"));
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            for (boolean escapes : new boolean[]{true, false}) {
                int[] asked = {0};
                EditGate.Decision decision = EditGate.decide(engine, DbEngine.Kind.SQL,
                        grid("SELECT * FROM users", List.of("id", "name"), shopUsers), listed, t -> WITH_PK,
                        () -> {
                            asked[0]++;
                            return escapes;
                        });

                assertThat(asked[0]).as("%s asked once", engine).isEqualTo(1);
                decision.session().edit(0, 1, "C:\\");
                assertThat(decision.session().statements(engine)).as("%s escapes=%s", engine, escapes)
                        .containsExactly(escapes
                                ? "UPDATE `shop`.`users` SET `name` = 'C:\\\\' WHERE `id` = 1;"
                                : "UPDATE `shop`.`users` SET `name` = CONCAT('C:', CHAR(92 USING utf8mb4))"
                                        + " WHERE `id` = 1;");
            }
            int[] asked = {0};
            EditGate.decide(engine, DbEngine.Kind.SQL,
                    grid("SELECT * FROM users", List.of("id", "name"), shopUsers), listed, t -> NO_PK,
                    () -> {
                        asked[0]++;
                        return true;
                    });
            assertThat(asked[0]).as("a read-only grid costs no round trip").isZero();
        }
        for (DbEngine engine : List.of(DbEngine.POSTGRES, DbEngine.SQLITE)) {
            int[] asked = {0};
            EditGate.Decision decision = EditGate.decide(engine, DbEngine.Kind.SQL,
                    grid("SELECT * FROM users"), CONTAINERS, t -> WITH_PK, () -> {
                        asked[0]++;
                        return false;
                    });
            assertThat(decision.editable()).isTrue();
            assertThat(asked[0]).as("%s has no such mode", engine).isZero();
        }
    }
}
