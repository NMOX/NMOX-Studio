# Mend a sentence in your language

The app, its website and its documents exist in fifteen languages. You can
correct a sentence without building anything.

## In the app

1. **Find it.** The words of the app are in files named
   `Bundle_<language>.properties`, such as `Bundle_fr.properties`. Search the
   repository for a few words of the sentence: on GitHub, press `/` and add
   `path:Bundle_fr`. A name that belongs to the platform underneath, such as
   an entry of the Edit menu, is in the same kind of file under `branding/`.
   Most files there write every letter outside English as a number
   (`\u00e9` for é), so your words find nothing. Search for the name on the
   left of the `=` instead: the same name is in the file of a language that
   you can search, such as `Bundle_id.properties`.
2. **Change what stands after the `=`** and nothing before it. In

   ```
   MSG_Stopped={0} a été arrêté
   ```

   `MSG_Stopped` is the name the program asks for, and `{0}` is where it puts
   a word of its own. Each `{0}`, `{1}` has to stay, in whatever order your
   language wants. Write an apostrophe as ’ (`l’erreur`). The straight one
   means something else in a sentence that holds such a place.
3. **Open a pull request** with one sentence that says what was wrong. The
   checks look for a lost `{0}`, a broken key and the typography of your
   language. They cannot tell good from bad wording; you can.

`&` before a letter marks the key that opens a menu entry. Leave it where it
is, or move it to another letter of the same word.

## In a document

A translated page has its language in its name: `docs/quickstart.fr.md`,
`docs/user-guide.fr.md`. Edit it directly. Commands and the blocks between
three backticks are the same in every language.

## On the website

`ui/src/main/release/website/locales/fr.json`, one line for each sentence.

## How your language is written here

[conventions.md](conventions.md) holds the small rules for each language:
formal or familiar address, quotation marks, spaces before a colon. The names
of the app's own windows are in [glossary.json](glossary.json). If a rule in
there is wrong, say so; it was written down so that somebody could.

## Where a translation is behind

When an English sentence of the app's files or of the website changes and its
translations have not followed yet, its name is in [behind.txt](behind.txt).
That is a good place to begin. A document, and the few sentences that stand in
the code itself, such as the line under a device's name, are not watched.
