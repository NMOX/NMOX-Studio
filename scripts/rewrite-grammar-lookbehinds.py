#!/usr/bin/env python3
"""Rewrite the look-behinds the editor's regex engine cannot compile.

    scripts/rewrite-grammar-lookbehinds.py <grammar-directory>

TextMate grammars are written for Oniguruma, the C library VS Code runs.
The editor runs TM4E over joni, a Java port, and joni compiles a look-behind
only when every alternative at its top level has a fixed length. Recent
Oniguruma takes more, upstream grammars use it, and joni answers "invalid
pattern in look-behind" at the moment the rule is first needed. The platform's
lexer does not catch that. Until 3.5.4 every Elixir file and every Haxe file
threw on its first line, a Svelte file on its first `{#if}`, a PureScript file
on its first `data` declaration, a Haskell file on its first `foreign import`,
and JavaScript or TypeScript read through these grammars (a fenced block in
Markdown, a Vue or Svelte script) on its first `using` declaration. The CSS and
Ruby grammars joined them with VS Code 1.151.1. An Elixir
file opened as an empty tab; a Svelte file lost its colour at the block.

Each rewrite below is the nearest pattern joni compiles. Where the original
looked back over "any whitespace", the rewrite looks back over none to four
characters of it, which is every line a formatter writes. Where the original
looked back over "anything" from a point that is always directly behind the
keyword (Svelte's block modes begin at \\G, the end of the keyword's own
match), the rewrite looks at the keyword. One rule cannot be bounded: Haxe's
fallback return-type hint asks whether `function` appears anywhere earlier on
the line. It is switched off; the method rule's own return-type rule, which
begins with the fixed `(?<=\\))`, is the one that colours a return type.

Idempotent: a grammar already rewritten is left byte-identical. After bumping
one of these grammars run it again; `GrammarRegexesCompileGateTest` compiles
every pattern of every shipped grammar with the editor's own engine and fails,
naming the pattern, while one does not compile.
"""
import json
import os
import sys

WS = "|".join(["%s", "%s\\s", "%s\\s{2}", "%s\\s{3}", "%s\\s{4}"])

# file -> [(the pattern upstream wrote, the pattern joni compiles)]
REWRITES = {
    "elixir.tmLanguage.json": [
        ("(?<=\\|\\>\\s*)([_\\p{Ll}\\p{Lo}][\\p{L}\\p{N}_]*[?!]?)",
         "(?<=" + WS % (("\\|\\>",) * 5) + ")([_\\p{Ll}\\p{Lo}][\\p{L}\\p{N}_]*[?!]?)"),
    ],
    "haxe.tmLanguage.json": [
        ("(?<=\\bfunction\\b.+\\))\\s*(:)", "(?!)"),
    ],
    "purescript.tmLanguage.json": [
        # the first alternative keeps the group, so the constructor stays capture 2
        ("(?<=(\\||=)\\s*)([\\p{Lu}\\p{Lt}][\\p{Ll}_\\p{Lu}\\p{Lt}\\p{Nd}']*)",
         "(?<=([|=])|[|=]\\s|[|=]\\s{2}|[|=]\\s{3}|[|=]\\s{4})([\\p{Lu}\\p{Lt}][\\p{Ll}_\\p{Lu}\\p{Lt}\\p{Nd}']*)"),
    ],
    "svelte.tmLanguage.json": [
        ("(?<=(if|key|then|catch|html|render).*?)\\G", "(?<=if|key|then|catch|html|render)\\G"),
        ("(?<=snippet.*?)\\G", "(?<=snippet)\\G"),
        ("(?<=>\\s*\\()", "(?<=>\\(|>\\s\\()"),
        ("(?<=const.*?)\\G", "(?<=const)\\G"),
        ("(?<=each.*?)\\G", "(?<=each)\\G"),
        ("(?<=await.*?)\\G", "(?<=await)\\G"),
        ("(?<=debug.*?)\\G", "(?<=debug)\\G"),
        ("(?<=(use|transition|in|out|animate):).*$", "(?<=use:|transition:|in:|out:|animate:).*$"),
        ("(?<=(let|class|style):).*$", "(?<=let:|class:|style:).*$"),
    ],
}
# Haskell's FFI name: after a keyword and up to two characters of whitespace,
# or at the start of a line indented by up to eight
FFI_WORDS = ("foreign|import|export|ccall|cplusplus|dotnet|jvm|stdcall|prim|capi|"
             "safe|unsafe|interruptible").split("|")
REWRITES["haskell.tmLanguage.json"] = [
    ("(?<=((^|" + "|".join(FFI_WORDS) + ")\\s*))",
     "(?<=" + "|".join(["^"] + ["^\\s{%d}" % n for n in range(1, 9)]
                       + [w + s for w in FFI_WORDS for s in ("", "\\s", "\\s{2}")]) + ")"),
]
# `await using`: one whitespace character between the words, as it is written
USING = ("^await\\s+using|[^\\._$[:alnum:]]await\\s+using)",
         "^await\\susing|[^\\._$[:alnum:]]await\\susing)")
for name in ("javascript", "javascriptreact", "typescript", "typescriptreact"):
    REWRITES[name + ".tmLanguage.json"] = [USING]


# CSS: "whitespace after the start of the line, or after anything but a colon",
# and "an escape": a backslash and one character, or up to six hex digits
CSS_ESCAPE = " | ".join(["\\\\."] + ["\\\\[0-9a-fA-F]{%d}" % n for n in range(2, 7)])
CSS_SPACE = ("(^|[^\\:])\\s  ", "^\\s | [^\\:]\\s  ")
REWRITES["css.tmLanguage.json"] = [
    CSS_SPACE,
    ("| \\\\(?:[0-9a-fA-F]{1,6}|.)    # Escape sequence\n)", "| " + CSS_ESCAPE + "    # Escape sequence\n)"),
    ("| \\\\(?:[0-9a-fA-F]{1,6}|.)  # Escape sequence\n)\n", "| " + CSS_ESCAPE + "  # Escape sequence\n)\n"),
]
# Ruby: the bar that opens a block's parameters, behind its brace or its `do`
REWRITES["ruby.tmLanguage.json"] = [
    ("(?<={|{\\s+|[^A-Za-z0-9_:@$]do|^do|[^A-Za-z0-9_:@$]do\\s+|^do\\s+)(\\|)",
     "(?<=" + "|".join([w + s for w in ("{", "[^A-Za-z0-9_:@$]do", "^do")
                        for s in ("", "\\s", "\\s{2}", "\\s{3}", "\\s{4}")]) + ")(\\|)"),
]


# What upstream wrote and the engine reads as something else, or what upstream
# got wrong: not look-behinds, and rewritten here so that a bump does not lose it
REWRITES["ruby.tmLanguage.json"] += [
    # `if line =~ /x/`: the rule took the operator without naming it, and one
    # character behind it, so `if name ="a b"` swallowed the opening quote
    ("(?<!\\.)\\b(case|if|elsif|unless|until|while)\\b\\s*(\\()*?\\s*([_a-z][A-Za-z0-9_]*)\\s*=[^=>]",
     "(?<!\\.)\\b(case|if|elsif|unless|until|while)\\b\\s*(\\()*?\\s*([_a-z][A-Za-z0-9_]*)\\s*(?==[^=>])"),
]
# joni reads the letters of \u200B and of \N one by one
REWRITES["csharp.tmLanguage.json"] = [("\\u200B", "\\x{200B}")]
# A group that calls itself took the space before a nested bracket in two ways:
# as a character of its own, and as the start of the call. Each open bracket
# that was never closed doubled the time, and two dozen of them on a line held
# the editor for half a minute. Now a run of whitespace goes to the call when a
# bracket follows it and to the group when none does, and never both. What is
# matched is the same.
REWRITES["csharp.tmLanguage.json"] += [
    ("(?<tuple>\\s*\\((?:[^" + inside + "]|\\g<tuple>)" + many + "\\))",
     "(?<tuple>\\s*\\((?:[^" + inside + "\\s]|(?>\\s+)(?!\\()|\\g<tuple>)" + many + "\\))")
    for inside, many in (("\\(\\)", "+"), ("()", "+"), ("()", "*"))
] + [
    ("(?<type_args>\\s*<(?:[^<>]|\\g<type_args>)+>\\s*)",
     "(?<type_args>\\s*<(?:[^<>\\s]|(?>\\s+)(?!<)|\\g<type_args>(?!\\s))+>\\s*)"),
    ("(?<type_args><(?:[^<>]|\\g<type_args>)*>\\s*)",
     "(?<type_args><(?:[^<>]|\\g<type_args>(?!\\s))*>\\s*)"),
    ("(?<type_params>\\s*<([^<>]|\\g<type_params>)+>\\s*)",
     "(?<type_params>\\s*<([^<>\\s]|(?>\\s+)(?!<)|\\g<type_params>(?!\\s))+>\\s*)"),
]
# The same in a lambda's capture list: a round that found no nested bracket
# was followed by an empty one, which looked for it again
REWRITES["cpp.tmLanguage.json"] = [
    ("(?:[^\\[\\]]*+\\g<3>?)++", "(?:[^\\[\\]]++|\\g<3>)*+"),
]
# What may stand behind a type, `*` and `[]` and the commas inside, took the
# space between two of them as the end of the one or as the beginning of the
# other. Fourteen `[] ` behind a name took a second, and each one more doubled
# it. The space now belongs to the next one when there is a next one.
REWRITES["csharp.tmLanguage.json"] += [
    ("(?:\\s*\\*\\s*)*", "(?:\\s*\\*(?:\\s*\\*)*\\s*)?"),
    ("(?:\\s*,\\s*)*", "(?:\\s*,(?:\\s*,)*\\s*)?"),
] + [
    ("\\]\n" + inner + "\\s*\n" + inner + "(?:\\?)? # arrays can be nullable reference types\n" + inner + "\\s*\n",
     "\\]\n" + inner + "(?:\\s*\\?)? # arrays can be nullable reference types\n" + inner + "(?:(?!\\s*\\[(?:\\s*,(?:\\s*,)*\\s*)?\\])\\s*)?\n")
    for inner in (" " * 6, " " * 8)
]
# The same between a name, what stands in `<>` behind it, and the next point
REWRITES["csharp.tmLanguage.json"] += [
    ("(?:\\s*\\.\\s*\\g<name_and_type_args>)*", "(?:\\.\\s*\\g<name_and_type_args>)*"),
] + [
    ("\\g<identifier>\\s*\n" + inner + "(?<type_args>",
     "\\g<identifier>(?:\\s*+(?=<)|\\s*(?!\\s*<))\n" + inner + "(?<type_args>")
    for inner in (" " * 6, " " * 8, " " * 10)
]
# Behind a `*` or `&` there is always the end of a word, and this asked for it
# in six ways that take no character
REWRITES["cpp.tmLanguage.json"] += [
    ("|(?:\\s++)|(?<=\\W)|(?=\\W)|^|(?:\\n?$)|\\A|\\Z)))*(?:&|\\*)", "|(?:\\s++)|(?<=\\W))))*(?:&|\\*)"),
]
# A number of forty digits without a point held the editor for good: each
# digit could go on with the run before it or begin one of its own
REWRITES["vlang.tmLanguage.json"] = [("([0-9]+(_?))+(\\.)", "([0-9](_?))+(\\.)")]
# An escape with hexadecimal digits: its first digit was also any character,
# and its last ones were also the next characters of the name
REWRITES["less.tmLanguage.json"] = [
    ("(?:\\N|[[:^xdigit:]]|[[:xdigit:]]{1,6}[\\s\\R])",
     "(?:[[:^xdigit:]]|[[:xdigit:]](?:(?>[[:xdigit:]]{0,5})[\\s\\R])??)"),
]
for name in ("css.tmLanguage.json", "scss.tmLanguage.json"):
    REWRITES.setdefault(name, []).append(
        ("\\\\(?:[0-9a-fA-F]{1,6}|.)", "\\\\(?:(?>[0-9a-fA-F]{1,6})|[^0-9a-fA-F\\n])"))
REWRITES["purescript.tmLanguage.json"].append(("(?:\\s*(?:\\s+)\\s*(?:", "(?:\\s+(?:"))
# Where a pattern does not look at the case, the engine also takes the two
# letters ff for one, the ligature, in a class that holds every character
# above DEL: each pair of f could be read two ways, and a name of f's in a
# parameter took seconds. Only the class is compared exactly, with both cases
# written out
HIGH = r"\x{7f}-\x{10ffff}"
REWRITES["php.tmLanguage.json"] = [
    (old % HIGH, "(?-i:%s)" % (new % HIGH)) for old, new in (
        (r"[a-z0-9_%s\\]", r"[A-Za-z0-9_%s\\]"),
        (r"[a-z0-9_%s]", r"[A-Za-z0-9_%s]"),
        (r"[a-z_%s]", r"[A-Za-z_%s]"),
        (r"[\\a-z_%s]", r"[\\A-Za-z_%s]"),
        (r"[$a-z0-9_%s\\]", r"[$A-Za-z0-9_%s\\]"),
        (r"[a-z0-9_%s\\\s\|&()]", r"[A-Za-z0-9_%s\\\s\|&()]"),
        (r"[a-z0-9_%s\\(]", r"[A-Za-z0-9_%s\\(]"),
        (r"[a-zA-Z_%s]", r"[A-Za-z_%s]"),
        (r"[a-zA-Z0-9_%s]", r"[A-Za-z0-9_%s]"),
        (r"[[a-z0-9_%s,. \t?!-][^\x{00}-\x{7f}]]", r"[[A-Za-z0-9_%s,. \t?!-][^\x{00}-\x{7f}]]"),
    )]
# a heredoc in a language that has no grammar here is a string
NO_GRAMMAR = {"ruby.tmLanguage.json": [('"contentName": "%s"' % scope, '"contentName": "string.unquoted.heredoc.ruby"')
                                       for scope in ("source.sql", "text.haml", "text.slim")]}


def in_json(pattern):
    """The pattern as it stands inside a JSON string."""
    return json.dumps(pattern, ensure_ascii=False)[1:-1]


def main(directory):
    changed = 0
    for name in sorted(REWRITES):
        path = os.path.join(directory, name)
        with open(path, encoding="utf-8", newline="") as f:
            text = f.read()
        before = text
        for old, new in REWRITES[name]:
            old_text, new_text = in_json(old), in_json(new)
            if old_text in text:
                text = text.replace(old_text, new_text)
            elif new_text not in text:
                sys.exit("%s: neither the pattern upstream wrote nor its rewrite is here: %s\n"
                         "The grammar changed; decide the rewrite again and update this table." % (name, old))
        for old, new in NO_GRAMMAR.get(name, []):
            text = text.replace(old, new)
        if text != before:
            json.loads(text)  # what is written is a grammar, or nothing is written
            with open(path, "w", encoding="utf-8", newline="") as f:
                f.write(text)
            changed += 1
            print("%s: rewritten" % name)
    if not changed:
        print("every look-behind in the table is already rewritten")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
