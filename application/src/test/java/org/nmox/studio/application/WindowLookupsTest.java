package org.nmox.studio.application;

import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What {@link WindowLookups} reads, and that what it cannot read is counted: each shape is a compiled class here. */
class WindowLookupsTest {

    static Object findTopComponent(String id) {
        return id;
    }

    /** Directly, and through one and two methods, one of them with an argument behind the id. */
    static class Read {
        static final String KEPT = "kept";

        void direct() {
            findTopComponent("direct");
        }

        void passed() {
            Runnable later = () -> open(KEPT);
            outer(2L, "twice", 1);
        }

        void outer(long before, String id, int after) {
            open(id);
        }

        static void open(String id) {
            findTopComponent(id);
        }
    }

    static class Chosen {
        void one(boolean first) {
            findTopComponent(first ? "left" : "right");
        }
    }

    static class Listener {
        Runnable link(String id) {
            return () -> findTopComponent(id);
        }

        void use() {
            link("listened");
        }
    }

    static class Reference {
        Function<String, Object> windows = WindowLookupsTest::findTopComponent;
    }

    static class Changed {
        void use() {
            open("changed");
        }

        void open(String id) {
            id = id + "x";
            findTopComponent(id);
        }
    }

    static class Uncalled {
        void open(String id) {
            findTopComponent(id);
        }
    }

    /** Called with a constant, and handed on as well: what the reference is called with is not known. */
    static class HandedOn {
        java.util.function.Consumer<String> opener = this::open;

        void use() {
            open("called");
        }

        void open(String id) {
            findTopComponent(id);
        }
    }

    static class HalfRead {
        void use(List<String> table) {
            open("known");
            open(table.get(0));
        }

        void open(String id) {
            findTopComponent(id);
        }
    }

    @Test
    @DisplayName("an id is read where it is a constant, and through the methods that pass it on")
    void read() throws Exception {
        WindowLookups lookups = of(Read.class);
        assertThat(lookups.ids().keySet()).isEqualTo(Set.of("direct", "kept", "twice"));
        assertThat(lookups.unread()).isEmpty();
    }

    @Test
    @DisplayName("a lookup whose id cannot be read is counted, whatever hides it")
    void unread() throws Exception {
        for (Class<?> shape : List.of(Chosen.class, Listener.class, Reference.class, Changed.class, Uncalled.class,
                HandedOn.class)) {
            WindowLookups lookups = of(shape);
            assertThat(lookups.unread()).as(shape.getSimpleName()).hasSize(1);
            assertThat(lookups.unread().get(shape.getSimpleName())).as(shape.getSimpleName()).hasSize(1);
            assertThat(lookups.ids()).as(shape.getSimpleName()).isEmpty();
        }
        WindowLookups half = of(HalfRead.class);
        assertThat(half.ids()).isEqualTo(Map.of("known", Set.of("HalfRead")));
        assertThat(half.unread().get("HalfRead")).hasSize(1);
    }

    private static WindowLookups of(Class<?> shape) throws Exception {
        WindowLookups lookups = new WindowLookups();
        try (InputStream in = shape.getResourceAsStream(shape.getName().replaceFirst(".*\\.", "") + ".class")) {
            lookups.read(ClassFile.of().parse(in.readAllBytes()), shape.getSimpleName());
        }
        lookups.resolve();
        return lookups;
    }
}
