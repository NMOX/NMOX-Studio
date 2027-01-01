package org.nmox.studio.core.util;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.testsupport.KeptOut;
import org.nmox.studio.testsupport.LinkedFolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What is in a folder, and what is only linked from it. On Windows the links are junctions. */
class TreesTest {

    @TempDir
    Path tmp;

    private Path file(String at, String text) throws IOException {
        Path file = tmp.resolve(at);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    private Path folder(String at) throws IOException {
        return Files.createDirectories(tmp.resolve(at));
    }

    private static List<String> told(Path root, int depth) throws IOException {
        List<String> told = new ArrayList<>();
        Trees.walk(root, depth, false, (entry, own, link) -> {
            told.add(root.relativize(entry).toString().replace('\\', '/') + (link ? " ->" : ""));
            return FileVisitResult.CONTINUE;
        });
        java.util.Collections.sort(told);
        return told;
    }

    @Test
    @DisplayName("a linked folder is one entry, told of and not gone through; an ordinary one is no link")
    void links() throws Exception {
        file("out/a/precious.txt", "x");
        file("in/own/b.txt", "x");
        Path link = LinkedFolder.make(tmp.resolve("in/j"), tmp.resolve("out"));
        assertThat(Trees.isLink(link)).isTrue();
        assertThat(Trees.isLink(tmp.resolve("in/own"))).isFalse();
        assertThat(Trees.isLink(tmp.resolve("in/own/b.txt"))).isFalse();
        assertThat(Trees.isLink(tmp.resolve("nothing"))).isFalse();
        assertThat(told(tmp.resolve("in"), 9)).containsExactly("", "j ->", "own", "own/b.txt");
        assertThat(told(tmp.resolve("in"), 1)).containsExactly("", "j ->", "own");
        assertThat(told(link, 9)).as("the root is what was asked for").containsExactly("", "a", "a/precious.txt");
    }

    @Test
    @DisplayName("a link whose folder is gone, and one back to the folder it lies in, are entries like any other")
    void nowhereAndRound() throws Exception {
        Path in = folder("in");
        LinkedFolder.make(in.resolve("gone"), folder("was"));
        Files.delete(tmp.resolve("was"));
        LinkedFolder.make(in.resolve("round"), in);
        assertThat(told(in, 99)).containsExactly("", "gone ->", "round ->");
        Trees.delete(in);
        assertThat(in).doesNotExist();
    }

    @Test
    @DisplayName("of a link only the link is deleted, wherever it lies and also when it is what was named")
    void deletes() throws Exception {
        Path precious = file("out/a/precious.txt", "x");
        file("in/deep/er/b.txt", "x");
        LinkedFolder.make(tmp.resolve("in/deep/j"), tmp.resolve("out"));
        Trees.delete(tmp.resolve("in"));
        assertThat(tmp.resolve("in")).doesNotExist();
        assertThat(precious).hasContent("x");

        Path link = LinkedFolder.make(tmp.resolve("link"), tmp.resolve("out"));
        Trees.delete(link);
        assertThat(Files.exists(link, LinkOption.NOFOLLOW_LINKS)).isFalse();
        assertThat(precious).hasContent("x");
        Trees.delete(tmp.resolve("never there"));
    }

    @Test
    @DisplayName("what is read-only goes too, as git's objects are")
    void readOnly() throws Exception {
        Path object = file("in/.git/objects/ab/cdef", "x");
        assertThat(object.toFile().setWritable(false)).isTrue();
        Trees.delete(tmp.resolve("in"));
        assertThat(tmp.resolve("in")).doesNotExist();
    }

    @Test
    @DisplayName("the size is that of its own files")
    void size() throws Exception {
        file("out/large.txt", "x".repeat(1000));
        file("in/a.txt", "12345");
        file("in/sub/b.txt", "123");
        LinkedFolder.make(tmp.resolve("in/j"), tmp.resolve("out"));
        assertThat(Trees.size(tmp.resolve("in"))).isEqualTo(8);
        assertThat(Trees.size(tmp.resolve("nothing"))).isZero();
    }

    @Test
    @DisplayName("a folder that cannot be read ends a strict walk and is passed over by a lenient one")
    void unreadable() throws Exception {
        file("in/shut/a.txt", "12345");
        file("in/z.txt", "123");
        try (KeptOut kept = KeptOut.ofReading(tmp.resolve("in/shut"))) {
            assertThatThrownBy(() -> Trees.delete(tmp.resolve("in"))).isInstanceOf(IOException.class);
            assertThat(tmp.resolve("in/z.txt")).as("nothing is deleted before everything was looked at").exists();
            assertThat(Trees.size(tmp.resolve("in"))).isEqualTo(3);
        }
        assertThatThrownBy(() -> told(tmp.resolve("nothing"), 9)).isInstanceOf(NoSuchFileException.class);
    }

    @Test
    @DisplayName("a copy of a folder with linked folders works by itself: what is inside is its own, what is outside stays outside")
    void copies() throws Exception {
        file("out/lib.js", "lib");
        file("in/packages/a/index.js", "a");
        folder("in/node_modules");
        LinkedFolder.make(tmp.resolve("in/node_modules/a"), tmp.resolve("in/packages/a").toRealPath());
        LinkedFolder.make(tmp.resolve("in/node_modules/lib"), tmp.resolve("out").toAbsolutePath());
        LinkedFolder.make(tmp.resolve("in/packages/a/round"), tmp.resolve("in").toAbsolutePath());
        Path copy = tmp.resolve("copy");
        Trees.copy(tmp.resolve("in"), copy);

        if (File.separatorChar != '\\') { // told by its other name, the link inside is still one to the inside
            Path alias = LinkedFolder.make(tmp.resolve("alias"), tmp);
            Trees.copy(alias.resolve("in"), tmp.resolve("second"));
            assertThat(tmp.resolve("second/node_modules/a").toRealPath()).isEqualTo(tmp.toRealPath().resolve("second/packages/a"));
        }
        assertThat(copy.resolve("node_modules/lib/lib.js")).hasContent("lib");
        assertThat(copy.resolve("node_modules/a/index.js")).hasContent("a");
        Files.writeString(copy.resolve("node_modules/a/index.js"), "changed in the copy");
        assertThat(tmp.resolve("in/packages/a/index.js")).as("the copy leads back to nothing of the original").hasContent("a");
        if (File.separatorChar != '\\') {
            assertThat(copy.resolve("packages/a/index.js")).as("one package, by both its names").hasContent("changed in the copy");
            assertThat(Files.readSymbolicLink(copy.resolve("node_modules/lib"))).isEqualTo(tmp.resolve("out").toAbsolutePath());
            assertThat(Files.readSymbolicLink(copy.resolve("packages/a/round"))).isEqualTo(copy.toAbsolutePath());
        }
    }

    @Test
    @DisplayName("an account that may make no symbolic link gets what they lead to, links inside links too, and a ring ends")
    void noRightToLink() throws Exception {
        file("out/bin/tool.js", "tool");
        file("in/a.txt", "a");
        try {
            Files.createSymbolicLink(tmp.resolve("out/tool"), Path.of("bin/tool.js"));
            Files.createSymbolicLink(tmp.resolve("out/back"), tmp.resolve("in"));
            Files.createSymbolicLink(tmp.resolve("in/lib"), tmp.resolve("out"));
            Files.createSymbolicLink(tmp.resolve("in/up"), tmp);
        } catch (IOException notAllowed) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links for this account: " + notAllowed);
        }
        Path copy = tmp.resolve("copy");
        Trees.Linker refuses = (at, target) -> {
            throw new java.nio.file.FileSystemException(at.toString());
        };
        Trees.copy(tmp.resolve("in"), copy, refuses, true);
        assertThat(copy.resolve("lib/tool")).hasContent("tool");
        assertThat(copy.resolve("lib/bin/tool.js")).hasContent("tool");
        assertThat(copy.resolve("lib/back")).as("back to what is being copied").doesNotExist();
        assertThat(copy.resolve("up")).as("the folder that holds it, and the copy").doesNotExist();
        assertThatThrownBy(() -> Trees.copy(tmp.resolve("in"), tmp.resolve("second"), refuses, false)).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("a link to a file stays a link, so a tool in node_modules/.bin finds its own parts")
    void toolsStayLinks() throws Exception {
        file("in/node_modules/vite/bin/vite.js", "require('../dist/cli.js')");
        folder("in/node_modules/.bin");
        try {
            Files.createSymbolicLink(tmp.resolve("in/node_modules/.bin/vite"), Path.of("../vite/bin/vite.js"));
            Files.createSymbolicLink(tmp.resolve("in/nowhere"), Path.of("not/there"));
            // told of before the folder they lead to is, one of them by way of the other
            Files.createSymbolicLink(tmp.resolve("in/aa"), Path.of("ab"));
            Files.createSymbolicLink(tmp.resolve("in/ab"), Path.of("node_modules"));
        } catch (IOException notAllowed) {
            org.junit.jupiter.api.Assumptions.abort("no symbolic links for this account: " + notAllowed);
        }
        Trees.copy(tmp.resolve("in"), tmp.resolve("copy"));
        Path tool = tmp.resolve("copy/node_modules/.bin/vite");
        assertThat(Files.readSymbolicLink(tool)).isEqualTo(Path.of("../vite/bin/vite.js"));
        assertThat(tool.toRealPath()).isEqualTo(tmp.resolve("copy/node_modules/vite/bin/vite.js").toRealPath());
        assertThat(tmp.resolve("copy/aa/vite/bin/vite.js")).exists();
        assertThat(Files.readSymbolicLink(tmp.resolve("copy/aa"))).isEqualTo(Path.of("ab"));
        assertThat(Files.readSymbolicLink(tmp.resolve("copy/nowhere"))).isEqualTo(Path.of("not/there"));
    }
}
