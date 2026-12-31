package org.nmox.studio.rack.projectstudio;

import java.util.Locale;
import java.util.Set;
import org.openide.util.NbBundle.Messages;

/**
 * The name a Go starter gives its module, and which project names give one
 * that Go cannot build (ledger 161). The module's name is the project's
 * letters and digits, and so is the program's.
 */
@Messages({
    "# {0} - the project's name as typed",
    "GoModule_taken=Go has something of its own called {0}, so a Go project with that name does not build. Give it another name.",
    "GoModule_empty=A Go project needs a letter from a to z or a digit in its name."
})
final class GoModule {

    /**
     * Words of Go's own, and the packages of its library that have a name of
     * one word. Each was tried on the starter with go 1.27.5: none builds,
     * but {@code main}, whose test does not. {@code go list std | grep -v /}
     * prints the packages; one that a later Go adds is not refused until it
     * is written here.
     */
    private static final Set<String> TAKEN = Set.of(
            "go", "toolchain", "cmd", "std", "all", "tool", "work", "main",
            "bufio", "bytes", "cmp", "context", "crypto", "embed", "encoding", "errors", "expvar", "flag", "fmt",
            "hash", "html", "image", "io", "iter", "log", "maps", "math", "mime", "net", "os", "path", "plugin",
            "reflect", "regexp", "runtime", "slices", "sort", "strconv", "strings", "structs", "sync", "syscall",
            "testing", "time", "unicode", "unique", "unsafe", "uuid", "weak");

    private GoModule() {
    }

    /** my-app -> myapp, a Go module's name and so its program's. */
    static String of(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /**
     * Why this starter cannot have this name, in the reader's language, or
     * null when it can.
     *
     * @param template what is to be made; anything but the Go starter may have any name
     */
    static String refusal(Object template, String name) {
        if (template != ProjectTemplates.GO_SERVICE) {
            return null;
        }
        String module = of(name);
        return module.isEmpty() ? Bundle.GoModule_empty() : TAKEN.contains(module) ? Bundle.GoModule_taken(name) : null;
    }
}
