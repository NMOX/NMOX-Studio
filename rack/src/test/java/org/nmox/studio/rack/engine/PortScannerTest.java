package org.nmox.studio.rack.engine;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** lsof -F pctn parsing on canned output - no scanning needed. */
class PortScannerTest {

    @Test
    @DisplayName("Ports map to their owning process, deduped, sorted")
    void parsesField() {
        String out = """
                p501
                cnode
                n*:5173
                n127.0.0.1:5173
                p777
                cpostgres
                n127.0.0.1:5432
                p888
                ccom.docke
                n*:8080
                """;
        List<PortScanner.PortInfo> ports = PortScanner.parse(out);
        assertThat(ports).hasSize(3);
        assertThat(ports.get(0).port()).isEqualTo(5173);
        assertThat(ports.get(0).command()).isEqualTo("node");
        assertThat(ports.get(0).pid()).isEqualTo(501);
        assertThat(ports.get(1).port()).isEqualTo(5432);
        assertThat(ports.get(2).command()).isEqualTo("com.docke");
    }

    @Test
    @DisplayName("two programs on one port, each on an address of its own, are two rows; a program's own children are not")
    void twoOnOnePort() {
        PortScanner.PortInfo vite = new PortScanner.PortInfo(3000, 501, "node");
        PortScanner.PortInfo django = new PortScanner.PortInfo(3000, 777, "Python");
        assertThat(PortScanner.parse("p501\ncnode\nn*:3000\nn[::1]:3000\np502\ncnode\nn*:3000\np777\ncPython\nn127.0.0.1:3000\n"))
                .containsExactly(vite, django);
        assertThat(PortScanner.parse("p501\ncnode\nf3\ntIPv4\nn*:3000\np777\ncPython\nf3\ntIPv6\nn*:3000\n"))
                .as("lsof writes every address of IPv4 and of IPv6 the same").containsExactly(vite, django);
        assertThat(PortScanner.parse("p501\ncnode\nf3\ntIPv6\nn*:3000\np502\ncnode\nf3\ntIPv6\nn*:3000\n"))
                .as("a child").containsExactly(vite);
        assertThat(PortScanner.parseNetstat("""
                  TCP    0.0.0.0:3000           0.0.0.0:0              LISTENING       501
                  TCP    [::]:3000              [::]:0                 LISTENING       501
                  TCP    127.0.0.1:3000         0.0.0.0:0              LISTENING       777
                """, pid -> pid == 501 ? "node" : "Python")).containsExactly(vite, django);
    }

    @Test
    @DisplayName("IPv6 and odd name formats do not break the sweep")
    void handlesIpv6AndNoise() {
        String out = """
                p42
                cjava
                n[::1]:8000
                nlocalhost:9000
                nnoporthere
                """;
        List<PortScanner.PortInfo> ports = PortScanner.parse(out);
        assertThat(ports).extracting(PortScanner.PortInfo::port)
                .containsExactly(8000, 9000);
    }

    @Test
    @DisplayName("Empty output is an empty field, not an error")
    void emptyOutput() {
        assertThat(PortScanner.parse("")).isEmpty();
    }

    /** A program that ends with this code after these words; a "|" in them ends a line. */
    private static List<String> says(int exit, String out, String err) {
        return org.nmox.studio.rack.JavaChild.command(Lister.class, Integer.toString(exit), out, err);
    }

    /** Stands in for lsof and netstat on every system. */
    public static final class Lister {

        public static void main(String[] args) {
            System.out.print(args[1].replace('|', '\n'));
            System.err.print(args[2].replace('|', '\n'));
            System.exit(Integer.parseInt(args[0]));
        }
    }

    @Test
    @DisplayName("a tool that is not there, or that fails, has not looked, and the sweep says which (ledger 158)")
    void couldNotLook() {
        PortScanner.Sweep missing = PortScanner.sweep(List.of("nmox-no-such-lister"), false);
        assertThat(missing.looked()).isFalse();
        assertThat(missing.why()).contains("nmox-no-such-lister").contains("not");
        PortScanner.Sweep failed = PortScanner.sweep(says(1, "", "lsof: unacceptable port specification"), false);
        assertThat(failed.looked()).isFalse();
        assertThat(PortScanner.sweep(says(127, "", ""), false).looked()).isFalse();
        assertThat(PortScanner.sweep(says(1, "", ""), true).looked()).as("netstat ends with 0 or has failed").isFalse();
        assertThat(PortScanner.sweep(says(0, "", ""), true).looked()).isTrue();
        assertThat(PortScanner.sweep(says(0, "1\t/bin/busybox\t/dev/null|", ""), false).looked())
                .as("an lsof that knows none of the options lists every open file").isFalse();
        assertThat(PortScanner.sweep(says(0, "permission denied|", ""), false).looked())
                .as("an answer that is not lsof's").isFalse();
        assertThat(PortScanner.sweep(says(0, "p5|cnode|p99999999999999999999|", ""), false).looked())
                .as("a number that is none").isFalse();
    }

    @Test
    @DisplayName("lsof ends with 1 where nothing listens, and may grumble about a file system: it has looked")
    void lookedAndFoundNone() {
        assertThat(PortScanner.sweep(says(1, "", ""), false)).isEqualTo(new PortScanner.Sweep(List.of(), null));
        assertThat(PortScanner.sweep(says(1, "", "lsof: WARNING: can't stat() tracefs file system"), false).looked()).isTrue();
        assertThat(PortScanner.sweep(says(1, "p5|cnode|n*:3000|", "lsof: no pwd entry for UID 9"), false).ports())
                .containsExactly(new PortScanner.PortInfo(3000, 5, "node"));
    }

    @Test
    @DisplayName("Windows: netstat's listening rows, in any language, IPv6 too, with the program's name by its number")
    void netstat() {
        String german = """

                Aktive Verbindungen

                  Proto  Lokale Adresse         Remoteadresse          Status           PID
                  TCP    0.0.0.0:135            0.0.0.0:0              ABH\u00d6REN         1204
                  TCP    127.0.0.1:5173         0.0.0.0:0              ABH\u00d6REN         8812
                  TCP    127.0.0.1:5173         127.0.0.1:50211        HERGESTELLT      8812
                  TCP    127.0.0.1:50211        127.0.0.1:5173         HERGESTELLT      9000
                  TCP    [::]:135               [::]:0                 ABH\u00d6REN         1204
                  TCP    [::1]:3000             [::]:0                 ABH\u00d6REN         77
                  UDP    0.0.0.0:5353           *:*                                    4242
                """.replace("\n", "\r\n");
        assertThat(PortScanner.parseNetstat(german, pid -> pid == 8812 ? "node.exe" : ""))
                .containsExactly(new PortScanner.PortInfo(135, 1204, ""), new PortScanner.PortInfo(3000, 77, ""),
                        new PortScanner.PortInfo(5173, 8812, "node.exe"));
        assertThat(PortScanner.parseNetstat("", pid -> "")).isEmpty();
    }
}
