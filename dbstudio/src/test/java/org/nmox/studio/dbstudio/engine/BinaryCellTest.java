package org.nmox.studio.dbstudio.engine;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.sql.Blob;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * By which of the driver's roads a binary cell is counted, and that the
 * bytes are never held. Two roads, each for a reason:
 *
 * <ul>
 *   <li>a column the driver calls BLOB is asked for its {@code Blob} and
 *       that for its length. The stream would give the same number after
 *       reading every byte of the cell: a grid of 10,000 rows of 10,000
 *       bytes would read 100 MB to print 10,000 numbers;</li>
 *   <li>every other binary type is counted off its stream and never
 *       asked for a {@code Blob}: pgJDBC calls {@code bytea} BINARY and
 *       reads {@code getBlob} on it as the number of a large object,
 *       which failed the whole query.</li>
 * </ul>
 */
class BinaryCellTest {

    /** One cell of {@code bytes} (null for SQL NULL); every way it is asked for is written to {@code roads}. */
    private static ResultSet cell(int type, byte[] bytes, boolean blobRefused, List<String> roads) {
        ResultSetMetaData metadata = (ResultSetMetaData) Proxy.newProxyInstance(BinaryCellTest.class.getClassLoader(),
                new Class<?>[]{ResultSetMetaData.class}, (p, method, args) -> type);
        Blob blob = (Blob) Proxy.newProxyInstance(BinaryCellTest.class.getClassLoader(),
                new Class<?>[]{Blob.class}, (p, method, args) -> {
                    roads.add("blob." + method.getName());
                    return (long) bytes.length;
                });
        return (ResultSet) Proxy.newProxyInstance(BinaryCellTest.class.getClassLoader(),
                new Class<?>[]{ResultSet.class}, (p, method, args) -> {
                    if (method.getName().equals("getMetaData")) {
                        return metadata;
                    }
                    roads.add(method.getName());
                    return switch (method.getName()) {
                        case "getBlob" -> {
                            if (blobRefused) {
                                throw new SQLFeatureNotSupportedException("no blob here");
                            }
                            yield bytes == null ? null : blob;
                        }
                        case "getBinaryStream" -> bytes == null ? null : new ByteArrayInputStream(bytes);
                        default -> throw new AssertionError("a binary cell is not read by " + method.getName());
                    };
                });
    }

    @Test
    @DisplayName("a BLOB is asked its length once and its bytes are not read; the other binary types are counted off the stream and never asked for a Blob")
    void eachTypeGoesByItsOwnRoad() throws SQLException {
        byte[] bytes = new byte[20_000]; // more than one buffer
        List<String> roads = new ArrayList<>();

        CellMarks.Cell blob = JdbcCore.read(cell(Types.BLOB, bytes, false, roads), 1);
        assertThat(blob).isEqualTo(new CellMarks.Cell("[20000 bytes]", CellMarks.Shown.BINARY));
        assertThat(roads).containsExactly("getBlob", "blob.length");

        for (int type : new int[]{Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY}) {
            roads.clear();
            assertThat(JdbcCore.read(cell(type, bytes, false, roads), 1)).isEqualTo(blob);
            assertThat(roads).as("type %s", type).containsExactly("getBinaryStream");
        }
    }

    @Test
    @DisplayName("a driver that will not give a Blob is counted by the stream, and a NULL is NULL by either road")
    void theRefusalAndTheNull() throws SQLException {
        List<String> roads = new ArrayList<>();
        assertThat(JdbcCore.read(cell(Types.BLOB, new byte[3], true, roads), 1).text()).isEqualTo("[3 bytes]");
        assertThat(roads).containsExactly("getBlob", "getBinaryStream");
        for (int type : new int[]{Types.BLOB, Types.BINARY}) {
            assertThat(JdbcCore.read(cell(type, null, false, roads), 1).shown()).isEqualTo(CellMarks.Shown.NULL);
        }
    }
}
