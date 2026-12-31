package org.nmox.studio.editor.completion;

import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import org.netbeans.spi.editor.completion.CompletionProvider;
import org.netbeans.spi.editor.completion.CompletionResultSet;
import org.netbeans.spi.editor.completion.CompletionTask;
import org.netbeans.spi.editor.completion.support.AsyncCompletionQuery;
import org.netbeans.spi.editor.completion.support.AsyncCompletionTask;

/**
 * Code completion for JS/TS without a type checker: keywords, a table of
 * browser globals with their methods (console, document, Array, …),
 * insertable snippets, and — the part that makes it feel alive — every
 * identifier already present near the caret, harvested through the real
 * lexer so strings and comments contribute nothing. After a dot the query
 * switches to member mode and offers the dotted object's known methods.
 *
 * Registered via {@code @MimeRegistration} for both mimes; the platform
 * instantiates it lazily and {@link AsyncCompletionTask} runs each query
 * off the EDT. The context classifier and matchers are static and pure so
 * the rules stay unit-testable without an editor.
 */
@org.netbeans.api.editor.mimelookup.MimeRegistrations({
    @org.netbeans.api.editor.mimelookup.MimeRegistration(mimeType = "text/javascript", service = CompletionProvider.class, position = 520),
    @org.netbeans.api.editor.mimelookup.MimeRegistration(mimeType = "text/typescript", service = CompletionProvider.class, position = 520)
})
public class JavaScriptCompletionProvider implements CompletionProvider {

    private static final Logger LOG = Logger.getLogger(JavaScriptCompletionProvider.class.getName());

    /** Identifier-harvest window (chars, centered on the caret): bounds the
     *  per-query re-lex so a huge file costs O(window), not O(file). */
    static final int SCAN_WINDOW_CHARS = 200_000;

    private static final Map<String, List<JavaScriptMethod>> GLOBAL_OBJECTS = new HashMap<>();
    private static final Set<String> KEYWORDS = new HashSet<>();
    private static final List<JavaScriptSnippet> SNIPPETS = new ArrayList<>();
    
    static {
        // JavaScript keywords
        KEYWORDS.addAll(Arrays.asList(
            "async", "await", "break", "case", "catch", "class", "const", "continue",
            "debugger", "default", "delete", "do", "else", "export", "extends", "false",
            "finally", "for", "function", "if", "import", "in", "instanceof", "let",
            "new", "null", "of", "return", "static", "super", "switch", "this", "throw",
            "true", "try", "typeof", "undefined", "var", "void", "while", "with", "yield"
        ));
        
        // Global objects and their methods
        initializeGlobalObjects();
        
        // Common code snippets
        initializeSnippets();
    }
    
    private static void initializeGlobalObjects() {
        // Console methods
        GLOBAL_OBJECTS.put("console", Arrays.asList(
            new JavaScriptMethod("log", "(...data: any[]): void", "Outputs a message to the console"),
            new JavaScriptMethod("error", "(...data: any[]): void", "Outputs an error message"),
            new JavaScriptMethod("warn", "(...data: any[]): void", "Outputs a warning message"),
            new JavaScriptMethod("info", "(...data: any[]): void", "Outputs an informational message"),
            new JavaScriptMethod("debug", "(...data: any[]): void", "Outputs a debug message"),
            new JavaScriptMethod("table", "(tabularData: any): void", "Displays tabular data as a table"),
            new JavaScriptMethod("time", "(label?: string): void", "Starts a timer"),
            new JavaScriptMethod("timeEnd", "(label?: string): void", "Stops a timer"),
            new JavaScriptMethod("clear", "(): void", "Clears the console"),
            new JavaScriptMethod("group", "(label?: string): void", "Creates a new inline group"),
            new JavaScriptMethod("groupEnd", "(): void", "Exits the current inline group")
        ));
        
        // Document methods
        GLOBAL_OBJECTS.put("document", Arrays.asList(
            new JavaScriptMethod("getElementById", "(id: string): HTMLElement | null", "Returns element with specified ID"),
            new JavaScriptMethod("getElementsByClassName", "(className: string): HTMLCollection", "Returns elements with specified class"),
            new JavaScriptMethod("getElementsByTagName", "(tagName: string): HTMLCollection", "Returns elements with specified tag"),
            new JavaScriptMethod("querySelector", "(selector: string): Element | null", "Returns first element matching selector"),
            new JavaScriptMethod("querySelectorAll", "(selector: string): NodeList", "Returns all elements matching selector"),
            new JavaScriptMethod("createElement", "(tagName: string): HTMLElement", "Creates a new element"),
            new JavaScriptMethod("createTextNode", "(text: string): Text", "Creates a new text node"),
            new JavaScriptMethod("addEventListener", "(type: string, listener: Function): void", "Adds event listener"),
            new JavaScriptMethod("removeEventListener", "(type: string, listener: Function): void", "Removes event listener"),
            new JavaScriptMethod("write", "(text: string): void", "Writes HTML to document"),
            new JavaScriptMethod("writeln", "(text: string): void", "Writes HTML with newline"),
            new JavaScriptMethod("startViewTransition", "(update?: () => void | Promise<void>): ViewTransition", "Animates the DOM change inside a view transition (futures-2031: everyday navigation polish)")
        ));
        
        // Array methods
        GLOBAL_OBJECTS.put("Array", Arrays.asList(
            new JavaScriptMethod("push", "(...items: T[]): number", "Adds elements to end of array"),
            new JavaScriptMethod("pop", "(): T | undefined", "Removes and returns last element"),
            new JavaScriptMethod("shift", "(): T | undefined", "Removes and returns first element"),
            new JavaScriptMethod("unshift", "(...items: T[]): number", "Adds elements to beginning"),
            new JavaScriptMethod("slice", "(start?: number, end?: number): T[]", "Returns shallow copy of portion"),
            new JavaScriptMethod("splice", "(start: number, deleteCount?: number): T[]", "Changes array contents"),
            new JavaScriptMethod("indexOf", "(searchElement: T): number", "Returns first index of element"),
            new JavaScriptMethod("includes", "(searchElement: T): boolean", "Checks if array includes element"),
            new JavaScriptMethod("find", "(predicate: Function): T | undefined", "Returns first matching element"),
            new JavaScriptMethod("filter", "(predicate: Function): T[]", "Returns filtered array"),
            new JavaScriptMethod("map", "(callbackfn: Function): U[]", "Returns mapped array"),
            new JavaScriptMethod("reduce", "(callbackfn: Function, initialValue?: T): T", "Reduces array to single value"),
            new JavaScriptMethod("forEach", "(callbackfn: Function): void", "Executes function for each element"),
            new JavaScriptMethod("sort", "(compareFn?: Function): T[]", "Sorts array in place"),
            new JavaScriptMethod("reverse", "(): T[]", "Reverses array in place"),
            new JavaScriptMethod("join", "(separator?: string): string", "Joins array elements into string")
        ));
        
        // String methods
        GLOBAL_OBJECTS.put("String", Arrays.asList(
            new JavaScriptMethod("charAt", "(index: number): string", "Returns character at index"),
            new JavaScriptMethod("charCodeAt", "(index: number): number", "Returns Unicode of character"),
            new JavaScriptMethod("concat", "(...strings: string[]): string", "Concatenates strings"),
            new JavaScriptMethod("indexOf", "(searchString: string): number", "Returns index of substring"),
            new JavaScriptMethod("lastIndexOf", "(searchString: string): number", "Returns last index of substring"),
            new JavaScriptMethod("slice", "(start: number, end?: number): string", "Extracts part of string"),
            new JavaScriptMethod("substring", "(start: number, end?: number): string", "Returns substring"),
            new JavaScriptMethod("toLowerCase", "(): string", "Returns lowercase string"),
            new JavaScriptMethod("toUpperCase", "(): string", "Returns uppercase string"),
            new JavaScriptMethod("trim", "(): string", "Removes whitespace from ends"),
            new JavaScriptMethod("split", "(separator: string): string[]", "Splits string into array"),
            new JavaScriptMethod("replace", "(searchValue: string, replaceValue: string): string", "Replaces text"),
            new JavaScriptMethod("match", "(regexp: RegExp): RegExpMatchArray | null", "Matches against regex"),
            new JavaScriptMethod("includes", "(searchString: string): boolean", "Checks if string contains substring"),
            new JavaScriptMethod("startsWith", "(searchString: string): boolean", "Checks if string starts with"),
            new JavaScriptMethod("endsWith", "(searchString: string): boolean", "Checks if string ends with"),
            new JavaScriptMethod("repeat", "(count: number): string", "Repeats string"),
            new JavaScriptMethod("padStart", "(targetLength: number, padString?: string): string", "Pads string start"),
            new JavaScriptMethod("padEnd", "(targetLength: number, padString?: string): string", "Pads string end")
        ));
        
        // Object methods
        GLOBAL_OBJECTS.put("Object", Arrays.asList(
            new JavaScriptMethod("keys", "(obj: any): string[]", "Returns array of object's keys"),
            new JavaScriptMethod("values", "(obj: any): any[]", "Returns array of object's values"),
            new JavaScriptMethod("entries", "(obj: any): [string, any][]", "Returns array of key-value pairs"),
            new JavaScriptMethod("assign", "(target: any, ...sources: any[]): any", "Copies properties to target"),
            new JavaScriptMethod("create", "(proto: object | null): any", "Creates new object with prototype"),
            new JavaScriptMethod("freeze", "(obj: T): T", "Freezes an object"),
            new JavaScriptMethod("seal", "(obj: T): T", "Seals an object"),
            new JavaScriptMethod("defineProperty", "(obj: any, prop: string, descriptor: PropertyDescriptor): any", "Defines property"),
            new JavaScriptMethod("getOwnPropertyNames", "(obj: any): string[]", "Returns all property names"),
            new JavaScriptMethod("hasOwnProperty", "(prop: string): boolean", "Checks for property")
        ));
        
        // Math methods
        GLOBAL_OBJECTS.put("Math", Arrays.asList(
            new JavaScriptMethod("abs", "(x: number): number", "Returns absolute value"),
            new JavaScriptMethod("ceil", "(x: number): number", "Rounds up to nearest integer"),
            new JavaScriptMethod("floor", "(x: number): number", "Rounds down to nearest integer"),
            new JavaScriptMethod("round", "(x: number): number", "Rounds to nearest integer"),
            new JavaScriptMethod("max", "(...values: number[]): number", "Returns largest number"),
            new JavaScriptMethod("min", "(...values: number[]): number", "Returns smallest number"),
            new JavaScriptMethod("pow", "(x: number, y: number): number", "Returns x to power of y"),
            new JavaScriptMethod("sqrt", "(x: number): number", "Returns square root"),
            new JavaScriptMethod("random", "(): number", "Returns random number 0-1"),
            new JavaScriptMethod("sin", "(x: number): number", "Returns sine"),
            new JavaScriptMethod("cos", "(x: number): number", "Returns cosine"),
            new JavaScriptMethod("tan", "(x: number): number", "Returns tangent")
        ));
        
        // JSON methods
        GLOBAL_OBJECTS.put("JSON", Arrays.asList(
            new JavaScriptMethod("parse", "(text: string): any", "Parses JSON string"),
            new JavaScriptMethod("stringify", "(value: any, replacer?: Function, space?: string | number): string", "Converts to JSON string")
        ));

        // The futures-2031 vocabulary (docs/engineering/futures-2031.md):
        // the platform APIs a 2031 web developer types daily, offered the
        // day they matter. Temporal replaces Date; WebGPU and the
        // built-in AI task APIs ride navigator; all real shipped/Stage-3
        // surface, none invented.
        GLOBAL_OBJECTS.put("Temporal", Arrays.asList(
            new JavaScriptMethod("Now", ".instant() / .plainDateISO() / .zonedDateTimeISO(): current moment", "The current time, explicit about zone and calendar"),
            new JavaScriptMethod("PlainDate", ".from('2031-08-29'): Temporal.PlainDate", "A calendar date with no time or zone"),
            new JavaScriptMethod("PlainTime", ".from('09:30'): Temporal.PlainTime", "A wall-clock time with no date or zone"),
            new JavaScriptMethod("PlainDateTime", ".from(...): Temporal.PlainDateTime", "Date and time, still zone-free"),
            new JavaScriptMethod("ZonedDateTime", ".from(...): Temporal.ZonedDateTime", "An exact moment in a named time zone"),
            new JavaScriptMethod("Instant", ".from(...) / .fromEpochMilliseconds(n)", "An exact moment on the timeline"),
            new JavaScriptMethod("Duration", ".from({ hours: 2 }): Temporal.Duration", "A length of time, arithmetic-safe"),
            new JavaScriptMethod("PlainYearMonth", ".from('2031-08'): Temporal.PlainYearMonth", "A month in a year"),
            new JavaScriptMethod("PlainMonthDay", ".from('08-29'): Temporal.PlainMonthDay", "A recurring calendar day")
        ));
        // the built-in AI task APIs (Chrome's shipped task-API family) —
        // capital-letter globals ride GLOBAL_OBJECTS, not the lowercase
        // keyword table (measured failing-first: the keyword matcher
        // never offered them)
        GLOBAL_OBJECTS.put("LanguageModel", Arrays.asList(
            new JavaScriptMethod("create", "(options?): Promise<LanguageModelSession>", "Starts an on-device language-model session"),
            new JavaScriptMethod("availability", "(options?): Promise<'unavailable'|'downloadable'|'downloading'|'available'>", "Whether the on-device model is ready"),
            new JavaScriptMethod("params", "(): Promise<LanguageModelParams | null>", "The model's parameter ranges")
        ));
        GLOBAL_OBJECTS.put("Summarizer", Arrays.asList(
            new JavaScriptMethod("create", "(options?): Promise<Summarizer>", "Creates an on-device summarizer"),
            new JavaScriptMethod("availability", "(options?): Promise<string>", "Whether summarization is ready on this device")
        ));
        GLOBAL_OBJECTS.put("Translator", Arrays.asList(
            new JavaScriptMethod("create", "({ sourceLanguage, targetLanguage }): Promise<Translator>", "Creates an on-device translator"),
            new JavaScriptMethod("availability", "(options): Promise<string>", "Whether this language pair is ready")
        ));
        GLOBAL_OBJECTS.put("navigator", Arrays.asList(
            new JavaScriptMethod("gpu", ".requestAdapter(): Promise<GPUAdapter | null>", "WebGPU — the GPU compute and render API"),
            new JavaScriptMethod("clipboard", ".readText() / .writeText(text)", "Async clipboard access"),
            new JavaScriptMethod("serviceWorker", ".register(url): Promise<ServiceWorkerRegistration>", "Service worker registration"),
            new JavaScriptMethod("storage", ".persist() / .estimate()", "Storage quota and persistence"),
            new JavaScriptMethod("locks", ".request(name, callback)", "Cross-tab async locks"),
            new JavaScriptMethod("wakeLock", ".request('screen')", "Keeps the screen awake"),
            new JavaScriptMethod("share", "(data: ShareData): Promise<void>", "The native share sheet"),
            new JavaScriptMethod("userActivation", ".isActive / .hasBeenActive", "Whether a user gesture is live"),
            new JavaScriptMethod("languages", ": readonly string[]", "The user's preferred languages")
        ));
    }
    
    private static void initializeSnippets() {
        SNIPPETS.add(new JavaScriptSnippet("func", "function ${1:name}(${2:params}) {\n    ${3}\n}", "Function declaration"));
        SNIPPETS.add(new JavaScriptSnippet("arrow", "(${1:params}) => {\n    ${2}\n}", "Arrow function"));
        SNIPPETS.add(new JavaScriptSnippet("class", "class ${1:Name} {\n    constructor(${2:params}) {\n        ${3}\n    }\n}", "Class declaration"));
        SNIPPETS.add(new JavaScriptSnippet("for", "for (let ${1:i} = 0; ${1:i} < ${2:array}.length; ${1:i}++) {\n    ${3}\n}", "For loop"));
        SNIPPETS.add(new JavaScriptSnippet("forin", "for (const ${1:key} in ${2:object}) {\n    ${3}\n}", "For-in loop"));
        SNIPPETS.add(new JavaScriptSnippet("forof", "for (const ${1:item} of ${2:array}) {\n    ${3}\n}", "For-of loop"));
        SNIPPETS.add(new JavaScriptSnippet("if", "if (${1:condition}) {\n    ${2}\n}", "If statement"));
        SNIPPETS.add(new JavaScriptSnippet("ife", "if (${1:condition}) {\n    ${2}\n} else {\n    ${3}\n}", "If-else statement"));
        SNIPPETS.add(new JavaScriptSnippet("try", "try {\n    ${1}\n} catch (${2:error}) {\n    ${3}\n}", "Try-catch block"));
        SNIPPETS.add(new JavaScriptSnippet("promise", "new Promise((resolve, reject) => {\n    ${1}\n})", "Promise"));
        SNIPPETS.add(new JavaScriptSnippet("async", "async function ${1:name}(${2:params}) {\n    ${3}\n}", "Async function"));
        SNIPPETS.add(new JavaScriptSnippet("signal", "const ${1:value} = signal(${2:initial});", "Angular signal"));
        SNIPPETS.add(new JavaScriptSnippet("computed", "const ${1:value} = computed(() => ${2});", "Angular computed"));
        SNIPPETS.add(new JavaScriptSnippet("inject", "private readonly ${1:dep} = inject(${2:Type});", "Angular inject"));
        SNIPPETS.add(new JavaScriptSnippet("bootstrap", "bootstrapApplication(${1:App}, ${2:appConfig});", "Angular bootstrap"));
        SNIPPETS.add(new JavaScriptSnippet("viewtransition", "document.startViewTransition(() => {\n    ${1:updateTheDom();}\n});", "View transition (animated DOM change)"));
        SNIPPETS.add(new JavaScriptSnippet("temporal", "const ${1:today} = Temporal.Now.plainDateISO();", "Temporal current date"));
        SNIPPETS.add(new JavaScriptSnippet("importjson", "import ${1:data} from '${2:./data.json}' with { type: 'json' };", "Import attribute (JSON module)"));
        SNIPPETS.add(new JavaScriptSnippet("gpu", "const ${1:adapter} = await navigator.gpu.requestAdapter();\nconst ${2:device} = await ${1:adapter}.requestDevice();", "WebGPU device setup"));
        SNIPPETS.add(new JavaScriptSnippet("llm", "const ${1:session} = await LanguageModel.create();\nconst ${2:reply} = await ${1:session}.prompt(${3:text});", "Built-in AI language model session"));
        SNIPPETS.add(new JavaScriptSnippet("fetch", "fetch('${1:url}')\n    .then(response => response.json())\n    .then(data => {\n        ${2}\n    })\n    .catch(error => console.error(error));", "Fetch API"));
    }
    
    @Override
    public CompletionTask createTask(int queryType, JTextComponent component) {
        // COMPLETION (1) or COMPLETION_ALL (9): a second Ctrl+Space while the
        // popup shows re-queries as ALL, and an equality gate dropped every
        // NMOX item on that press (the v2.58.1 walk find, all 11 providers)
        if ((queryType & CompletionProvider.COMPLETION_QUERY_TYPE) == 0) {
            return null;
        }
        return new AsyncCompletionTask(new JavaScriptCompletionQuery(), component);
    }
    
    @Override
    public int getAutoQueryTypes(JTextComponent component, String typedText) {
        if (typedText.length() == 1) {
            char ch = typedText.charAt(0);
            if (ch == '.' || Character.isLetter(ch)) {
                return CompletionProvider.COMPLETION_QUERY_TYPE;
            }
        }
        return 0;
    }
    
    // package-private (not private) so tests can drive query() directly
    static class JavaScriptCompletionQuery extends AsyncCompletionQuery {
        
        @Override
        protected void query(CompletionResultSet resultSet, Document doc, int caretOffset) {
            try {
                JavaScriptContext context = analyzeContext(doc, caretOffset);
                
                if (context.isDotAccess && context.objectName != null) {
                    // Object member access
                    addObjectMemberCompletions(resultSet, context, caretOffset);
                } else {
                    // General completions
                    addKeywordCompletions(resultSet, context, caretOffset);
                    addGlobalObjectCompletions(resultSet, context, caretOffset);
                    addSnippetCompletions(resultSet, context, caretOffset);
                    addDocumentIdentifiers(resultSet, doc, context, caretOffset);
                }
            } catch (BadLocationException ex) {
                // the document moved under the async query — routine, no items
                LOG.log(Level.FINE, "completion query raced the document: {0}", ex.getMessage());
            } finally {
                resultSet.finish();
            }
        }
        
        private JavaScriptContext analyzeContext(Document doc, int offset) throws BadLocationException {
            // Get text before cursor
            int lineStart = Math.max(0, offset - 100);
            return JavaScriptCompletionProvider.analyzeContext(doc.getText(lineStart, offset - lineStart));
        }

        private void addObjectMemberCompletions(CompletionResultSet resultSet, JavaScriptContext context, int caretOffset) {
            for (JavaScriptMethod method : matchingMethods(context.objectName, context.prefix)) {
                resultSet.addItem(new JavaScriptMethodCompletionItem(
                        method, caretOffset - context.prefix.length(), context.prefix.length()));
            }
        }
        
        /**
         * Every identifier already in the document is a completion
         * candidate - the poor man's symbol table, via the real lexer so
         * strings and comments contribute nothing.
         */
        private void addDocumentIdentifiers(CompletionResultSet resultSet, Document doc,
                JavaScriptContext context, int caretOffset) throws BadLocationException {
            String prefix = context.prefix;
            // Bound the re-lex to a window around the caret: this runs on
            // EVERY completion query, and lexing a whole 1 MB file per
            // keystroke is the O(file) cost path ledger 55 L4 named. Nearby
            // identifiers are the relevant ones anyway; a window edge can at
            // worst split one token and yield a fragment, which prefix
            // matching filters like any other non-match.
            int windowStart = Math.max(0, caretOffset - SCAN_WINDOW_CHARS / 2);
            int windowEnd = Math.min(doc.getLength(), caretOffset + SCAN_WINDOW_CHARS / 2);
            String source = doc.getText(windowStart, windowEnd - windowStart);
            int caretInWindow = caretOffset - windowStart;
            org.netbeans.api.lexer.Language<org.nmox.studio.editor.javascript.JavaScriptTokenId> language =
                    "text/typescript".equals(doc.getProperty("mimeType"))
                            ? org.nmox.studio.editor.typescript.TypeScriptLanguage.language()
                            : org.nmox.studio.editor.javascript.JavaScriptTokenId.language();
            org.netbeans.api.lexer.TokenSequence<org.nmox.studio.editor.javascript.JavaScriptTokenId> ts =
                    org.netbeans.api.lexer.TokenHierarchy.create(source, language).tokenSequence(language);
            java.util.Set<String> seen = new java.util.TreeSet<>();
            while (ts != null && ts.moveNext()) {
                if (ts.token().id() == org.nmox.studio.editor.javascript.JavaScriptTokenId.IDENTIFIER) {
                    String name = ts.token().text().toString();
                    // skip the fragment being typed right now: any token
                    // the caret touches, not just one it sits at the end of
                    if (ts.offset() <= caretInWindow
                            && caretInWindow <= ts.offset() + name.length()) {
                        continue;
                    }
                    if (name.startsWith("#")) {
                        name = name.substring(1); // the mark is no part of what is typed after it
                    }
                    if (name.length() > 1 && !KEYWORDS.contains(name)
                            && !GLOBAL_OBJECTS.containsKey(name)
                            && name.toLowerCase(java.util.Locale.ROOT).startsWith(prefix.toLowerCase(java.util.Locale.ROOT))) {
                        seen.add(name);
                    }
                }
            }
            for (String name : seen) {
                resultSet.addItem(new JavaScriptObjectCompletionItem(
                        name, caretOffset - prefix.length(), prefix.length()));
            }
        }

        private void addKeywordCompletions(CompletionResultSet resultSet, JavaScriptContext context, int caretOffset) {
            for (String keyword : matchingKeywords(context.prefix)) {
                resultSet.addItem(new JavaScriptKeywordCompletionItem(
                    keyword, caretOffset - context.prefix.length(), context.prefix.length()));
            }
        }

        private void addGlobalObjectCompletions(CompletionResultSet resultSet, JavaScriptContext context, int caretOffset) {
            for (String obj : matchingGlobalObjects(context.prefix)) {
                resultSet.addItem(new JavaScriptObjectCompletionItem(
                    obj, caretOffset - context.prefix.length(), context.prefix.length()));
            }
        }

        private void addSnippetCompletions(CompletionResultSet resultSet, JavaScriptContext context, int caretOffset) {
            for (JavaScriptSnippet snippet : matchingSnippets(context.prefix)) {
                resultSet.addItem(new JavaScriptSnippetCompletionItem(
                    snippet, caretOffset - context.prefix.length(), context.prefix.length()));
            }
        }
    }

    /**
     * Where the caret sits, derived from the (up-to-100-char) text before
     * it: a member access after a dot, or a bare word being typed.
     * Package-visible and pure so the context rules are testable.
     */
    static JavaScriptContext analyzeContext(String text) {
        JavaScriptContext context = new JavaScriptContext();

        // Check for dot access
        int lastDot = text.lastIndexOf('.');
        if (lastDot >= 0) {
            context.isDotAccess = true;

            // Find object name before dot
            int start = lastDot - 1;
            while (start >= 0 && (Character.isJavaIdentifierPart(text.charAt(start)))) {
                start--;
            }

            if (start < lastDot - 1) {
                context.objectName = text.substring(start + 1, lastDot);
                context.prefix = text.substring(lastDot + 1);
            }
        } else {
            // Find current word being typed
            int start = text.length() - 1;
            while (start >= 0 && Character.isJavaIdentifierPart(text.charAt(start))) {
                start--;
            }
            context.prefix = text.substring(start + 1);
        }

        return context;
    }

    /** Keywords whose text starts with the prefix (case-insensitive), sorted. */
    static List<String> matchingKeywords(String prefix) {
        String p = prefix.toLowerCase(java.util.Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String keyword : KEYWORDS) {
            if (keyword.startsWith(p)) {
                out.add(keyword);
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** Global object names whose text starts with the prefix (case-insensitive), sorted. */
    static List<String> matchingGlobalObjects(String prefix) {
        String p = prefix.toLowerCase(java.util.Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String obj : GLOBAL_OBJECTS.keySet()) {
            if (obj.toLowerCase(java.util.Locale.ROOT).startsWith(p)) {
                out.add(obj);
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** Snippets whose trigger starts with the prefix (case-insensitive), in declared order. */
    static List<JavaScriptSnippet> matchingSnippets(String prefix) {
        String p = prefix.toLowerCase(java.util.Locale.ROOT);
        List<JavaScriptSnippet> out = new ArrayList<>();
        for (JavaScriptSnippet snippet : SNIPPETS) {
            if (snippet.trigger.startsWith(p)) {
                out.add(snippet);
            }
        }
        return out;
    }

    /** Methods of a global object whose name starts with the prefix (case-insensitive), in declared order. */
    static List<JavaScriptMethod> matchingMethods(String objectName, String prefix) {
        String p = prefix.toLowerCase(java.util.Locale.ROOT);
        List<JavaScriptMethod> out = new ArrayList<>();
        if (objectName != null && GLOBAL_OBJECTS.containsKey(objectName)) {
            for (JavaScriptMethod method : GLOBAL_OBJECTS.get(objectName)) {
                if (method.name.toLowerCase(java.util.Locale.ROOT).startsWith(p)) {
                    out.add(method);
                }
            }
        }
        return out;
    }
    
    static class JavaScriptContext {
        boolean isDotAccess = false;
        String objectName = null;
        String prefix = "";
    }
    
    static class JavaScriptMethod {
        final String name;
        final String signature;
        final String description;
        
        JavaScriptMethod(String name, String signature, String description) {
            this.name = name;
            this.signature = signature;
            this.description = description;
        }
    }
    
    static class JavaScriptSnippet {
        final String trigger;
        final String code;
        final String description;
        
        JavaScriptSnippet(String trigger, String code, String description) {
            this.trigger = trigger;
            this.code = code;
            this.description = description;
        }
    }
}