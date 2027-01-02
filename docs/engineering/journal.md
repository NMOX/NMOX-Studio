# The journal

What each release taught, newest first. These notes were written on the day
and are kept as they were written, so a count, a "next" or an "open" in one
of them is true of its date and of nothing later. What is true now is in
three other places: the release in `CLAUDE.md`, what is owed in the tables
of [tech-debt.md](./tech-debt.md), and the method with its failure patterns
in [plan.md](./plan.md).

**After a release**, its lessons go here, at the top, under a heading with
the date and the version. A lesson that repeats an old one also adds its
release to that pattern's line in `plan.md`; a new one gets a line there
only when it has happened twice.

Until 3.23.1 these notes were stacked at the top of `plan.md`, in three
different orders. Sorting them is all that was done to them, and the ones
without a heading were given one, so "the previous addendum follows" may
no longer be true of the entry below it. The four standing sections that sat
in the middle described v1.318.0; the plan replaces them, and they can be
read with `git show v3.23.1:docs/engineering/plan.md`. Only their dated
lessons are here, under 2026-07-13.

## 2027-01-02: v3.24.36

Ledger 201, 193 and half of 195.

1. **The picture showed what no test asked.** A journey about a lesson was
   photographed, and in the corner of the picture stood a notice that told a
   newcomer to install a name npm does not know. Fifteen servers had a launcher
   and no row in the list of what can be installed. A test had held the
   opposite as known: "known, without a name or a hint".
2. **What the protocol offers is not what servers do with it.** The one word for
   this case helps six of fourteen servers. Three more look again only when a
   file is saved, three never, and two had looked by themselves. Written from the specification alone it would
   have shipped as done.
3. **To announce an ability takes one away.** With "I can watch files for you"
   TypeScript 7, which looks by itself on a Mac, stopped looking.
4. **A word of ours on somebody else's stream must never make them wait.** The
   client answers a server on the thread that reads the server. Where a large
   message of ours held the stream, neither side read any more, for good. The
   review found it with 2,000 files, and every test had fewer. And its probes,
   run again on the cure, found that the cure for another point took 2 ms a file:
   asking a Mac for a file's true name lists every folder above it.

## 2027-01-02: v3.24.35

Packages R1 and R2 of the developer-experience plan.

1. **The report had the right place to look and the log was not there.** All
   that the plan asked for was built and its tests were green. Then the journey
   killed the app half a second after an error, and the file did not hold it:
   the platform writes its log some seconds late. Only a real kill shows that.
2. **A listener that waits for the window misses the start.** The first version
   began to listen when the main window was up, and an error at the start is the
   one a person most needs to report.
3. **The plan asked for something that would have cost us every report.** A label
   in the address is a 404 page for anybody who may not set one. One look at the
   other product's documentation, before the line was written.

## 2027-01-02: v3.24.34

Packages J1 and J2 of the developer-experience plan.

0. **The list of sentences was written from a damaged build, and the gate that
   it feeds was green there.** 96 sentences were missing. The review built from
   a fresh clone and was red at once. Behind it stood a fault of our own: since
   September a second build without `clean`, which is what our page tells people
   to do, took the sentences of `@Messages` out of a bundle again. A generated
   list is written from a clean build, and says so when it is not.

1. **Nobody had followed our own instructions from outside.** The rack guide's
   command stops in `core` in a fresh clone, and the form for a pull request
   asked for an entry that three gates refuse. Both were right for somebody who
   already has a built tree and knows the gates, which is everybody who had
   read them. A page for a stranger is tested in a clone that was made for it.
2. **A lane that skips tests has to say which.** The documents lane stopped at
   `test`, and two tests that read documents run after `package`. Its comment
   said that it ran "the docs gates". Nothing was wrong until somebody from
   outside sent a page.
3. **A gate that asks for fourteen translations asks a stranger to leave.** So
   the list of changed English wants one line, which its message prints, and not
   the work.

## 2027-01-02: v3.24.33

Packages E2, E3 and E4 of the developer-experience plan.

1. **A picture that would not come out was a defect of the product.** The scene put
   the page beside the code, and the code was cut off. The divider did not move.
   The Browser asked for 743 pixels because a hidden panel's width counts in Swing's
   split, and because a component without a layout gives the size it has as its
   smallest. A person with a small screen had met it since the Browser exists.
2. **Three guesses at one number.** The first two mends were each right about a
   part and changed nothing that could be seen. What ended it was printing the
   smallest width of every component on the way, in the running app. Measure
   before the second guess.
3. **The line before the install line was asked for by nobody.** The pages had it
   because Homebrew's documentation speaks of it. One run on a clean Mac showed that
   the one line is enough.
4. **The demo needed the most of whoever shows it.** A wizard, an install, a
   language server, a key and a network, before minute zero. What shows the
   product best asks for none of them.
5. **A reviewer who sets the demo up wrong finds what a person will.** The port was
   busy and Node was old, and both times the product said something untrue or
   nothing. The author's machine had the port free and a new Node, every time.

## 2027-01-02: v3.24.32

Packages X1 to X4 of the developer-experience plan.

1. **Our own pages were right and the product was not.** Three pages said that a
   saved device file appears within a second. It appeared when somebody typed in
   the search field. A page that promises a time needs a test that waits for it
   and touches nothing.
2. **A good reason in the log is no reason.** The sentences for a refused file were
   already good, and they stood where nobody looks who needs one. The work was to
   move them, not to write them.
3. **The table of refusals was read by a test, and the first run found that the
   file's own judge lets two of its rows pass.** The catalogue refuses them, one
   step later. Both are true on the shelf; a page that says "refused" is checked
   the way the shelf decides, not the way one class does.
4. **The library the plugin page needs lay in the installed app all along.** The
   plan called it an idea that nobody had tried. It took one command, and it gives
   the plugin the real number of the release, which the source tree never did.
5. **Three of our own devices said "only on success" and pulsed after a failure.**
   The signal carries how the run ended, and no device that receives one reads it.
   A word that says more than the format can say is a missing word of the format:
   `emitOk` took ten lines, and the pages became true without a change.

## 2027-01-02: v3.24.31

Packages M2, M3 and M4 of the developer-experience plan.

1. **What we knew of other products was out of date, and so was the plan.** From
   memory, VS Code's file for servers was `.vscode/mcp.json`. Its page calls that
   form deprecated. Two products' pages had moved to other companies' hosts and no longer
   named the product, so they are not in the list. A form nobody could confirm
   costs a developer an evening; one that is missing costs a look at a page.
2. **The protocol had changed under us.** A revision without a handshake came out in
   July. The plan asked for three older versions. What a client of the new one needs
   from an old server is a refusal in the right shape: 400 and no JSON-RPC error.
   A helpful error would have told it that it had found a new server.
3. **The refusal was in the right place for the code and in the wrong one for the
   person.** KVASIR looked for the key where it is used, after the question. The check
   belongs where the work of a person begins.
4. **The walk waited for a sentence nobody could see.** It read the status line for
   "kept", and the line showed the notice of a folder that waits for trust, as it
   would for a person. A message of a window belongs in the window. The status line
   is a place others write to as well.
5. **A form that one window owns is found by those who have that window.** The key
   dialog was part of a rack device. Somebody who works in the editor has no rack.

## 2027-01-02: v3.24.30

Package F4 of the developer-experience plan.

1. **The order of an enum was a decision nobody had made.** Which language a
   folder is came from the order in which the kinds were written down, with
   Node first. A Django site with a frontend was a Node project for that reason
   alone. Where the manifest lies says more than its name.
2. **The refusal was right about the folder and wrong about the project.** "Not
   installed" looked for a folder called `node_modules`. Yarn writes a file, and a
   workspace has the folder higher up. A check that blames the person's project
   asks first how else the same thing can be true.
3. **A door that is there is not a door everybody passes.** The ledger said that
   nothing asks for trust in a folder without git. Something did, for racks with
   a switch left on. Read the condition before building the second one.
4. **"Comes first now" was true of one language.** The rule moved Node behind
   the others and left the others among themselves as they were, so a Django
   site with a small Rust folder was a Rust project. The review read the
   sentence in the changelog and tried it with other names. A rule that is
   written as a list of exceptions is tried with a pair that is not on it.
5. **A pattern over a clone's file is a place where somebody else decides how
   long the window stands still.** `\S*?([^/\s]+)` took two and a half minutes for
   a line of 80,000 letters. Cut the line at its blanks and slashes instead.
6. **One red journey in six was the product's.** On a Windows runner Run started
   the project before, because the platform opens a folder behind the window and
   the journey pressed in between. A journey that fails says now which windows
   are open and where each thread stands, and two threads called "Run, site"
   were the whole answer. A longer wait would have hidden it.

## 2027-01-01: v3.24.29

Packages F1, F2, F3 and F5 of the developer-experience plan.

1. **The first line of output is not the server's.** SURGE took any line for
   "ready", and with npm the first line is npm's own. A test said "the first
   line fires READY", so the mistake was held in place by its own proof.
2. **A "no" was remembered as long as a "yes".** A tool looked for once and not
   found was missing until the next start, and the person who had just
   installed it was told to install it.
3. **The easiest template asked for the most.** *Vanilla Web*, which is the
   choice for somebody with no tools, needed Node and a package from the
   network to show one page.
4. **A word of ours was in front of everybody.** "Aim" is the rack's word, and
   thirty sentences said it to people who had never seen a rack. A search for the
   plain keys missed two with a digit in their names; the gate reads values.
5. **SpotBugs found a second copy.** The new question to a port was written
   beside one that had been there since 1.259.0 and was better: it goes round
   a proxy.
6. **Every test was green and ▶ was grey.** The page server starts a class of
   ours from its own jar. In a test the class lies in a folder; in the app the
   platform gives its place as `jar:file:/…/core.jar!/`, and making a file of
   that threw. Only the journey that makes a page, runs it and changes it
   showed it. What starts the IDE's own classes is walked before it is reviewed.
7. **A library's "hidden" is the system's word.** Java's file server keeps back
   what `Files.isHidden` calls hidden, and on Windows that is a mark nobody sets
   on an `.env`. The comment beside our code said "a file that begins with a
   dot", and on a Mac that was true.
8. **A page server has two doors.** The path was guarded, and the page a folder
   answers with, `index.html`, was not: as a link it gave out what it led to.

## 2027-01-01: v3.24.28

Packages L0, M1 and E1 of the developer-experience plan.

1. **A rule put at one door is asked for at the next.** Since 3.24.16 KVASIR
   got a run's output with the keys taken out. The Agent Port sent the same
   lines, whole, to whoever held the token, because it was written earlier and
   nobody asked what else reads the bus.
2. **A rule for a text does not hold for a stream**, and a name is not a run. A name on one line and its
   value on the next, or a private key over fifty, are seen only by what
   remembers the lines before. What was sent cannot be taken back, so the state
   is kept whether or not anybody listens.
3. **The list of secret files did not have our own.** The dialog tells a person
   to paste a token into `.mcp.json`, and the search read `.mcp.json`.
4. **The careful sentence was on one page of five.** 3.24.25 corrected the
   README's promise about quitting. The site, the tour and the features page
   kept the old one, because the ledger of promises read three pages.

## 2027-01-01: v3.24.27

Ledger 175 and most of 167.

1. **"Nobody has looked at that window" was a defect again.** It is the third time
   after the language line and the junction. Two properties bring the window up on
   any system, so a look was ten minutes away for months.
2. **"There is none" and "it was not opened" are two things.** `NoKeychain` stood
   for both. The first has nothing to remember, and a test held that as a law, so
   the note of a removal went where the secret had only not been opened.
3. **A name read from bytecode is checked by running it.** The platform's settings
   were said to be one folder deeper than they are. The unit test used our constant
   on both sides and passed; the journey did not.
4. **An empty field is no answer.** The review found that the first fix made
   something worse: a chat password that could not be read showed as an empty
   field, and OK on an empty field meant "delete it". Until then the forgotten
   note had hidden that. Only a field that had shown something can be emptied.
5. **What is approved is approved for a value.** API Studio wrote down on the disk
   where a token may go, while the token itself was only in memory. The next start
   had the approval and the older token.
6. **A control before a verdict.** The tests were all green with a late event
   thread. Only a test made to fail there, and seen failing, says that the delay
   was one.
7. **Two files of one size need two times.** Linux writes a file's time in steps
   of up to 4 ms. A test that put a "pulled" board 2 ms after the saved one gave
   both the same time, and the window saw no change: one red in twenty builds.

## 2027-01-01: v3.24.26

Ledger 163 and 170.

1. **"In no test" is where to look first.** The ledger had a junction down as a
   gap in the tests. The first test with one emptied a folder outside the
   experiment that was discarded.
2. **The system has more kinds of link than the word.** `isSymbolicLink` is
   false for a junction, and `isDirectory` is true without following links. A
   folder kept by OneDrive is "other" as well and is no link. Only the real path
   tells them apart.
3. **A tree is deleted from a list made before.** The old code did that too, and
   its list was wrong. Whoever walks in order to delete asks of each folder
   whether it is in here.
4. **A copy is tried by running it.** Duplicate had a test that found every file.
   npm's tools are links, and a copy of what they lead to finds none of its parts.
5. **Reading the class once more found the next one.** Windows deletes no
   read-only file, and git's objects are all read-only. The name
   `deleteIfExists` says nothing about it, and the run on Windows did.
6. **What is missing from a reading may be missing on purpose.** A send that the
   reading did not hold was put back on top, also when the full document had
   dropped it or the person had cleared it. The review lost the three newest
   sends that way. Only what reached the disk after the reading began is put back.

## 2027-01-01: v3.24.25

Ledger 176 (links on Windows), and the words of 164 and 171.

1. **"Nobody has tried it" is a finding.** The ledger had said for a day that a
   link could lead a server to another computer and that git rarely makes one.
   One run on Windows showed that nearly every server followed it.
2. **A guard is proven per kind of program.** What Node loads first keeps eight
   servers, and the ninth is a Go program that no such file reaches.
3. **A case can answer for its neighbour.** One run said that the servers for
   JSON and SCSS got past the guard, and the guard's own log said that it had
   refused them. Folders that no server was given settled it: only beside
   TypeScript 7 were their links opened. It goes last in the probe now, when
   the others have answered, and then all of them are silent. A finding is put
   to a folder where nothing should happen before it is believed.
4. **A path has more spellings than a pattern.** The review reached the other
   machine through `GLOBALROOT`, through a `..` after a drive and through a name
   ending in a dot, and Windows followed the first. What is let through is
   written down now (a drive, a volume, the project's own machine), and the
   rest is refused.
5. **A built-in can look like your own field.** The probe asked `text.link`, and
   every string has a function of that name.
6. **A test that does a thread's work beside the thread races it.** `FilePulse`
   looks at a file on a thread of its own, and tests asked it to look once more
   by hand. One red in twenty builds: the thread had noticed the change and not
   told it yet, so the test heard that nothing was new. One looks at a time now.

## 2027-01-01: v3.24.24

Ledger 177 (the tests that left themselves out by the weather), and what was
ours of 179 and 183.

1. **A skipped test is a question, and its reason is in the report.** The ledger
   said that nobody knew which test it was. The soak's logs name each class with
   a skip, and comparing its builds named both.
2. **A measurement that cannot fail proves nothing.** The first run with a
   throwaway home was green and left nothing behind, because the property had
   reached Maven and never the tests. The report of one test named the real
   home. Look there before believing an empty folder.
3. **The home folder is the machine's, so the tests get their own.** Mending the
   one test that wrote into it would have left the next one free to do the same.
4. **A guess about a machine is cheap to measure.** "Docker is not up yet" sounded
   right, and a wait of ninety seconds was written for it. Eight machines had it
   up in eight seconds. On one of the next ten the service stood still each time
   it was asked. The test's own words, once it had any, named the cause.
5. **An answer that means two things proves neither.** After a delete the name was
   read once more, and nothing there was taken for gone. A keychain that is locked
   answers the same. The review showed the secret come back. Now the removal
   itself is written down, before the keychain is asked, and only a value that
   was read back ends it. The test's keychain could refuse and could not be
   locked, so no test of ours could see it.
6. **A start that moves takes its question along.** Run went one folder down for
   every kind of project, and trust was still asked about the folder above. A link
   there led to a stranger's clone. Python and PHP had done so since 3.24.12.

## 2027-01-01: v3.24.23

Ledger 185 (`nmox` in PowerShell), 181 (what the questions left) and 189 (the
lines that still doubled).

1. **"Found by reading only" can be the worst line of an item.** The ledger said
   that a new project without a rack file could get the rack of the one before.
   The test written for it showed more: the file was there, and it was written
   over. A guess in the ledger is a test that nobody has written yet.
2. **Refusing is half of it.** A late answer must not change the wrong board, and
   since 3.24.13 it does not. The person's words went with it. What a refusal
   throws away has to be looked at as well.
3. **A list of cases finds cases of that list.** `nothingDoubles` began each line
   with `x = ` and stayed green over six more doublings. Pairs of characters,
   made by a loop, found what nobody had thought of.
   The review then found two more, one of them in PHP with plain letters: a
   list of beginnings and pieces is never whole, and a grammar put back to its
   old form shows at once which rule the gate does not reach.
4. **The second press is another case.** Save Patch, pressed once before the
   project changed, was mended and tested. Pressed twice, the second save took
   the first one's bytes for somebody else's. After each write, whoever keeps
   the stamp has to hear of it, the project that was left included.
5. **The check can be the thing that fails.** The installed command was right and
   its check was red: Windows PowerShell wraps each line a program writes to its
   error stream in a record. Read what it printed before mending the program.

## 2027-01-01: v3.24.22

Four small items of the ledger: the window and the disk (173, 184), the
switches (157) and the C# line that held the editor (186).

1. **A limit between two steps does not limit one step.** The engine has a time
   for a line and asks it between two searches. The half minute was one search.
   Where a limit is asked is a part of what it promises.
2. **Two ways to take one character are two to the power of the brackets.** In a
   pattern that calls itself, each character needs one place that may take it.
   The rewrite was compared with the old pattern on random text, which takes a
   minute and says more than reading both.
3. **The sweep found the second one.** The item named C#. Timing every pattern
   of every grammar took a second, and C++ had the same in another shape.
4. **A wait that is moved needs its end watched.** A REPL that ends on a worker
   can outlive the app when the app ends first. The first build gave it to the
   class that ends what is left, which begins with the TERM: a file the program
   still held was empty in five quits of five. The test asked only whether the
   program was gone, and the review asked what it had left behind.
5. **A red that came once has a cause that can be made.** One Windows build of
   twenty asked nothing where the test waited for a question, as a reviewer had
   seen once before. Git compares a file whose time it knows only when file and
   index were written in the same second. The first two explanations did not
   bring the red back, so neither was mended; the third did.

## 2026-12-31: v3.24.21

The question before a filter program, for every command of the git window
(ledgers 187 and 188).

1. **Stopping is not always the safe answer, and neither is going on.** A
   checkout that is stopped leaves half a branch on the disk, so the file
   passes unchanged. A stash that goes on keeps the wrong form of the file, and
   the yes of the next day spoils it, so a stash stops. Each command was asked
   what it leaves behind, and what the next one makes of that.
2. **"It is your own" says who chose a program, not what it runs.** The first
   build let a person's own filters run. Git LFS takes names from the
   repository, and `python3 -m` loads what lies in the folder. The exception was
   the whole hole, and a list of its bad cases would never have been whole.
3. **A table measured on one state is a table of that state.** "Commit and stage
   run no filter" was true of a settled index and false of one written in the
   same second as its files. In a trusted folder a file deleted in the IDE would
   have asked, once for each file. The reviewer made the other state.
4. **A question on the way to another question.** Reading the person's settings
   on the thread JGit is on came by the gate for hooks again, and one merge
   asked three times. The tests of the release before found it.
5. **What a question leaves out is part of it.** A command cut at 300 letters
   asked for a yes to its beginning.

## 2026-12-31: v3.24.20

The question before a git hook, for every command of the git window (ledger 166).

1. **"It cannot be caught at one place" was read, not measured.** The ledger said
   so for five days. A probe of fifty lines showed that JGit asks for the
   settings right before each hook, on the thread that will run it.
2. **Close the door, then count the doors.** The unit was about hooks, and its
   review found a program that is not a hook and starts the same way: the one a
   remote's `uploadpack` names. The list of every place where JGit starts a
   program takes a minute to make, and it is a test now. It should have been
   the first thing made.
3. **A gate that fails closed can still be put up too late.** Everything about the
   question answers No when in doubt, but it was put up by a worker that other
   things can hold for good. Whatever puts a guard up needs a thread of its own.
4. **Test that the app does it, not only that it works.** With the two lines that
   put the gate up taken out, 85 tests stayed green, because each put it up
   itself.
5. **Text on a screen has lines.** The journey `merged` looked for three words of
   a sentence that is broken at 70 characters, after a path. On Linux the path
   put the break between them, on the Mac it did not. A check reads words
   (`Wire.words`).

## 2026-12-31: v3.24.19

The grammars of VS Code 1.151.1 (U3).

1. **An engine that refuses is kinder than one that misreads.** The compile gate
   names every pattern joni will not take. It said nothing about 194 that joni
   takes for something else: `\x{85 2028}` is a list of code points to
   Oniguruma and seven characters to joni.
2. **The newest file is not the better one.** Three of twenty stayed: YAML's is
   written for a newer engine, C++'s is slower and drops `requires`, R's only
   loses. Ask of each what a reader gains.
3. **The headline was about a file we do not open.** It said that nested CSS is
   coloured now. A `.css` file goes to the platform's own lexer, and where our
   grammar is used the values were coloured before. The test beside it was green
   because it asked for scope names, and a scope without a colour is no colour.
4. **Compare over real files.** One sample for each language, written to show what
   is new, showed little of what is lost. The review ran ninety Ruby files and
   found what a sample of 27 lines did not: heredocs, conditions, symbols.

## 2026-12-31: v3.24.18

js-debug 1.151.0 (U2), and what its journeys found.

1. **A test may pass on Windows because of the shell it was started from.**
   The browser was looked for under `PROGRAMFILES`. Git Bash spells it so;
   Windows says `ProgramFiles`, and the map of the environment asks for the
   exact name. Every measurement of ours ran under Git Bash.
2. **A debugger that our own test drives is not told what the platform tells
   it.** The real-adapter tests write `C:\work`, the platform's client writes
   `/C:/work`. Node's debugger reads both, so nothing showed; Python's, Go's
   and Chrome's read one. Only Node's had a journey.
3. **To end a session, say so.** A closed link means nothing to the platform's
   client. It was written down for the first session in 3.5.2 and not carried
   over to the sessions of children.
4. **The first run on a new machine is a case of its own.** The page's journey
   failed on three of ten fresh runners and never on a second try. A retry
   would have hidden that Chrome had ten seconds for its first start.
5. **A mend that waits for a lock is a new way to hang.** To say the end, the
   relay took the lock of a write that could stand still, before the adapter
   was stopped. The review found it by not reading a socket.
6. **"It is said now" was written before it was seen.** The sentence for a
   browser that does not come hung on an answer that js-debug never sends: it
   prints its error and hangs up. The unit test had a fake that answered.
7. **A red that comes once in twenty builds was a hole, not a slow machine.**
   The test of Save Patch lost against the watcher once on Linux. Its own
   order was at fault, and the order it should have tested was open in the
   product: a pull read under the press made the old rack count as ours. The
   other windows were read too: each lets its saves land before it reads.

## 2026-12-31: v3.24.17

KVASIR reads both streams (ledger 182), the small pins (U5), and what was
learnt while the platform was measured (U1, held).

1. **A new pin shows what the old one hid.** Reading why the enforcer 3.8.0
   asks for Maven 3.9.0 showed that our own floor was false. Raising jQuery
   showed that Classic Kit knew a library only by its exact file name. The
   first mend looked for the name anywhere in the page's text, and the review
   showed three pages it left without a library: what a page says is not what
   it loads.
2. **A yes is for a sentence.** When the sentence changes, the yes is a new
   one with a new name, and the person is told why they are asked again.
3. **"Error" in a line is not an error.** The names of tests that passed fill
   five places easily; what passed has to be known as well as what failed.
4. **A rule that says "the whole text" cannot be run line by line.** The
   secret patterns say so of themselves, and the first version ran them on
   each line as it came. A private key's body has no shape without its first
   line. Doing the work once, at the failure, was also a hundredth of the cost.

## 2026-12-31: v3.24.16

The pictures at the door (H3), what a runner can show now (N2), and the
thread findings read (S1).

1. **A picture is a test nobody wrote.** Staging a real run found eleven
   defects that an idle rack had hidden.
2. **A scene that writes past a device shows a device that contradicts
   itself.** Press what a person presses, or do not take the picture.
3. **A script that runs projects needs a store that forgets.** The old one
   left its yes in the preferences of whoever ran it.
4. **A wider control is a layout change on every faceplate.** Run the whole
   module, not the control's own test.
5. **Improving what KVASIR is told would have widened what is sent.** Lines
   of stdout looked like a repair, and people had said yes to error lines. A
   remembered yes covers what it was given for; the rest is asked (182).
6. **An exclusion's reason that nobody proved hid a deadlock.** "Nothing in it
   waits" was read, not measured. Making a Swing component takes AWT's tree
   lock, so no lock of ours is held around it.
7. **An exclusion for a whole pattern is a decision nobody reads again.** Three
   of 79 findings under one were real.
8. **A bound needs a second mark.** With one, full and not full alternate, and
   so does the message.
9. **A token that changes shape changes for its readers.** `#total` became one
   name in the lexer, and occurrences and completion went blind to it.
10. **A command is tested the way its caller starts it.** `nmox.cmd` had been
   green from a console since 3.2.0. Git starts it with another `PATH`,
   through another shell, from a folder with a space.
11. **A script that starts another shell inherits the person's settings.** The
   mended command passed 58 hostile names and still opened an empty prompt
   for everybody who had told Git Bash to leave paths alone, and a commit
   went through without its message.
12. **"Not ported" is not "fine".** 34 tests nobody had ported hid four
   defects, one of them a way to run a stranger's command.

## 2026-12-31: v3.24.15

The trust rule moves to `core` (T2), and two finds from beside the road.

1. **Code that moves leaves its gates behind.** Nothing in the rule changed,
   and four gates went blind: they looked for a class by the name it used to
   have. After a move, break each law with the new name and see it fail.
2. **A simple name is no identity.** A list of who may store a yes, keyed by
   `DocsDebug`, let every `DocsDebug` in.
3. **A preference node named by a class moves with the class, silently.** Write
   the name out in a commit before the move, and let the test read a store
   that was written by hand.
4. **An export without friends needs a census of its callers.** `core` has no
   friend list, so what the rack's list held is held by a test now.
5. **Raise the version first, clear afterwards.** A look that began before a
   withdrawal could put its old yes back between the two.
6. **Read an old picture as a defect report.** The README's picture of a
   failed run beside `F:0` was staged badly, and true: on Node 23 and later
   the device counted nothing. A test's sample output has the date of the
   tool that printed it.
7. **"Never verified" is a defect until somebody looks.** Ledger 85 has asked
   since v2.153.0 whether the Windows launcher reads the language
   from the user's file. It does, and the line ended every start after it. The
   conf's own comment said that this launcher expands nothing. The first look
   took six minutes on a runner.
8. **Start the app a second time.** Every check booted a fresh user directory.
   What the app writes for its own next start is read by nobody but a second
   start.
9. **A state that stops the start can only be mended from outside.** Code in
   the app does not run there, so the setup carries the repair.
10. **A red that belongs to the test before can still be the product's.** A
   save fired after its test had ended. The filter that hid one such sentence
   had been there for weeks; the window it came from did not write what was
   waiting when it was closed.

## 2026-12-31: v3.24.14

A commit asks before it runs a repository's hooks (T1), DB Studio says what a
connection does about TLS (T3), and the counting, the report, the release's
waits and the README (I1, P2, H4).

1. **A refusal needs a yes that can be given.** The first cut asked about
   trust, and where trust can never be stored, the home folder and `~/NMOX`,
   it closed the commit window for good. The question must exist wherever the
   refusal does, if only for once.
2. **The name of a setting is not what it does.** `sslMode=verify-full` read
   as "the certificate is checked", in our label too. A server of the test's
   own showed the login arriving before anything was judged.
3. **A new mask can uncover what the old one hid.** Patterns that take the
   whole match changed what the next pattern sees, and two token shapes came
   through that had been masked for months. Run the old and the new over the
   same list.
4. **Mask the whole text, then cut.** Line by line, a private key loses its
   first line and nothing else.
5. **"All checks passed" is about the checks that are listed.** Between two
   jobs the list is one line long. The run itself has to say that it is done.
6. **A gate that knows a phrase loses what is said in another.** With the
   strip gone from the README, "93 built-in tutorials" was a count that no
   test read.

## 2026-12-31: v3.24.13

An answer goes to the project it was asked about (G2 to G6 of the 3.25 work
order), and a failed checkout keeps its hands off.

1. **Read the old code beside the new.** The worst find of the review was
   not in the change. `git reset --hard` had stood behind a failed checkout
   since 2.62.0, with a comment that proved it safe: the tree was clean when
   it was looked at. It was looked at before the question.
2. **A test over a stand-in proves the stand-in.** The GIT device carried the
   folder of the press to its last command, and the test showed the commit in
   the right place. In the product the device is gone by then: a project
   change mounts another rack. The bare `Rack` of the test keeps it.
3. **A list is only as good as what it can see.** `AskedInLedgerTest` read
   every dialog of the platform and none of our own. Two of those were open.
   And its control passed with the wrong count, because it asked who was
   named and not how often.
4. **What is said must be seen.** Four tests were green alone and red in the
   whole module: a trust sentence holds the status line for fifteen seconds.
   It does so for a person too.
5. **The soak's rare red was the product's.** One Windows build in ten: the
   system refused to replace a file that something had open. The report's
   second dialog was called "Error", and that was the whole answer. It took a
   runner to print it.
6. **A dialog is not the only thing left open.** A piece held by the mouse
   and a menu that stays up are questions too. Every Block Studio document
   numbers its pieces from one, so the id of a held piece fitted a piece of
   the next project.
7. **Stopping a timer forgets what the timer meant.** Two windows knew of
   unsaved edits only by a running timer, and stopped it to protect them. The
   next change of the file found nothing to protect.
8. **Two gits, two opinions.** The product's git goes by the system's
   settings and the fixture's by none, so on Windows a file that the one
   restored was a change to the other.

## 2026-12-30: v3.24.12

Nothing typed is lost quietly (L1), and the first hour (N1), of the 3.25
work order.

1. **Reading back is not enough where a stand-in answers.** On a system with
   no keychain the platform keeps the secret in a map in memory. The read
   gives the right value, and the value is gone at the next start. A last
   provider in the line, ours, is how we know that nobody better was found.
2. **A link is somebody's choice, and not always the person's.** The plan
   said to write to what a link points at. A repository can hold a link, so
   that would have let a clone choose which file is written over. The same
   name is the bound.
3. **Kept before, let go after, in one lane.** A connection the file refused
   is written down before the save that carries it and struck out in the
   task of the write that landed. At any moment it is in one of the two.
4. **A hint is a program, and it is run two ways.** A person pastes it into
   a terminal; SOLDER runs it without a shell, where `&&` is an argument. The
   hints that joined two commands had never worked there. A test splits
   each hint the way each of the two does.
5. **A tool that is missing read as an answer.** SONAR's empty list meant
   "no ports" and "no `lsof`". The two need two shapes, not two readings of
   one.
6. **A new check must be seen to fail first.** The journey that types a key
   without a keychain was run against an app with the fix taken out, and
   stopped at "the person is told".
7. **What is not kept must not be written down beside it.** The review found
   the two worst defects of this release in its own new code. A key for a new
   server was refused, and the note "the key belongs to this server" was
   saved: after a restart the old server's key went to the new one. Whatever
   says something about a value has to share that value's fate.
8. **Two windows with one name need one memory.** Each class held its own
   copy of what was refused, so an old copy in one window beat the good value
   from another.
9. **A pipe hides the first half.** `curl … | sudo bash -` ends well when
   the fetch failed, and the next command then installed the old Node.

## 2026-12-30: v3.24.11

What a server that only reads asks the network for (H2 of the 3.25 work
order). Three were suspected; four asked, and on Windows seven opened a path
on another computer.

1. **A row of a table says what was tried and not what is true.** "It reads"
   was measured with a local schema. The network half was a sentence beside
   the row for three months.
2. **What a program is started with holds more than a setting it is sent.**
   One server of the four has a switch for this. All of them go by a proxy,
   so one that leads nowhere closed all four in one place.
3. **A guard in the environment is lost with the environment.** TypeScript's
   server starts a helper with an environment of its own, and the helper
   opened the share. Eight servers had been clean; the ninth was not. Follow
   what a program starts, too.
4. **A connection that is over is not on the list.** The first run asked at
   the end which shares were open and called a server silent that had just
   read its schema from one. What gave it away was the server's own message
   about the schema. Watch all the time, and keep a control.
5. **A name inside a longer name.** The probe looked for `c6` in a text that
   held `c16`. That makes a control look proven, which is the worse side.
6. **A probe that runs out of names says SILENT.** It made two hundred and
   there were more cases on Windows, so the last ones asked for a machine
   that did not exist. Its control had the name of one of the cases as well.
   A probe now stops when a name does not lead to its trap.
7. **What the product started is not always the server.** On Windows npm
   starts a shell that waits for the server. End what was started and its
   children, or the server goes on alone.
8. **Nobody's choice is not a choice.** Contract Studio called an address
   because its name was that of the first entry in the list. What a person
   chose is the name and the address together.

## 2026-12-30: v3.24.10

Flaky tests as a class (P1 of the 3.25 work order). The plan said that two of
them had no cure. Both had one since 3.16.0 and 3.17.0; nobody had proven it.

1. **An empty task on a lane with several places waits for nothing.** Four
   tests posted one and then asserted that nothing had happened. They stayed
   green with the product broken. A lane of three has to be filled.
2. **A wait that reads a window from outside its thread can go on half way
   through an event.** The condition holds, and the rest of the event has not
   run. Let one more event pass before going on.
3. **A setting that ignores a failure hides more than the failure.** The rack
   module ignored folders that could not be deleted. Behind it, its unit
   tests asked npm's registry each time a device was mounted.
4. **A probe can change what it measures.** The delay of the event thread
   also switched headless mode off, so its green run says nothing.
5. **Ten builds found what one never would, in the first ten minutes.** Every
   Linux build was red. A stand-in app, ended by its test, left a `sleep 20`
   standing in the test's folder. And the summary of the Soak workflow listed
   a test's runs in the order the folder gave its files, so its own test
   passed on every Mac and in four of ten Linux builds.
6. **What a test leaves running answers in the next test.** On Windows one
   build in ten was red because a tool was still being asked when its test
   ended, and its answer called the next test's hook. Another pressed a
   button as soon as the window said "Stopped.", one event before the ask was
   over. Both were forced with a delay before they were mended, and stayed
   green under it afterwards.
7. **A path has two spellings on Windows and on a Mac.** `RUNNER~1` and
   `/var` are not the folder's real name. Compare names, or real paths.

## 2026-12-30: v3.24.9

The first release of the 3.25 work order. Its first package had been read by
an agent and reproduced by nobody; both halves of it failed as described on
the first run of their tests.

1. **A block is not there until something is seen to fail against it.** The
   walk of Deploy was to have no network, through the recipe in the header of
   `scripts/journey.sh`. The recipe allowed `local ip "localhost:*"`, which
   every outgoing connection matches too, so it denied nothing. One "create a
   droplet" with a made-up token reached DigitalOcean and was refused with a
   401. Nothing was made. The rule was already written here as "a check is
   proven by what it turns away", for checks; it holds for a fence as well.
   The walk's script now asks an outside address first and does not start if
   it answers.
2. **A test that passes before the fix is a finding.** Nine of ten failed as
   they should. The tenth asked for a line in the deploy log, and the line it
   found was a warning that a server's id had not been saved. It had been. The
   window read the next design before it had heard of its own write.
3. **What the user looks at is part of the question.** The Docker window's
   preview named its project on screen and was right about it, and the button
   beneath it wrote somewhere else. A result that stays on screen keeps the
   project it was made for, and every button under it asks that.
4. **Ask where the id goes before asking whether to create.** The package was
   about answers given for the wrong project. Its review asked something
   plainer: what if the design cannot be saved at all? DEPLOY on a read-only
   design had always made servers whose ids went nowhere. A thing that is
   billed is made only where its id can be written down.
5. **A promise nobody has to look up drifts.** Four sentences of the README
   and SECURITY.md had an open item in the ledger against them. Now each
   sentence of the promises names the test that holds it or the item that
   limits it, and the build fails where one names neither.
6. **A mask in the layer takes every file of its name, ours included.** The
   line that freed ⇧⌘N from the platform's wizard hid our own action, for
   every release since 1.4.0. The gate looks chords up in the assembled app.

## 2026-12-30: v3.24.8

The ledger said that two projects share one secret network address. Reading
how the names are made showed the larger half next to it.

1. **An id in a shared file is not a secret's owner.** API Studio's tokens
   had this defect until 3.17, and it was fixed there and not looked for
   elsewhere. Two more studios built their keychain names from ids that a
   stranger's file can carry. A finding in one owner of secrets is asked of
   every owner of secrets.
2. **Change a stored name once.** The first cut put the folder in the name and
   wrote "the server may still change under it" on the ledger. The cure for
   that needs the server beside the password, so a later release would have
   asked every person a second time. What the next fix of the same thing
   needs is put into the new form while it is still new.
3. **A test that waits for the cause and then reads the effect** passes on
   every machine but a busy one. The rack notes where it is steered and then
   tells its devices; the test waited for the note.
4. **A dialog that is read by its accessible text is not seen.** Tests and
   walks asked a question for its words and got them. The walk's picture had
   none: the text area said the height it has a few pixels wide, the box kept
   it, and the words were 2,300 pixels down. Every message of three lines or
   more in 53 files was like that on a Mac. A walk looks at each new dialog.
5. **A question's words come from the file as well.** A connection's name with
   a sentence and sixty line ends in it wrote a question of its own above the
   real one. What a file names goes into a question short, in one line and
   without a quotation mark; a host in letters that are not ASCII is written
   so that they show.
6. **"It is the same value" does not say whose it is.** The first cut removed
   the older copy when it matched. A copied project that said yes and then
   removed its connection took the password from the project it was typed in.
   The reviewer's probe; a test of mine had asserted the wrong thing.

## 2026-12-30: v3.24.7

Three windows taken apart, 12,275 lines down to 5,449 between them, by the
same recipe. The structure was the easy half.

1. **One finding was a class of defect.** The reviewer of Contract Studio
   showed that a network added while the project changed landed in the next
   project's file. A modal dialog runs the event thread; whoever thinks of it
   as "stopped" is wrong. The other two windows had the same mistake in
   about a dozen and in six places, and in DB Studio it could delete a password. A
   finding is asked of the neighbours before it is closed.
   And the fix written for the neighbours was itself half of one. It looked
   when the question was answered, not when the file it named had been read,
   and it kept a confirmed connection in memory, where closing the app loses
   it. That sentence stood in the ledger as a small leftover until the
   reviewer called it what it was. A person's confirmed work in memory only
   is data loss with a delay.
2. **Splitting a class moves its lines under rules that skipped it by name.**
   The coverage floor left out the window, and counts the parts that leave
   it. The gates that read the window's source would have gone on passing over
   code that was no longer there. Run the floor and every gate that reads
   source after the first cut, not the last.
3. **A fix can carry the defect it cures.** "Use the newest build of the
   selected contract" looked the contract up by its name, and two files may
   each hold a `Token`. It would have switched an open form to the other one.
4. **The figure we had corrected was right.** 3.24.6 called a start of six
   seconds too good, from one slow machine; its own row then said 5.4. One
   sample of a rented machine is no correction.

## 2026-12-30: v3.24.6

Four packages that move things without changing them, and two old defects
that only showed because something was moved.

1. **A call that returns is not a call that worked.** Two classes saved a
   secret under a new name and then destroyed the old copy, "only after the
   keychain save succeeded". The platform's save puts the value on a queue
   and returns; what the keychain says later goes to a log. The comment was
   right about the rule and wrong about the call. Whoever destroys the other
   copy reads the new one back.
   The first repair was itself worse than the defect. It left the old copy in
   place after a refused read-back, which is right, and never looked at it
   again. The platform answers "refused" and "nothing there" with the same
   null, so at the next refusal the old copy would have been written over a
   newer secret. The review found it with six probes; they are tests now. A
   copy that is kept needs a rule for when it goes.
2. **The test was written before the move, on the old code.** Seven tests
   that pin the keychain's names passed on seven classes, and then on one.
   That is what "no behaviour change" costs, and it is cheap. A test written
   after the move would have pinned whatever the move had done.
3. **The gate over a script found the script's faults, not the numbers'.** An
   app that died early ended the measuring without a word, because a search
   that finds nothing is a failure under `pipefail`. And an empty file was
   kept as a measurement, because "every line in it is whole" is true of no
   lines. Ask a check what it says about nothing.
4. **A ledger's border was drawn by habit.** The spawn ledger counted
   "every module but core", since core hosts the primitives. The first class
   that moved into core and starts something would have left the count. The
   border is the primitives' own package.
5. **A number needs its clock.** 6 seconds and 1.4 to 2.7 seconds were both
   measured and both printed. One began with the launcher, the other with the
   platform's first line of code, on two machines, and many releases apart.
   The new record keeps both clocks and names the machine.
   And a number needs a second pair of eyes: the first version of the script
   waited for a line in the log file, which the platform writes up to five
   seconds late. The review printed the same line to the console beside it.
   And one release is one sample: 3.24.6 then opened in 5.4 seconds where
   3.24.5 had taken 9 to 11, on another machine of the same kind. The
   changelog had already called the older, faster figure wrong. Compare two
   releases only when both were measured on one machine.

## 2026-12-29: v3.24.5

The Mac build waited for minutes on something nobody had asked for, and
measuring it ten times found a defect in the product.

1. **"A cold interpreter can take tens of seconds" stood in two files for
   three months.** It was a guess made on the day of v2.164.0 to explain 35
   seconds, and the waits were made longer to suit it. Nobody asked the
   process where it stood. Python's `faulthandler` answers that with two
   lines, and the answer was a name lookup that nothing used.
2. The guess that replaced it was right and the first probe said it was
   wrong: the lookup took 0.04 seconds on that runner. A probe that does not
   show the slowness has not measured it. Measure the slow thing itself.
3. **A constant time is a wait.** The three classes took 216, 81 and 73
   seconds in build after build. Work varies; a sleep, a timeout and a
   retry do not. Sorting a build's classes by how little they vary finds
   them.
4. "Nothing was started" was checked by looking after a second and a half.
   That is slow on every machine and too short on a bad one. A pipe that
   every descendant inherits ends when the last of them does: no time in it.
5. A night that found "java still running" was the harness finding itself.
   It starts a program to prove that it hears, answered when it had heard
   it, and the next question was what still ran. An instrument has to be
   gone before the reading is taken.
6. The review took "no check was weakened" as the claim to break, planted
   the same defects under the old tests and the new, and found two that only
   the old ones saw. A pipe does not hold a program that was started with its
   descriptors closed, and a second object asked beside the first had taken
   its flag out of sight. When a test is made faster, run the old one against
   the same mutants.
7. **Ten builds of one commit are a test of their own.** One of them failed in
   a class nobody had listed as flaky. The test restored a rack on its own
   thread, which looked like the test's mistake and was what the platform does
   when it opens a project. The saved choice of a dial was lost, in the test
   and in the app. Pattern 8 again.

## 2026-12-28: v3.24.4

Fifteen real servers in place of stand-ins. One defect in the product.

1. The stand-ins had been good. OAuth, CouchDB, the deploy's five remote
   lines and the rollback all worked against the real thing at the first try.
   What no stand-in could show was a rule of our own that was wrong: "the
   server builds its own" left a folder of source called `build` out of the
   image. A stand-in agrees with the person who wrote it.
2. The find came from asking docker the same question twice, once with what
   the product sends and once with everything, and comparing the two images. A
   test that asked "is `.dockerignore` read correctly" would have passed.
3. The lane's break is made every night. Asking again with a wrong password
   costs a minute, and it answers "would this have noticed" for good.
4. Five of the first fifteen were red, and four of those were the tests: a
   setting PostgreSQL 19 removed, a refusal new in MySQL 9.7, an account
   CouchDB had locked after five wrong tries, and a script that cut the reason
   off a failure. Print the whole reason from the first run on.
5. The review broke the fix with the best-known Dockerfile there is: Spring's
   guide puts the jar's path in an `ARG`. The unit had been tried with the
   Dockerfiles its author thought of, and passed them all. It also killed the
   new gate's claim to hold the script: 14 of 21 breaks went through, because
   the gate ran one row of fifteen.

## 2026-12-28: v3.24.3

Sixteen language servers were said to only read. Six were wrong.

1. Each of the six had a sentence beside it that said why it was harmless,
   and each sentence was reasonable. `ols` "parses by itself"; it asks
   `odin` where it is installed, and looks in the project first. An argument
   about somebody else's program is a guess with good manners. The rule is
   now that a server is a reader when a probe in the repository has tried it.
2. **The probe was wrong as well.** It called clangd a reader, because its
   trap held a compiler and a plugin and not the one flag that names a
   program to run. The independent review thought of the flag. What a probe
   shows is that nothing in the trap was sprung. The trap is the claim, and
   it is what a second person should read.
3. Three results that looked like "it only reads" were a server that was not
   working: one had no compiler, one refused its own `go` because the trap
   had planted another, one never answered. The probe now says NOT AT WORK
   unless every file it opened got an answer.
4. A trap built from a clone misses what an archive brings. `.git/config`
   and `.git/hooks` never travel with a clone, and both turned out to be
   doors: Move's server by the first, a commit from the git window by the
   second (ledger 166, open).
5. A bare repository has no `.git` in it, so the look above a trusted
   project went past one. "Is there a repository here" is git's question,
   and it was being answered with a file name.
6. The census of what the app starts passed when nothing was listening. A
   check for "nothing unexpected" needs one thing it expects: the agent
   starts a process of its own and answers when it has heard that one.

## 2026-12-28: v3.24.2

The updater looked at a signature it was told not to look at.

1. A flag called `trusted` on an update centre means "do not check". It was
   set in v1.51.0, when the modules were unsigned, with a comment that said
   why. They have been signed since v2.42.0, the certificate has been in the
   product since v2.43.0, and nothing read either: the platform skips the
   signature when the checksum agrees and the centre is trusted. The comment
   still said "the NBMs are unsigned".
2. A walk that sees nothing proves nothing. v2.43.2 walked an update, saw no
   question about a certificate, and wrote down that the certificate worked.
   No question is also what a skipped check looks like. A check is proven by
   what it turns away.
3. The setting that turns a behaviour off must be written, not left out. The
   platform copies the attributes it finds into the user directory at every
   start and leaves the others: without `trusted` in the layer, everybody who
   had ever started an older release would have kept the old `true`.
4. A refusal must come before the first byte. The platform keeps a partly
   written download and uses it the next time without fetching it again, so a
   check at the end of the stream would have been got round by trying twice.
5. The journey read a settings file that the platform writes a moment later.
   It passed three times and failed under a mutant, for the wrong reason. The
   mutant is what found the race.
6. Checking the modules left the list. The one review found that the list
   itself could write a file anywhere, through a licence's name, and that a
   second spelling of an attribute could sell an old module as a new one.
   Both were possible because the list was read, corrected and passed on.
   What comes from outside is made again from the parts that are needed: a
   list of what may stay needs no knowledge of what the next reader does with
   the rest.
7. A gate that read `@v7` in a workflow read `@3` when the action was pinned
   by its commit. Twenty-two of the pins it did not read at all, because their
   commits begin with a letter. Only a full run of the tests showed it: the
   gate lives in another module than the workflows' other gates.
8. The harness threw its work folder away when the app closed, and the last
   three checks looked for files in it. They would have passed on anything.

## 2026-12-28: v3.24.1

One set of laws for the seven project files, a structure that may not quietly
get worse, and the tests that Windows left out.

1. Note which version of a file you have before you read it, never after.
   Five of seven windows noted it after, so a pull that landed during the
   read counted as read, and the next save wrote over it.
2. Seven readers written one after the other had five answers to the same
   question. Asking all seven in one test found four defects in an evening
   that seven separate test classes had each looked past.
3. A reader that is more forgiving than the tool whose file it reads gives
   wrong trust answers. Accepting a byte-order mark everywhere looked like a
   kindness. Prettier does not accept it and goes on to the folder above, and
   the IDE would have stopped asking about that folder.
4. A frozen example is worth something only when it cannot be written again.
   The first switch that made the examples would have replaced a released
   one, and a new field got by without a new version.
5. A test left out on one system is a question nobody asks there. The first
   night four tests with real submodules ran on Windows, they found that
   every tool the IDE starts there had two search paths. `put("PATH")` reads
   as a replacement and was an addition.
6. A reviewer who changes one number finds what a test only seemed to hold.
   "The swapped file is not sent" was true because the swapped file was four
   letters longer.
7. A check that prints the line that satisfies it will have that line pasted.
   The first ratchet accepted its own placeholder as a reason, and printed a
   line that then failed.

## 2026-12-28: v3.24.0

Trust that can be taken back, a window that does not wait for a language
server, and Apply's owed review.

1. Asking first is not enough when the answer can be withdrawn. Every start
   had its trust question, and eight ways past a withdrawal were left: a yes
   given a moment before, a debugger still starting, a task waiting for
   another one. The question and the start have to be one act, with a second
   look once the program is on the list.
2. A ledger line describes what was seen, not what is wrong. "A server that
   never answers freezes the window" was true and small. Measuring it with a
   server that is only slow showed the same freeze on every first file.
3. Ask a database once, at the right moment. Asking for the engine before
   and after looked twice as safe, and on MySQL the second answer came from
   the snapshot the first one had opened. One question, asked while the table
   is held, is the safe one.
4. A no that is news every time is a loop. A missing tool was reported to
   the editors, which asked again, which was reported again. A mutant that
   survived found it. Tell somebody only when the answer has changed.
5. When you stand between two programs, be as forgiving as the one you
   stand in for. The greeting read its headers more strictly than the client
   does, and gave the hello an id of its own. Five kinds of untidy server
   had worked and would not have. Copy the reader's rules, use its numbers,
   and pass its bytes on.
6. A limit written for the window is too short once the window no longer
   waits. A minute was generous under the lock and wrong beside it, where a
   server may be building itself.
7. Four lines of a review brief named the worst outcome of each unit. Every
   reviewer went for it first, and every one found it.

## 2026-12-27: v3.23.5

The third slice of the journeys: the fifteen starters, from the wizard on.

1. Ask git at the end. "It builds" was measured for these templates in
   November and was true. The question nobody had asked was what a build
   leaves lying about, and three starters failed it. One line of
   `git status` found all three.
2. A runner is kinder than a person's machine. GitHub's Windows image adds a
   `python3.exe`, so three starters were green there and dead on an ordinary
   Windows. The lane has to be made as poor as the machine it stands for,
   and what that machine has is measured, not remembered: python.org's own
   installer was run on a runner and its folder listed.
3. Run the same journeys on the old product. Two branches at once, the
   product as it was and as fixed, cost nothing extra and gave six named
   failures against none.
4. A stand-in hides what the real tool does. The first look by hand used the
   harness's harmless `go`, which builds nothing, and all looked well.
5. The fix was the worst thing in the unit. An ignore line for the Go
   program also hid a package folder of the same name, in the person's own
   project, for good; the review found it by adding such a folder. Then it
   found three Build steps that passed on a build that writes nothing: the
   Run before had made the file they looked at. Take away what you are about
   to look for.
6. The product knew what the test did not. Java's HTTP client asks a dev
   server to change protocol and is never answered; `CleartextHttp` has said
   so for months.

## 2026-12-27: v3.23.4

The second slice of the journeys: real installs, a debugger, a commit, a
network folder, the installed compiler.

1. Measure the defect before mending it. PHP on Windows stood in the ledger
   as "read, not measured". The journey was pushed without the fix, failed
   for that reason, and passed with it. The red run is the proof the test
   is worth having.
2. The unknown defect sat in front of the known one. The network folder was
   expected to fail inside cmd.exe; it never got that far, because the walk
   up the folders asked `File` for a parent and Java's `File` believes in
   one above the share. An exception on a background thread is a silent
   refusal.
3. A journey about a limit asserts the limit. "npm works there" would be red
   every night, and a step allowed to fail is read by nobody. The gate from
   the first slice refused the soft step before a person had to.
4. A debugger's actions listen to where the keyboard is. A window behind
   others never has it, so the agent hands the focus over inside the app.
5. A mutant that survives is a question, not a verdict. The debugged
   journey passed with the breakpoints emptied, because the script behind
   npm is the second process and has a session of its own; the mutant had
   been put into the first one's.
6. "Its own" is a claim about a path. The review swapped the project's
   Prettier and PHPUnit for the machine's and both journeys stayed green:
   the start had been looked for by its name and its folder, and the folder
   is the project's either way.
7. The harness can be the flake. The journeys' preference store made its
   root while the JDK was still initialising `Preferences`, and one start in
   many hung before the window. Read the stack before calling a red night a
   slow runner.

## 2026-12-27: v3.23.3

The first package of evidence: the assembled app does work, and a program
in another process says whether it did.

1. The first run on Windows and Linux found the app right and the test's
   own list too short. That is the order to hope for, and the reason to
   look at the first red run before touching the product.
2. Ask the runtime what it started. Snapshots of the process list miss a
   process that lives for 40 milliseconds; the JVM's own record of starts
   has it, with the folder and the words. What it does not have is a start
   that failed, because the program was not there. The canaries are the
   second witness, and the mutant was named by both.
3. A sweep needs a sign that its doors are alive. "Nothing ran" is also
   what a dead button reports, so the journey counts the questions asked,
   and names each press that raised none with what the device said instead.
4. An open list of exceptions is a hole. "docker" and "git" were first
   allowed by name; `docker build` would have been excused. An errand is now
   a program and the beginning of its words.
5. Reading a clone, with no press at all, raised a question of the
   platform's that nobody here had met: its Yes did nothing. A journey that
   does the ordinary thing finds what a feature's own walk does not.
6. The one review broke the check three ways, and each way it had stayed
   green. A device whose tool is not installed says so before it asks, so on
   a bare runner its missing question went unnoticed: stand-ins now go first
   on the path. A total ("more than thirty asked") hides the one that
   stopped: the list is by name. And an ear that hears nothing reports the
   same as a quiet app: one start that is certain must be heard.

## 2026-12-26: v3.23.2

The record itself was the work: the ledger, the plan and the documents
that describe them. What it taught the method:

1. A state that is written in a heading, in a paragraph and in a section's
   name is three states. Three rounds of corrections did not hold because
   none of them left one place to look.
2. Make the summary from the thing it sums up. The plan called the ledger
   empty while 29 items were open, and nobody had written anything false on
   the day it was written.
3. A gate that reads two documents together finds what neither shows alone.
   The ledger's gate asked whether each release it names exists, and the
   changelog had been missing two for five months. The opposite happened
   too: a gate asked for the sentence that no signing lane had ever run,
   and kept it there three months after one had.
4. An agent's survey is checked line by line before it becomes permanent.
   This one was right in nearly every row, and it repeated one statement as
   open that had been closed since 3.13.0.

## 2026-12-25: v3.23.1

*Currency addendum 2026-12-25 (3.23.1). npm and all it installs start on
Windows. What it taught the method:*

1. *A defect found by reading is measured before it is fixed. The runner
   gave the exact error, and then showed what the fix would open: a `.cmd`'s
   arguments are read twice, and nobody had to care while none could start.*
2. *A question the system always answers yes to is no check.
   `canExecute()` is one on Windows, and it passed every test on a Mac.*
3. *A green lane on Windows says the tests pass there. None of them started
   a tool npm had installed, so none could say that it does not start.*
4. *To make a thing start is to open whatever its failure had kept shut. An
   npm language server is allowed in an untrusted folder because it only
   reads; on Windows its shim would have run that folder's own `node`.*
5. *A reviewer's finding is measured like any other. One blocker of two was
   a memory of how the JDK quotes, and the code written for it would have
   refused to start the tool under one of the JDK's own settings.*

## 2026-12-25: v3.23.0

*Currency addendum 2026-12-25 (3.23.0). A yes to a folder covers what lies
above it only where the person was asked. What it taught the method:*

1. *A list of what is harmless needs the same proof as a list of what is
   not. `tsconfig.json` was written off as able to name no program, and
   the review ran two tools that did what one said.*
2. *A place has two ways up: from where it is, and from the name it was
   opened by. A gate that follows only the real path guards one of them.*
3. *A formatter whose own search is known exactly is still started through
   something. A version manager's shim stands in front of it and has a
   search of its own.*

## 2026-12-25: v3.22.0

*Currency addendum 2026-12-25 (3.22.0). API Studio signs in with OAuth 2.
What it taught the method:*

1. *A question that is cut is a question about something else. The sign-in
   dialog named both addresses and cut them at 300 characters, and the
   review put a stranger's host at 301. What is too long to show is too
   long to ask about.*
2. *A value filled in after the yes was not in the yes. The address was
   shown with a stand-in where a kept value would go; the next answer from
   that server changed the path and nobody was asked again.*
3. *An answer has more in it than what is kept. A redaction that knows only
   the values somebody named lets the refresh token beside them through.*

## 2026-12-25: v3.19.0

*Currency addendum 2026-12-25 (3.19.0). A collection runs whole, and a
request can carry a file. What it taught the method:*

1. *A second road to an old verb takes the old road. Run Collection was
   first a loop beside Send; it became safe the day both went through one
   `dispatch`, with every question in it.*
2. *"The first one" is a default for looking, not for sending. With
   nothing selected the runner took the first collection, which could
   have been the one that deletes.*
3. *A name in a shared file is a request, not a permission. A URL names
   where, a path names what, and a commit can write both.*

## 2026-12-25: v3.18.0

*Currency addendum 2026-12-25 (3.18.0). TypeScript in the installers, and
an Apply that notices another person's edit. What it taught the method:*

1. *A stand-in is judged by how it leaves. The compiler in the app worked
   from the first day; the review's blockers were all about the moment
   something better arrives: an install finishing, a trust answer, a
   TypeScript one folder up. When a thing serves "until", write the test
   of the until.*
2. *Look where the tool looks. The IDE asked for the project's own
   `node_modules`; the server it starts walks up to the root of the disk.
   The gap ran a stranger's code, in 3.17.0's own trust unit.*
3. *Nothing found is an answer too. Apply took "no such row" for "the
   UPDATE will not find it either", and PostgreSQL finds it. A question
   asked for safety has three answers, and each needs its own line.*
4. *A test that begins to pass by accident hides its subject. The live
   Cancel test read a cached table and pressed Cancel before the wait it
   was about. Repairing it uncovered a line no test held.*

## 2026-12-24: v3.17.0

*Currency addendum 2026-12-24 (3.17.0). Workspace Trust and API Studio's
secrets, each refused by three reviews before 3.15.0, shipped together.
What it taught the method:*

1. *One review, then the reviewer's probes again. Eight rounds on Apply
   cost a day. This time each unit had one independent review, its
   builder fixed what was found, and the reviewer's own probes ran again
   on the two units folded together. The limit was agreed before the
   review was asked, and so was what happens when a blocker is left: the
   unit does not ship.*
2. *Read the reason in every exemption. The spawn census excused Check My
   Work because it runs "in the pre-trusted learning home", and nothing
   made that so. Thirteen rows gave a reason about where a folder is or
   who made it; seven were enforced by nothing.*
3. *The walk still finds what tests and reviews do not. A stray space
   answered the trust question with Trust. The sentence that says why a
   save was not formatted could never be seen. A project opened through a
   link was asked about a folder its owner had never heard of.*
4. *A fix for focus is proved in the app or not at all. The first one
   passed its unit tests and changed nothing on screen.*

## 2026-12-24: v3.16.0

*Currency addendum 2026-12-24 (3.16.0). DB Studio's Apply, held out of
3.15.0, shipped alone. What it taught the method:*

1. *The fourth review found the worst defect, and it was the old code's.
   The first three asked whether the new transaction was right. The
   fourth asked whether the statement still named the table the person
   had read, and it did not. Ask what a name means at the time it is
   used, before asking how safely it is used.*
2. *A list of dangerous statements is never complete; a list of harmless
   ones can be proved. The rule that ends a grid is an allowlist.*
3. *The walk needs no screen. An agent loaded into a throwaway copy of
   the assembled app types into the grid and presses Apply through the
   real controls. It found a false sentence in the guide that five
   reviews of the code had passed over.*
4. *A test that fails once on one machine is read before it is run
   again. The macOS lane's debugger failure did not repeat in 100 local
   runs; the missing frame it named was a real gap in the proxy.*
5. *Say what blocks before the review is asked. The sixth review's
   blocker was the old code's as well, and a rule made after the finding
   bends to the date. From the seventh on, the brief says it first: an
   untrue report, a wrong row, anything worse than main, or a named fix
   that does not hold.*

## 2026-12-24: v3.15.0

*Currency addendum 2026-12-24 (3.15.0). Six units were built in one
night and three shipped. What it taught the method:*

1. *Three reviews are not a ceiling. Trust, API Studio's secrets and the
   in-grid Apply each failed a THIRD hostile review with a measured
   blocker, after two rounds of fixes that each passed their own
   mutants. The rule that held them back (a unit ships only on a review
   with no blocker) cost three features and kept three false promises
   out of a release strangers will run.*
2. *A review of a fix measures the old code too. Most of what the
   reviewers found is behaviour already in main. It is written in ledger
   148 as measured, because the next person to touch those areas needs
   the measurement more than the fix needs the credit.*
3. *An agent's probe runs in the developer's shell. A reviewer exercised
   a key store whose fallback is the environment, and a failing
   assertion printed two real keys. Probes run under `env -i`, test
   JVMs drop every credential variable, and a gate derives that list
   from the sources.*
4. *The fold is a cherry-pick. A squash-merge of a unit branch whose
   base is two releases old conflicted in 28 files; picking its commits
   conflicted in two.*

## 2026-12-23: v3.14.0

*Currency addendum 2026-12-23 (3.14.0). The owner is about to show the
product to developers, and asked for the product side of that. The read
is in [product-plan-3.14.md](product-plan-3.14.md); what it taught the
method:*

1. *A check proves what its machine can show. The installed-boot check
   was green for months on installers that could not start without a
   Java, because every runner has one. The fix to the check was to take
   the Java away, and the rule is general: ask of each gate what its
   environment makes true without the product's help.*
2. *"Fixed argv" was the reason three kinds of spawn were classed as
   safe. A tool reads the folder it is started in before it reads its
   arguments. The ledger's question is now where the tool runs, as well
   as what it is told.*
3. *Simulated readers find fast and infer freely. Five of them produced
   the whole agenda in an hour, and each said which claims it had not
   run. Every one acted on was measured first; two were wrong in detail
   and right in substance.*
4. *With no users yet, the numbers that exist are small and partly our
   own robots'. Write them down daily anyway: the first fortnight people
   arrive in is the one worth having, and GitHub keeps fourteen days.*

## 2026-12-20: v3.13.4

*Currency addendum 2026-12-20 (3.13.4). Ledger 145 was two defects and
a "not run" list, and the list was the larger half. Running an edit on
a temporary table, which 3.13.3 had only listed, showed that the edit
gate chose its table by name: with one name in two schemas, two
databases or under a temporary table, one edited cell rewrote another
table's row or two rows of the right one. The server had been saying
which table in every result. The same run measured that JDBC reads a
table name as a LIKE pattern. The method held and gained a step: the
probe is a test that prints, and the probe is aimed at the "not run"
lines first, because a defect that was measured is already half
understood and one that was never run is the one nobody has looked at.
Open: Apply still accepts an update that changed two rows (ledger
146).*

## 2026-12-19: v3.13.3

*Currency addendum 2026-12-19 (3.13.3). The three "not measured" lines
3.13.2 wrote were measured within hours, once a database server could
run. Two were defects older than the bump that pointed at them: an
in-grid edit that could close its own quote on a PostgreSQL with
`standard_conforming_strings` off, and four kinds of PostgreSQL table
that were never in the tree. The method that paid: write the probe as a
test that prints, run it, and only then write the fix and turn the probe
into a gated live test beside the unit tests CI can run. The probe also
refused one of my own additions: MariaDB lists a temporary table and
has no columns for it, so the kind stayed out. A new kind of table is
shown only if what the tree lists opens.*

## 2026-12-19: v3.13.2

*Currency addendum 2026-12-19 (3.13.2). One Dependabot pull request,
read instead of merged. It was green on three systems and titled as
routine. Two of its three drivers were security releases, and the third
changed the answer to a question DB Studio asks, which would have taken
every SQLite full-text table out of the tree. No test covered a virtual
table, so no lane could say so. The rule the project already had
(v3.0.2: a bump title is not a changelog; v3.9.0: a dependency whose
default changes is a product change) now has a third instance and a
method: for each driver in a bump, read every release between the two
versions, then ask what our callers assume about each answer that
changed, and probe it on both versions before fixing anything.*

## 2026-11-19: v3.13.1

*Currency addendum 2026-11-19 (3.13.1). The
first session run from a terminal rather than the desktop app. What it
taught:

1. **The instruction file had stopped loading.** `CLAUDE.md` was four
   times its reader's limit, grown one status paragraph per ship. A file
   that is appended to at every ship needs a budget and a gate like any
   other growing thing; it has both now.
2. **"Not measured" in the ledger is a work order.** Ledger 142's
   document-backend hosts were recorded as a hypothesis for want of a
   probe that took ten minutes to write; the TLS rule for want of a live
   server that `docker run` supplies. Both were real.
3. **Measuring one debt finds the one beside it.** Asking whether Yarn 4
   can install for production built a Plug'n'Play image, which could not
   start: a defect in every release since the recipe was written, on
   Yarn's default configuration.
4. **A terminal proves what a daemon, a driver or a toolchain can
   answer, and nothing about a screen.** The session changed no window
   and says so.

v3.13.0 sat tagged with no release for six days behind Apple's notary
agreement, which only David could accept. He did on 2026-11-19; the same
run's failed jobs were re-run and published it, and 3.13.1 followed.*

## 2026-11-13: v3.13.0

*Currency addendum 2026-11-13 (3.13.0, the refresh). The brief was four
hours: review and reconsider every area, bump what can be bumped, build
what had been waiting. What the afternoon taught:

1. **Measure before you bump, and the measurement says where the age
   is.** Every Maven dependency, plugin, the platform and every GitHub
   Action were current: Dependabot does its job. The age was in what no
   bot reads, which is a class with members: the templates, the exported
   workflows, the generated Dockerfiles, the vendored libraries, the
   learning catalogue, a client's model ids. Each now has a law that
   derives its population (a Vite space against the Vite templates, the
   exporter against the Dockerize generator, the kit against the
   catalogue, every `FROM` against "has a version").
2. **A pin against a vendor has a date, and the vendor publishes it.**
   OpenAI's deprecations page had a shutdown date for both models KVASIR
   asked for, four weeks out. Nothing in the repository could have known.
   A refresh reads the vendor's deprecation pages, and a default that is
   retired must keep meaning something in saved state.
3. **Running a starter is the only review of a starter.** Of the spaces
   run this afternoon, three could not be started as written, one never
   served a page, and three had a RUN that did nothing. None of it was
   visible in the catalogue's JSON, and all of it predates this sprint.
4. **A proof that cannot run here can run somewhere.** No daemon on this
   machine was a ceiling for five releases. A `proof/**` branch and a
   runner made it a fifteen-minute question, and writing the proof's
   fixtures found nine defects before a single image was built.
5. **Do not move what you could not ask.** Gemini's new ids are listed,
   recommended and unproven; they stayed where they were, with the
   trigger written at the pin.
6. **The walk still finds what nothing else does**: a Welcome cut
   mid-word in German since the day FIRST STEPS joined it, because a
   grid makes every column as wide as the widest and English columns are
   alike.

Standing next: ledger 143's Gemini move (needs credits), the install
hints' Node floors, Windows signing (86b, David's purchase), a live
server for either Ops Hub provider (bills).*

## 2026-11-10: v3.12.0

*Currency addendum 2026-11-10 (3.12.0, the Ops Hub's second slice —
prepared on a branch overnight and shipped on 2026-11-11). The brief
was an improvement sprint, "thoughtful improvements to existing
workflows over disconnected features", so the sprint stayed inside the
newest and least-walked surface: the camera David had asked about, the
three things a server that is up needs next (logs, a shell, rollback),
Quick Search's reach, and a hostile read of the four-day-old code.
What the night taught, in the order it cost:

1. **A feature can be built, tested, and not on screen.** Roll back…
   had four green tests and a mutant each, and in the assembled app the
   button was past the right edge of a 300-pixel pane and absent from
   the accessibility tree. The same row had hidden Probe now and
   Destroy… on a host since 3.11.0. *The walk belongs before the claim*
   (the v2.182.0 scar), and a pane's own width is a fixture a layout
   test must use.
2. **A layout test passes for the wrong reason more easily than any
   other kind.** The first wrap test survived replacing WrapLayout with
   FlowLayout, because a FlowLayout also breaks the row — and then
   reports one row's height, so the second row is laid out below the
   panel and never painted. The assertion that kills it asks whether
   each button is inside its row's own height. And `validate()` lays
   NOTHING out in a hierarchy with no window (measured on JDK 25): a
   headless layout test calls `doLayout` down the tree by hand.
3. **A key that equals its English word cannot be tested in English.**
   `factLabel("made here")` returning the bundle's "made here" is
   indistinguishable from returning the key; two mutants lived. The
   translators then asked for "created here", which made the test
   possible. Where a machine key and its English label are the same
   string, a test of the mapping needs a row where they differ.
4. **The translators are a second walk.** Five rounds, fourteen
   languages, and every round returned defects in the English or the
   code: a refusal untrue in one of its two uses, five kinds of English
   built in the engine below every bundle gate (fact keys, edge kinds,
   edge sources, a probe's own reasons, the Simulation's name), yes/no
   answering a has-question, an ISO instant shown raw, a dialog whose
   shell commands a right-to-left window would reorder, an edge that
   read backwards from its far end (three groups, unable to see each
   other, reported it in the same round). Budget the later rounds: the
   first one's remarks are the review, and each fix exposes the layer
   under it. Resume the same agents rather than starting new ones —
   they hold the vocabulary, and a round of fifteen strings then costs
   a minute.
5. **A stub is honest only if it is labeled everywhere it is quoted.**
   No docker daemon ran on the walking machine, so the service doors
   and the rollback were walked over real ssh against a stub `docker`
   that prints docker's shapes. It found `HTTP 000none` (curl's `000`
   plus the line's own `none`), which the simulation never could. The
   changelog, the design document and ledger 141 each say it was a stub.
6. **The user's ssh configuration is part of every measurement.** A
   `ControlMaster` in `~/.ssh/config` made the first known_hosts
   measurement void (no host key is checked on a reused master) and
   later explained an empty known_hosts after a walk. Measure ssh
   behaviour with `-F /dev/null`; close masters when done.

Next, in order: David's live DigitalOcean create (cents, one click); a
real docker host for the doors and the rollback; then Hetzner, or the
Designer's wires as DECLARED edges — whichever the first real use asks
for.*

## 2026-11-07: the repository description

*Currency note 2026-11-07. Item (2) of the 2026-10-30 list is closed on
David's say-so: the GitHub description now reads "Desktop IDE for web
developers: editor, debugger, browser, DB and API clients, and a task
rack you wire like studio hardware. macOS · Windows · Linux ·
Apache-2.0" (the README's own first sentence, shortened), and the
topics gained `netbeans-platform`, `java`, `typescript`, `javascript`,
`angular`, `devops`. A repository setting lives in no file here, which
is why this note is the record. Of the three items only David could do,
the Windows signing purchase (86b) is the one left.*

## 2026-11-06: v3.11.0

*Currency addendum 2026-11-06, later the same day (3.11.0, the Ops Hub).
David's brief: the WarGames terminal crossed with a Hollywood command
centre, on one condition — everything on the screen is real. The first
slice is Create → watch → connect (mosh and ssh, both as doors) →
deploy → observe, built inside the infra module on the token store and
the cloud round trip it already had, with the platform's own pty
Terminal reached the way the git chip reaches History. The rule that
keeps the picture honest is written at the top of
`docs/engineering/ops-hub.md`: a mark on the HUD is a measurement or it
is labeled — edges carry OBSERVED / INFERRED / DECLARED, statuses are
transitions the Hub watched, pulses ride only real crossings, the
simulation is a switch with a banner. Proven: 44 tests over the cores
with a hand-driven clock and lanes; the simulation walked end to end;
a real host (a user-mode sshd on this Mac) probed, connected to over
mosh and ssh from the IDE's Terminal, and refusing a deploy by name.
Not proven: a live droplet, because it bills David — ledger 141 says
so and the design document says how. Two lessons for the file: the
platform's process builder refuses the AWT thread, so a terminal's
process starts on a worker and the door's outcome arrives by callback;
and a painted canvas becomes walkable and screen-readable by the same
move — accessible rows with a parent and an `AccessibleSelection` —
which the Block Studio had shown once and this walk needed again.*

## 2026-11-06: v3.10.0

*Currency addendum 2026-11-06 (3.10.0, the product-manager sprint with an
eye on where the web is going). The ranked list of 2026-10-30 below still
stands and its first three items are still David's: the Windows signing
purchase, the GitHub description, one positioning line. A sprint cannot
do those, so this one asked a different question of the same product:
which of its bets about the future has come due? One had. Futures bet F5
said TypeScript's native port would replace tsserver; by November
`npm install typescript` gives TypeScript 7, and this product's answer to
a TypeScript 7 was still September's: a notice offering to install
TypeScript 5. Measured before anything was built, that answer had gone
from dated to harmful, because the install rewrites a project's declared
TypeScript and Angular 22 accepts only 6. So 3.10.0 starts TypeScript 7's
own language server and stops naming a TypeScript into any project that
has one. For the audience the product chose (Angular first, the modern
web stack generally) this is the difference between an editor that works
on a project created this month and one that asks you to downgrade it.
What the sprint taught, to keep: (1) **a workaround has an expiry date
and nobody writes it down.** The pin was correct the day it shipped and
nothing in the build could notice the day it stopped being correct; the
futures document's "re-measure when" line is the only instrument that
did, and only because someone re-read it. Every pin against upstream
should carry its trigger. (2) **Starting a server is not having its
answers.** TypeScript 7's server answered completion and hover on the
first try and showed no errors at all, because it reports problems only
when asked and the platform's client cannot ask. A feature probe that
stopped at "it starts and completes" would have shipped an editor with
no red in it. (3) **The walk found an older defect again**: a language
server's errors had been painted twice on every focus change since
3.1.0, visible only because the new server's fresh answers made the
stale layer disagree with them. (4) Template currency is the next unit
of the same kind and is its own release (ledger 140): the Angular
template is a major behind for a reason this release half removed.
Not done, and said so: Angular and Vue on TypeScript 7 still wait on
their own language servers (ledger 139).*

## 2026-10-30: v3.9.0

*Currency addendum 2026-10-30 (3.9.0, the product-manager read). Asked
to look at the project as a senior product manager, the first instrument
was the funnel, not the backlog: in the fortnight before 2026-10-30 the
repository had about fifty visitors, each release one to three real
downloads (the installed-boot workflow takes one of each itself), three
stars and no issue from anyone outside. Four hundred and fifty releases
have shipped to, in effect, nobody yet — the product is far ahead of its
distribution. So the ranked answer to "what's next" is not a feature.
In order: (1) sign the Windows installer (ledger 86b, a purchase; Windows
is the one platform with any download count, and an unsigned installer
meets SmartScreen's "Windows protected your PC" with the Run button hidden
behind More info); (2) one positioning line in every place a stranger
reads one — the GitHub description still says "New Media On X Studio",
the cask said "NetBeans RCP-based IDE", the README says "a desktop IDE for
web developers", the website says "the web studio with a rack" (this
release aligned the cask and left the description, which is David's, with
the README's sentence as the proposal); (3) a front page a visitor can
finish (done: 349 lines, the catalogue in `docs/features.md`); (4) honesty
at the one place a Windows user stops (done: the SmartScreen note); (5)
distribution lanes — winget, Scoop, Flathub — written and gated the way
the signing lanes were, armed by a decision, and sequenced AFTER (1) so a
listing never funnels people to an installer that scares them. The
dependency work of the same day was the lesson worth keeping:
MariaDB Connector/J 4.0 changed its DEFAULT sslMode, which no bump title
says and every saved connection would have felt — a dependency whose
default changes is a product change wearing a version number, and the
house's answer (measure against the shipped jar, state the mode in the
URL, give the user the switch) is the general one. The live walk that
followed, once Docker was up, paid the way walks do: a local MySQL 8 had
never been connectable in any release (the first login over a plain
connection needs TLS or the server's RSA key), fixed on the loopback only
and named in the user's words everywhere else.*

## 2026-09-25: v3.2.0

*Currency addendum 2026-09-25 (v3.2.0, the second-week release). The
question moved from the first hour to the second week: commit, review a
diff, resolve a conflict, open a pull request, chase a stack trace, keep a
README honest, hand work to an agent — each now git's own step, opened
where the developer works. The plan grew to 39 rows
([dx-plan-3.2.md](dx-plan-3.2.md)); eight hostile reviews of the night's
own code found forty-five defects. Five lessons are worth more than the
rows.*

***A defect read from bytecode is a hypothesis until a walk shows it.***
*The fourth review read the properties module's editor and concluded a
locale's `Bundle_de.properties` opens under its base bundle's DataObject,
so sixteen features would name `Bundle.properties`. Three reviews fixed
it and a gate held it; a walk that tried to see it could not, because the
loader groups locale files only behind a switch (`nestedView`) that is
false and set nowhere in the cluster. The claim was withdrawn before the
tag and the rule kept. Reading the class that USES a structure is not
proof the structure is ever built — trace the precondition to where it is
set, or reproduce the defect first.*

***A process the product starts is the product's to end, even when the
platform starts it.*** *Every Terminal left its shell running after Quit —
the native-execution pty helper is the IDE's child and nothing ended it,
so a dev server started in a Terminal kept its port forever. The v2.15.0
reaper covered what `CommandExecutor` spawns; this one covers the
platform's helper, and only by hanging up the session the way a closed
terminal window does, so `nohup` still means what it says.*

***The window system restores lazily.*** *Only each mode's selected tab
exists when the UI is ready; the others load afterwards. A start-up sweep
that closes left-over git messages saw four tabs and missed the one it
was for; it watches the first half minute now, and spares anything the
user opened or a request asked for — the review that found the second
half would have lost a file the user had just opened.*

***A file a test reads needs its line endings pinned.*** *The first
Windows CI run of the release failed on a test matching `\n` in the Linux
launcher, which a Windows checkout gives CRLF. The launcher is pinned LF
in `.gitattributes` beside the Windows shim, and the test folds line
endings like every other gate.*

***The walk harness carries the harness's environment.*** *A `git commit`
in the IDE's Terminal aborted at once because the shell that launched the
walk exports `GIT_EDITOR=true`, which outranks `core.editor`. Walk IDEs
start under `env -u GIT_EDITOR`; before calling a git-editor walk a
product failure, ask `git var GIT_EDITOR` in the same environment.*

## 2026-09-24: v3.1.1

*Currency addendum 2026-09-24 (v3.1.1, a dependency release). Dependabot moved the MongoDB driver from 5.11.1 to 5.12.0, and the new rule it leaves is about the direction of an upgrade: **a newer version number is not a superset of an older patch until the patch's content is in it.** 5.12.0 was cut from a branch that diverged from 5.11.1, so neither CVE fix commit is its ancestor; the fixes arrived as separate commits, proven by comparing the files each fix touched (identical in 5.11.1 and 5.12.0, different from 5.11.0). After a security patch, the next minor gets that check before it is taken.*

## 2026-09-24: v3.1.0

*Currency addendum 2026-09-24 (v3.1.0, the developer-experience release). David
handed the product to a product manager for one night: walk the first hour, the
switch from VS Code and the contributor's clone, fix what the walks find, and
ship once in the morning. The plan and every row it grew are in
[dx-plan-3.1.md](dx-plan-3.1.md). Six lessons are worth more than the rows.*

***A probe proves the build it ran on.*** *Folders from Finder and the Dock
were built, gated and documented on the evidence of a probe bundle, and the
first notarized dry run showed the variable the fix depends on is ignored
under the hardened runtime every release runs in. Anything on macOS that
depends on process identity, environment variables or entitlements is proven
on a dispatched, notarized dry run or not claimed at all — the release
workflow's `workflow_dispatch` exists for exactly this, and it found two
defects of its own the night it was built.*

***The installers were never opened the way users open them.*** *3.0.0–3.0.2
passed every check and still could not start from Homebrew or a browser,
because every check downloaded with a tool that sets no quarantine. The proof
now quarantines every file of a copied app and reads the dialog macOS
actually raises.*

***Translators remain the best readers of the English.*** *Four groups found a
menu path that does not exist on macOS, a history sentence on a newcomer page,
a vague sentence two languages could not render, and the product's own About
row and Action Items tab untranslated in fourteen languages — while the menu
gate passed, because it walks only paths whose first word is a real menu
(ledger 119).*

***Proving a feature through the real thing finds the defect under it.***
*The run that proved launch.json's `args` reach the program through the
real js-debug is how the night found that a script which prints and exits
showed NOTHING in Output under the debugger - a first-hour defect no test
of the new feature would have looked for. The alternative fix (answer
js-debug's startDebugging only once the child session is configured) was
tried against the real adapter, failed, and is written where the next
reader of `nodeLaunchRequest` will look.*

***A gate's reach can shrink when the code it reads grows.***
*`unixLaunchersShareOneRule` compared the two Unix launchers from a helper
to "the first `fi` after a `done`"; a helper added the same night brought
its own `for … done`, and from then on the comparison stopped before the
option case it existed to compare. A mutant in that case lived through it
until the next unit's mutation run noticed. After adding code a gate
reads, mutate inside the region the gate is supposed to cover.*

***A census reads the population it was built for, and nothing next to it.***
*v2.145.0's popup census reads every EDITOR popup; Project Studio's file
tree is a node popup, so none of its rows was ever read. A translator
writing "New, Rename" asked which words the tree paints, and building the
tree's real nodes answered: Rename, Open and Properties in English in all
fourteen languages, and a New row that read "Add" and was grey on every
folder since v1.64.0 - beside the rows this same release had just
translated. When a surface is added, ask which census reads it; when none
does, derive one (`FileTreeRowsSpeakTest` reads the panel's own source).*

## 2026-09-22: v3.0.2

*Currency addendum 2026-09-22 (v3.0.2, a dependency release). Dependabot
opened the MongoDB driver's 5.11.0 → 5.11.1 bump as routine; the driver's
release notes carried two CVEs that no GitHub label or alert mentioned. Neither
was reachable, both measured — and it shipped anyway, because a release's SBOM
is read by scanners that cannot see reachability. The rule it leaves: **read the
upstream notes of every dependency bump, patch versions included**, and for a
signed build ask one more question — does the new jar carry a native library the
signing lane must now sign?*

## 2026-09-21: v3.0.0

*Currency addendum 2026-09-21 (the trust chain stops being self-signed), at
v3.0.0 — the macOS installers are signed with an Apple Developer ID and
notarized by Apple. What the release is worth recording for is not the feature
but the shape of getting there.*

***A lane that cannot run without its secret cannot be tested without its
secret.*** *The macOS signing lane had been written, reviewed and gated since
v2.186.0 and had never executed once. It was wrong in five places. Four
consecutive tags published nothing — v2.188.0 through v2.188.3 are tags with no
release — and **two of those failures were introduced while fixing the others**.
That is the honest price of "written and gated" standing in for "runs", and the
gates were not idle: every one of the five is now pinned with a named mutant.*

*The five, because each is a class rather than a bug:*

*1. **AMFI rejects XML comments**, and `plutil -lint` calls the file fine. The
house law that every entitlement carries the reason it is open is what broke the
first signature. The documented file stays the source; `plutil -convert xml1`
hands `codesign` a copy it can parse.*

*2. **`notarytool submit --wait` exits 0 on a rejection.** Its exit code reports
the round trip, not Apple's verdict, so a refused bundle sailed into `stapler`
and died two steps later naming neither the bundle nor the reason. Third
instance of the `gofmt -l` law (v1.352.0), first with an Apple tool. A refusal
that cannot say why is not a refusal anyone can act on, so the lane fetches the
notary log itself rather than printing a command at a human who may hold no
credentials on the machine where it failed.*

*3. **`codesign` writes INTO the binaries it signs**, so the read-only step
protecting the signature was the step preventing it. Order, not logic.*

*4. **Ten Mach-O libraries live inside jars**, which `codesign` can never reach
because it signs files and a jar is a zip. `release-signing.md` predicted this
exact failure and named the fix — and a scan of ours reported **zero**, because
`for j in $(find …)` word-splits on the space in `NMOX Studio.app`. ***A
prediction in a document is not a test***, and a measurement that answers an
easier question passes.*

*5. **The in-app updater would have unsigned the app it updates.** v1.298.0 had
recorded in a parenthetical that a writable cluster meant "an app copy, not
/Applications" — an inference wearing a measurement's clothes. `/Applications`
is owned by whoever dragged the app there, so the updater wrote inside the
bundle. Measured both directions on a real 2.187.0 → 2.187.1 update: writable
took 1,068 files inside and left `codesign --verify` failing; read-only took
zero, put 955 jars in the userdir, and booted at the new version with the
signature intact. Recon from the shipped bytecode had already shown the shadow
path was always there — `canWriteInCluster` gates on plain `File.canWrite()`.*

***The cadence changed because of this release.*** *David: "accumulate progress
in development before running a release." A tag per fix turned a debugging loop
into public version numbers. Work accumulates on a branch; the ship pipeline
runs when there is a release to make.*

*What is still open is a purchase, not engineering: ledger 86b, Windows
Authenticode, where Azure's renamed **Artifact Signing** restricts the
individual path to US/Canada with a billing account matching a government ID.
Linux needed nothing — GPG-signed `SHA256SUMS` since v2.42.0. The four signing
systems and why none substitutes for another are now mapped in
[signing.md](./signing.md).*

## 2026-09-19: v2.186.0

*Currency addendum 2026-09-19 (closing every deferral), at v2.186.0.*

*David: "You keep deferring things. Finish them all. Make the decisions I would
make for me."* Thirteen ledger items were open; **seven carried the phrase
"Decided, not done"** — the decision taken, the work postponed for size.

**The lesson of the release is that this phrase is the most expensive shape a
ledger entry can have.** It reads as thrift and is the opposite: the thinking is
already paid for, none of the benefit is banked, and every future author
re-reads the entry while the defect it describes goes on shipping. Closing all
seven found **eleven live defects nobody was hunting** and proved **seven of the
entries wrong about their own subject** — including ledger 110's census, which
missed a declaration for exactly the reason the entry existed to fix, and ledger
114's second sub-item, which had already shipped in the release that wrote it.

**Three deferrals were overruled on their REASONING rather than their
difficulty**, and that distinction is the reusable part. 107 wanted a new CI job
for a Windows measurement that a plain JUnit test gets for free, because
`build-and-test` has run the full verify on `windows-latest` since v1.42.0 — so
a one-off reading became a standing law on three platforms. 103 said its two
surfaces needed "a screen walk with full control, or a person", when v2.145.0
and v2.58.1 had both already shown that *a popup is a rendering of an answer the
provider already gave*. And 72 waited for a facade to "earn a second consumer"
when there was no facade to build: `ProjectAim` already carried it and `core`
already declared both dependencies. **Before accepting a deferral's reason, check
whether the thing it is waiting for already exists.**

**The largest find sat behind "queued behind a reproduction"** (ledger 18). The
reproduction took one attempt: press a serve device's DEV twice, and a stale
run's exit drops the live run's gate — permanently, on a serve device, because
`dev()` raises `serving` once and `onFinished` alone lowers it. *A deferral whose
condition is "get a reproduction" is a deferral nobody has spent an hour on.*

**And the arc's recurring law, five more times** — *a check that answers an
easier question passes*: a feed that dedupes by hash hides a duplicate-fetch
regression; an unresolvable font name silently becomes the zero-advance logical
family; a hyperlink test that exercises the resolver says nothing about the
click; a gate that checks a listener EXISTS survives every mutant that kills a
gate checking the listener FIRES; and a wall-clock bound measures the machine,
not the product.

## 2026-09-19: v2.184.0

*Previous addendum 2026-09-19 (the senior-developer pass), at v2.184.0.*

*David asked for a senior Java developer's review: refactor what warrants it,
finish what is unfinished, and decide what had been deferred to him, on NMOX's
principles with the motto — peace, love and harmony — implemented rather than
quoted. **The motto is now three review questions** in the codebase guide, and
every existing house law turns out to be one of the three made specific, which
is the argument they are the real principles. One thing is added: when two
conflict, **peace wins**, because a surprising product cannot be fixed by being
internally consistent about it.*

***The method was three read-only surveys, one dimension each*** *— one fact
with two homes, work never finished, Java craft — over the 910 product files,
each brief saying what does NOT count (this codebase's documented refusals and
ceilings are features, not findings), capping at twelve, and demanding
file:line plus "would a careful senior dev do this on a Tuesday". They returned
shipped defects rather than nits.*

***And two of their headline claims did not survive checking.*** *A missing
`.cmd` suffix was reported as a live Windows bug affecting every npm-shim
console; the three callers probe real binaries, so it is a latent trap. And no
caller reaches the un-canonicalised containment path today. Both are recorded
in the ledger as CORRECTED rather than fixed — **an agent's report is a lead,
not a verdict**, and a corrected claim is worth more than a fix applied to
nothing.*

***The defects clustered in shape, not logic***: a test seam restored to a lane
it invented (so every later rack test spawned on the platform's shared
processor), an interval that looked right because `VK_F13` is 61440 rather than
124, one flag carrying two meanings so a search read one file, a read-failure
branch that replaced the user's board and then disarmed the never-clobber
guard, and three Options panels each implementing half of the platform's
contract. None of these is a wrong expression; each is a shape that made the
wrong thing easy.*

***The scar, and it was mine***: *a translation agent ran in the LIVE tree
while the chain was committing, so its fourteen files were swept into two
unrelated commits — the "one working tree, one chain" hazard, self-inflicted by
not giving a doc agent a worktree. **Every agent gets `isolation: worktree`**,
including the ones that only touch text.*

*That translator then found three defects in English written the same hour,
including a sentence naming a control that does not exist — the v2.118.0
wayfinding class, in brand-new text. **Translation remains the cheapest review
this project has.***

## 2026-09-19: v2.183.0

*Currency addendum 2026-09-19 (the correction), at v2.183.0 — v2.182.0 shipped
a claim that was not true, and the way it happened is worth more than the fix.*

***A constant is not a behaviour.*** *v2.182.0's three tests asserted
`PATCH_REFUSAL_IMPORTANCE == 100` and `PATCH_REFUSAL_LINGER_MS == 15_000`, and
every one passed while the sentence died at a garbage collection between two
and nine seconds. The tests were about the numbers the code asks for; the claim
was about what a reader sees. **When a release claims a behaviour, at least one
proof must observe that behaviour** — here that meant the walk, and the walk
came after the tag.*

*Two aggravating details, both mine: the javadoc in the same commit NAMED the
hazard ("the list holds only a WeakReference, so a message set and dropped can
vanish at a GC") and the code walked past it; and this arc had already written
"a check that answers an easier question passes" into its own lessons two
releases earlier. **Writing a lesson down is not the same as applying it** —
the place to apply it is the moment you choose what a test asserts.*

*Sequencing lesson: the walk belongs BEFORE the tag for any release whose
headline is a behaviour. v2.180.0 and v2.181.0 both walked before shipping and
both were sound; v2.182.0 walked after and shipped a false claim. A published
tag is never moved, so the cost of that ordering is permanent and public.*

## 2026-09-19: v2.182.0

*Currency addendum 2026-09-19 (the third release), at v2.182.0 — one small
fix, and its lesson is about how the previous entry was written.*

*Ledger 109 recorded a defect found by a walk AND a suspicion about its cause,
with the suspicion explicitly marked unproven. The cause turned out to be
something else entirely: a plain `setStatusText` schedules its own deletion at
five seconds — read from `NbStatusDisplayer`'s bytecode, not recalled. **Because
the guess was labelled a guess, it could be withdrawn in one line instead of
having shipped as a claim.** Same shape as the macOS U+202F clearance withdrawn
a release earlier. Record the suspicion if it helps the next reader, but say
which part is measured and which is not.*

*Two scars from this release's own work, both self-inflicted and both already
written down elsewhere in this file: `surefire:test` does not recompile, so a
test edit ran against a stale class and looked like a regex bug (the v2.128.0
stale-compile law); and a ledger entry can go stale in the direction of
CLAIMING MORE than is true — 108 shipped in v2.181.0 and was still filed under
Open with a "not yet executed" decision. The debt ledger needs the same docs
truth pass as the changelog, in the same ship.*

## 2026-09-19: v2.181.0

*Currency addendum 2026-09-19 (the morning after), at v2.181.0 — the units
pipelined while v2.180.0 flew, plus the review of v2.180.0 itself. Three
lessons, and all three are the same lesson wearing different clothes.*

*1. **A check that answers an easier question passes.** Three times in two
days: `contains(".nmoxrack.json")` passed on a sentence printing the name
twice, then passed again on a BROKEN right-to-left control (because
`.nmoxrack.json.bak` contains that substring), and `canDisplay(U+202F)`
returned true for a glyph with zero advance. Each was cheap, plausible, and
answered something adjacent to the question. **Run the control** — a check that
has not been shown to FAIL on the broken input has not been shown to check
anything, which is the mutation law applied to assertions rather than code.*

*2. **A gate's population is the thing it is about, not the shape it was
written against.** `BoundedReadLedgerTest` matched three method spellings and
never saw `FileObject.asText()`; `NativeTypographyGateTest` matched a literal
dot and never saw a placeholder carrying one. Both quoted the derive-the-
population law in their own javadoc. The fourth and fifth instances of the
v2.19.1 / v2.146.0 family.*

*3. **A review of code that shipped hours ago still pays.** v2.180.0's units
each carried mutation-proven tests and a clean report, and the review found two
real defects — one reachable by exactly the hostile input the new class was
written for. **A report that reads clean is not a review.***

*Also recorded: the sweep met resistance in nine places and only three were
caught by a test — it wrote a literal newline into a properties file, nested
`⁦{1}⁦⁩{2}⁩` that MessageFormat parses happily, and its own first gate cut was
vacuous because it read the context beside an element rather than before its
guard. A large mechanical change that meets no resistance anywhere is a change
nobody checked.*

## 2026-09-19: v2.180.0

*Currency addendum 2026-09-19 (the rack debt night), at v2.180.0 — David asked
for tech debt wiped out and the rack examined. Five ledger items closed (102,
104, 105, 106, and 103's three rack edges walked), two whole CLASSES swept, and
the night's most useful instrument was not a gate.*

*Four lessons worth keeping:*

*1. **An assertion that a string is present cannot see that it is present
twice.** `PatchNotLoadedSpeaksTest` asserted `contains(".nmoxrack.json")` on a
sentence that printed the file name twice, and passed. A translator group found
it by rendering the sentence with a REAL exception instead of reading it. The
general form: a containment assertion is blind to duplication, ordering and
everything else in the string — when a sentence's SHAPE matters, render it and
read the whole thing.*

*2. **Three translator groups, unable to see each other, found three defects in
the same night's own English** — two of them independently reporting that "one
device was saved switched on" gives the DEVICE a property only its SWITCH has.
Independent convergence is what made it decisive rather than a matter of taste.
The pattern is now four releases old (v2.153.0, v2.150.0, v2.138.0, this one)
and reliable: a translator must decide what a sentence MEANS, and a sentence
nobody can decide about is a sentence that is wrong.*

*3. **A gate's population is the thing it is about, not the shape it was
written against.** `PluralCopyGateTest` had held the plural law since v2.85.0
over five hand-kept nouns matched in Java CONCATENATION — so a count living
inside a message VALUE was invisible to it, which is exactly how "1 devices"
shipped green. Derived from the message values, the population is 88. Same
shape as v2.147.0 and v2.146.0; the third instance in the gate family.*

*4. **The walk tools' limit was the input method, not the dialog.** v2.179.0
recorded the replace question's Yes as out of the background tools' reach
because tab-and-space pressed No. `Yes` is an ordinary `AXButton` and `AXPress`
presses it. Two of ledger 103's three edges were closed by trying a different
verb on the same object — before recording an affordance as unreachable, try
every tool on it, not every keystroke.*

*Also measured: the rack has 70 catch blocks with no statement and 67 already
carried a written reason — the discipline is real, and the sweep's value was
confirming it rather than fixing it.*

## 2026-09-18: v2.179.1

*Currency addendum 2026-09-18 (night), at v2.179.1 — the outside reviewer read
the v2.179.0 summary and asked one question: does `RackJudge` duplicate what
`SelfStarting` now owns? It did — `armed`, `running`, `tail.follow`, hard-coded
in the community gate by the gallery agent, which forked from the same pinned
contract commit as the agent BUILDING the authority and could not see it. The
fold review read each agent's work for bugs and never asked what the two knew
in common. **The law: when units are built in parallel, the fold gets one more
lens — for every authority a unit introduces, grep the sibling units for the
knowledge it now owns.** A duplicate that is correct on the day it ships is
invisible to every test of today's behaviour (thirty judge tests stayed green
under the mutant); only a test that DECLARES something new can see it, so the
judge grew a resolver seam for exactly that. Second law, same incident: **a
summary written for an outsider is a review instrument** — the defect was found
from one paragraph, by someone asking whether two nouns in it were one thing.*

## 2026-09-18: v2.179.0

*Currency addendum 2026-09-18 (evening), at v2.179.0 — a sanity check, then an
outside steer. David asked for a review of the project for false claims; it
found two in the day-old rack batch (a TAIL saved following started at mount
while the docs said every rack arrives at rest; a home path inside a COMMAND
left with the username in it) and six stale counts in CLAUDE.md, the one live
doc no census read. He then relayed a second reviewer's advice — make the rack
ecosystem undeniable, a few excellent racks easy to discover, share, inspect and
trust, and no marketplace — and that became the release: `RackCard`, the Rack
Gallery over ONE in-repo directory of rack files that a pull request adds to,
Share as one dialog with an audit, Import with a dry run. Laws worth keeping:
**a hand-kept set next to a fleet is the decorative-gate shape again** (the
v2.178.0 review named it in four gates and missed the fifth, in product code —
the device now declares, a ledger derives); **a "walked live" proof is true of
its fixture** (the v2.176.0 walk's paths were all whole values, so "no /Users/
in the file" proved nothing about commands — name what the fixture could not
exercise); **a probe must arm nothing** (the dry run sets every `true` off
whatever the ledger says); **walk with a throwaway HOME** when a feature writes
under `~` (`-J-Duser.home=…` — the real presets.d was never touched); **mixing
JButtons and strings in DialogDescriptor options moves the default button** —
pass instances, and the initial value by identity; **a replacement bounded by
"the next bullet" eats whatever sits between** (an image and a heading, caught
by reading the diff's minus lines — read them every time). Open: ledger 102
(plugin knobs run plugin code at mount), 103 (three unwalked edges), 104 (the
silent auto-load failure).*

## 2026-09-18: v2.178.0

*Currency addendum 2026-09-18, at v2.178.0 — the arc review, run as probes by an
agent with seven lenses, closes the overnight batch. The re-aim law (a result
belongs to the workspace that produced it) was broken twice in code a day old —
a modal that pumps events is a window in which the aim can move, and a bus with
no re-aim clearing keeps whatever was last published — and both fixes are the
same shape: capture the aim at the gesture, re-check it at the effect. The
gate-honesty lens is the one to keep: four of five new source gates were
decorative, each defeated by a comment carrying the literal, a hand-kept list,
or a second call site. The rule that came out of it: a source gate derives its
population from the generated artifact or the source shape (`addOutPort("ready"`,
not a list), strips comments before matching (`GateSources.stripComments`), and
counts call sites rather than testing presence. Eleven commits, eleven mutants
by name, nothing walked — the fixes are refusals and gates, proven behaviourally.*

## 2026-09-18: v2.177.0

*Currency addendum 2026-09-18, at v2.177.0 — the morning half of the overnight
batch, built in a second worktree from the same base while the rack batch was in
flight: i18n tooling for the user's OWN web project. `editor.i18n` reads the
catalogs as data (no spawn, no trust gate), so the three checks the IDE holds over
its own bundles — missing per locale, placeholder-set parity, and the honest
"identical to source" report that v2.137.0 measured cannot be a gate — apply to
i18next, vue-i18n, svelte-i18n, react-intl, Lingui, Paraglide, Angular XLIFF and
the I18n Kit's shape, through the `i18n` DiagnosticsBus tool so squiggles, Action
Items and the Agent Port come free. No new rack device: a device costs the
53-count, a 42-character gloss in fifteen languages and a faceplate law, and buys
nothing a Tools row and the bus do not. Two find-sec-bugs findings in the fresh
code (an XXE detector that is intra-procedural — set the features on the factory
the parse reads, in the same method; a ReDoS-flagged call regex → a hand scanner)
are now the pre-empt list for any new parser. The harness scar this batch added:
a re-verify without `clean` re-copies the hand `Bundle.properties` over the
`@Messages`-merged one and fails ui on MissingResource — the v2.102.1 class; every
verdict is a CLEAN verify. And the scar that nearly shipped: a `git add -A` in
the main checkout swept 254 throwaway files — a walk's userdir, cache dir and
fixture under `scratchpad/`, never gitignored — into a docs commit and onto the
v2.176.0 PR with CI green on two lanes; a `git status` count in the sibling
worktree (190 where 0 was expected) is what caught it, the two commits were
rewritten without the sweep and force-pushed with lease before the gate could
merge, and `scratchpad/` is in `.gitignore` now. *A commit is what `git add`
saw, not what you meant; enumerate the paths.**

## 2026-09-17: v2.176.0

*Currency addendum 2026-09-17/18, at v2.176.0 — the overnight batch, built by
two worktree agents on one branch. (A) Starter racks by project kind:
`projectstudio.StarterRacks` decides from the same `ProjectKind` detection the
lanes use, and the New Project wizard's templates build their patches from the
SAME wirings, so a project created here and one opened from disk start identical
— the first cut compared a rack against its own patch and could not see a
silently missing cable, so a starter that names a jack that does not exist now
fails at mount by name. (B) Share…/Import… a rack as a file: the sender's home
rewritten to `~` (a home path is a username), a manifest BEFORE anything mounts
(unknown types, cable count, every command/path/address, how many devices arrive
at rest), armed/running flags off on import, Cancel the default, the mounted rack
unsaved work; walked live in the assembled app. (C) The jack audit: an agent read
every device's ports against its workflows and found nine mismatches — SCOPE
opening the LCD's URL instead of the cabled one (READY before URL, the LCD read on
the router thread), refusals silent on the patch bay, NEPTUNE's RUN replaying the
last button, STELLAR's ENABLE running the knob, four ids disagreeing with their
labels, CI export ordering over DATA cables, KVASIR explaining green runs — all
fixed behind one `CommandDevice.announceServing` helper, a `refuseLaunch` choke
point, a `RackIO` legacy-id alias table and fourteen mutants by name. Two laws
from the fold. **A pulse is not a verdict**: the first KVASIR guard suppressed
every high trigger and so killed "explain now" from a MASTER button and "explain
on save" from REFLEX; an existing behavioural test caught it, and
`Signal.trigger(boolean)` now carries an ok/fail note so a device can tell an OK
verdict from a bare pulse. **Message a paused agent with its own evidence**: the
rack agent stopped mid-proof "waiting for a notification" while its suite had
already finished on disk; reading its surefire reports and sending it the two
assertion lines plus the decision rule for each got it to a green verify in one
resume — a paused agent's state is in its worktree, not in its last sentence.
The i18n batch (D1/D2, v2.177.0) built in parallel in a second worktree from the
same base.*

## 2026-09-17: v2.175.0

*Currency addendum 2026-09-17, at v2.175.0 — a proof that fails at random is a
proof people re-run instead of read. The close gauntlet reported ten of eleven
modules after v2.174.0's update and blamed the release; the same bytes booted
eleven of eleven the next run. The fault was the harness's own stopwatch: it waits
for `update_tracking`, sleeps a fixed ten seconds and TERMs the updater, while the
headless `--update-all` CLI loops every ~6 s and each pass rewrites the modules in
ALPHABETICAL order — so the signal can arrive after a fresh pass has backed up
`apiclient`, the first module, and before it is written back. The victim being
alphabetical rather than arbitrary is exactly what made it read as a real defect
aimed at one module, and it is the tell worth remembering: when a flake always
names the same thing, ask what ORDER puts that thing first. The harness now
finishes an interrupted pass rather than judging a half-written image, and says
"the updater left N of 11" when it genuinely cannot. Also recorded from the same
session: a mutant that rewrites only a log message's prefix, while the gate reads a
phrase later in the same line, proves nothing — enumerate what the gate matches
before mutating it.*

## 2026-09-17: v2.174.0

*Currency addendum 2026-09-17, at v2.174.0 — a claim is only proven on the
platform it names, and only by the commit that ships. v2.172.0 said "macOS and
Windows" and was true on macOS alone: the Windows library was looked for at
`bin/jfxwebkit.dll` while a jlinked image carries `bin/javafx/jfxwebkit.dll`,
so the switch never armed there and nothing said so — every test passed against
a stand-in. It is fixed, an absent library on a known platform logs, and a
Windows CI job now links a real runtime and switches the path inside it. The
sharper lesson is about the pipeline, not the code: the fix was written, tested
and committed a day earlier, into the worktree branch v2.173.0 was already
merging from, AFTER that branch's PR had been opened — so it reached no PR and
no release, and nothing could tell, because the branch was green and the release
was green and the work simply was not in it. A commit made in a worktree once its
PR exists is invisible to the pipeline; the unit that proves a claim and the push
that carries it have to be the same one. Beside it, the gate stopped mistaking a
dead release for a slow one: it reads the run, re-runs a red one's failed jobs
once, and stops by name instead of sitting out a ninety-minute timer.*

## 2026-09-17: v2.173.0

*Currency addendum 2026-09-17, at v2.173.0 — check each platform in its own
fonts. The Linux check ran the release's exact Linux WebKit in a container and
found two things no macOS run could: no switch to turn, and width constants
measured on macOS fonts that were twenty pixels a word wrong on Linux's. Fitting
to the font fixed most of it; cross-validating the fit kept a tempting second
term out.*

## 2026-09-17: v2.172.0

*Currency addendum 2026-09-17, at v2.172.0 — read the engine before
estimating it. Seven releases repaired WebKit's simple text path from outside
because the dossier said WebKit never shapes. It can: OpenJFX's source starts the
port on the simple path with one static, and the complex path it bypasses was
wired all along (apart from a length suffix its glue appends). A walk of ordinary
page shapes — bold, fields, justified text — showed the estimates' ceiling; the
native source showed the switch; a hash-pinned call to WebKit's own setter turned
it. The lesson: when a workaround keeps needing calibration, re-read the thing
being worked around.*

## 2026-09-16: v2.171.0

*Currency addendum 2026-09-16, at v2.171.0 — the night after five language
checks. A shaped page cost twice an unshaped one per repaint; a cache brought it
back. The update-center gap that had been written down as "needs a reinstall"
closed with a helper process once somebody asked why a second JVM could not do
what the first was refused. Syriac and N'Ko stayed unjoined after shaping until
the fallback font's glyph codes were traced: a table built at first paint cannot
know the fonts later text will pull in. Calibration samples only come from what
is in the snapshot's viewport, which is why N'Ko once gave five and then
twenty-nine.*

## 2026-09-16: v2.169.0

*Currency addendum 2026-09-16, at v2.169.0 — calibrate in the instrument
that paints. The eight other Indic scripts were shaped correctly all along; their
widths were not. The first recalibration used JavaFX's Serif text, agreed with
itself, and photographed worse: WebKit's fonts are not Serif's, and v2.166.0's
own number had been chosen against a measure the bridge never takes. Logging
each word's measured and shaped width inside the Browser gave the shares that
held up in the pictures.*

## 2026-09-16: v2.168.0

*Currency addendum 2026-09-16, at v2.168.0 — the first fix that sounds right
is still a hypothesis. When long right-to-left lines lost their spaces, anchoring
each word at its own edge was the obvious cure; photographed, it was worse,
because every word measured short then ate the space beside it. The picture
chose the design (spaces absorb the error), and a trace of one paint call found
the second cause no reasoning would have: JavaFX draws a positioned run from
its first position, so a run starting left of zero shifted right.*

## 2026-09-16: v2.167.0

*Currency addendum 2026-09-16, at v2.167.0 — a check of two more languages
is a check of what they bring. Persian and Urdu share Arabic's script, so they
looked covered; photographed, they carried three things the Arabic pictures
never had: numbers (reversed since v2.165.0, in Arabic too), vowel marks
(offsets lost, advances read in logical order) and a Nastaliq font (more glyphs
than characters). The reference itself was wrong in one place: JavaFX's own
Text node paints a kasra above its letter on macOS, so the sign of y was
measured from a kasra, not copied from the layout.*

## 2026-09-16: v2.166.0

*Currency addendum 2026-09-16, at v2.166.0 — measure the estimate before
choosing it. The gap before an Arabic phrase was WebKit reserving isolated-form
widths; WebKit asks Java for one width per glyph with no context, so the answer
could only ever be an estimate. The first estimate (every letter at its medial
form) looked principled and overlapped its neighbours on screen; a ten-minute
calibration over real sentences showed medial forms run 4% narrow and isolated
33% wide, and picked, among blends that all land within a few pixels per word, the one that errs toward a sliver of space rather than an overlap. And
Hebrew was CHECKED before anything was built for it: it renders correctly
unshaped, so the shaper stays out of it.*

## 2026-09-16: v2.165.0

*Currency addendum 2026-09-16, at v2.165.0 — the ceiling that was an engine.
Ledger 99 went from "seen, not explained" to measured to closed in one
release. The measurement ladder is the lesson: a plain FX Label shaped the
text (so not the font), a standalone WebView did not (so not our embedding),
FX 24, 21 and 17 did not either (so not a recent regression, and reading the
source had suggested otherwise — the source was right about the switch and
wrong about the cause), and an agent logging the painted glyph IDs gave the
answer no reading could: plain glyphs, visual order. The fix lives where the
evidence pointed, one method rewritten in memory. Two laws. **A method
reference across packages checks the target's types at runtime, not compile
time** — the first in-app run died on a package-private return type javac had
accepted. **SpotBugs was right three times running** about a handle that can
rewrite any class; the answer was a one-shot handoff, not an exclusion.*

## 2026-09-16: v2.164.0

*Currency addendum 2026-09-16, at v2.164.0 — the pictures that needed a live
service. The last four English-only tutorial scenes (Docker Panel, Contract
Studio, a hit breakpoint, the DevTools pick) are DocsScenes now, and the forge
script starts what each needs for one run. Three laws. **A picture of a shared
resource shows a filtered view of it, never the resource**: the Docker Panel
lists every container on the daemon, so the app talks to a read-only proxy
that shows only `org.nmox.docs=1` containers — the privacy half and the
no-writes half are each a named test over the real script. **A live scene is
required, not best-effort**: one that never becomes ready is skipped and
named, because an empty table is not the picture. **A path the script and a
scene both spell is a second home**: the first English run lost the DevTools
picture to a 404 from exactly that, now gated. The pictures found a real
product flaw (Contract Studio's capped network combo wrapping its HTML face)
and a measured, unexplained one (the Browser paints Arabic unjoined, ledger
99). Fourteen languages × four, 56 references.*

## 2026-09-16: v2.163.0

*Currency addendum 2026-09-16, at v2.163.0 — the pictures that needed data, and the plate David photographed. Eight tutorial windows only mean something with data in them, and the forge could reach none of their writers, so each module stages its own scene behind `core.spi.DocsScene`. Three laws came out of it. **A type can be a different class one module over**: every module loads its own org.json, so a `JSONObject` crossing a module boundary is a linkage error the flat test classpath cannot raise — only JDK types cross. **A leash around a whole script hides why it was needed**: the outer timeout killed the log copy and report, and `| tail` reported exit 0 over it (v2.69.1, again). **A green rectangle test is not a picture**: the faceplate law found twelve devices, two were adjacency, and one layout (VITALS) was wrong until it was looked at. The pictures themselves found three product defects no gate saw — 75px grid columns, cut cards, an RTL header out of order. Ceiling: Docker Panel, Contract Studio, a hit breakpoint, the DevTools pick.*

## 2026-09-15: v2.162.0

*Currency addendum 2026-09-15, at v2.162.0 — the pictures that needed a
session. v2.161.0's ceiling was six staged shots, and the reason they were a
ceiling was that each needed a live state: a preset racked, cables on the rear,
a failed run explained. None of that needed a person. The product's own
templates, presets, recorder and accessible actions can produce every one, so
the forge stages them per language. The walk of the English run paid three
times before a single translation was painted: the rack showed "NO GRUNTFILE"
under a caption promising a parsed Gruntfile, the editor carried a balloon
about this machine's TypeScript 7, and KVASIR's refusal list missed its own
consent text, which would have photographed a refusal as a diagnosis. Then
two reruns chased a rack-drift theory until the kept boot log showed the rack
holding VERITAS, KVASIR and MONITOR the whole time: the forge had read a
three-line LCD through `getText()`, the single-line field, and seen blank
glass (`LcdDisplay.getShownText()` now reads what is painted). Log the state
you assert about before theorizing about why it is wrong. KVASIR
itself had answered a Hebrew IDE in English since the AI arc began; the prompt
now names the reader's language. Scar: `-rf :NMOX-Studio-app` assembles the app
from `~/.m2` for every other module, and a stale ui jar staged nothing while
`ui/target` was right — byte-check the cluster jar before a forge boot. Ceiling
now: the tutorials' live-external scenes (breakpoint, database, Docker, Anvil,
sprint history, Presentation Mode).*

## 2026-09-15: v2.161.0

*Currency addendum 2026-09-15, at v2.161.0 — the picture speaks the language.
David opened the Hebrew guide and its first illustration was an English
window: the l10n arc translated every word and left every screenshot the
English build's. The forge already painted windows without a screen and the
launcher already took `--locale`, so the fix was fourteen throwaway boots and
a keep-list; the two gates make a translated document's own-language shot a
law rather than a courtesy. Ceiling: the staged live shots (a real failure
explained, a flipped rack, a preset, seeded spaces) need the forge to stage
those states per language — the next forge unit. Lesson: a completion record
(l10n-completion.md) lists surfaces; a reader lists what they SAW, and the
picture beside the words is a surface.*

## 2026-09-15: v2.160.0

*Currency addendum 2026-09-15, at v2.160.0 — the debugger day reviewed. Four
releases of fresh code under the hostile lenses found two small hardenings in
the child-session relay (a declined offer said nothing a user could find; a
sentinel could match a malformed response) and one ceiling worth writing
down: the grandchild-on-a-child-link shape has only ever been answered by a
fake platform. The platform's own defect (ledger 98) is filed upstream as
apache/netbeans#9621, in their form. Lesson: a review that finds only
hardenings is still the review — the day's E2Es and walks had already done
the finding, which is what they are for.*

## 2026-09-15: v2.159.0

*Currency addendum 2026-09-15, at v2.159.0 — the window that shows what
v2.156.0 built. Three releases into the debugger's day the multi-session
feature was still invisible: the platform's debugger group opens Locals,
Call Stack and Breakpoints but declares Sessions closed, and the walk that
proved child sessions had opened that window by hand. The fix is a listener
on the session registry, not a layer override of a platform group file whose
precedence nobody vouched for: the window opens on a run's second session,
which is the one moment it earns its place. Lesson: after shipping a
capability, walk the SHOWING of it — a feature a user cannot see has not
shipped.*

## 2026-09-15: v2.158.0

*Currency addendum 2026-09-15, at v2.158.0 — the bug button. The platform's
Debug Main Project has been greyed for every web project since debugging
shipped; it now debugs the entry the toolchain's own contract names (the
`start` script's `node` target, `main`, `index.js`; Go's `main.go`), refusing
to guess where the contract is silent — a disabled row is honest, a guess
runs the wrong program. Ledger 51 was re-read against the code before being
built and its deferral held (no existing device can commit the lie), which is
the v1.26.0 rule: a deferral defended after re-reading is a decision.*

## 2026-09-15: v2.157.0

*Currency addendum 2026-09-15, at v2.157.0 — the debugger has a door a
keyboard can reach. The v2.156.0 walk could not right-click and had to seed a
menu shadow to start a session; the product had the same gap for every user
since v1.37.0. The fix is the platform's, not a new row: Debug ▸ Debug File
and ⇧⌘F5 enable through the project's `ActionProvider`, so `debug.single` is
now answered — the file goes through a `core.spi.DebugLauncher` facade to the
editor's trust-gated launch (the v1.46.0 soft-dependency idiom; tools still
carries no editor dependency). Lesson: when a walk needs a workaround to
reach a feature, the workaround is the next unit.*

## 2026-09-15: v2.156.0

*Currency addendum 2026-09-15, at v2.156.0 — the debugger follows a program's
children. Ledger 25 (Node children ran undebugged) and 39 (a page's Web
Workers sat paused) had waited since v1.37.0/v1.43.0 on "a platform DAP
client that accepts N sessions"; the RELEASE310 lsp-client already had one,
one request over — `attachedChildSession`, which the client answers by
dialing a port and opening a further session. `DapProxy` keeps the first
target spliced flat and offers every later `startDebugging` through that
door with a one-shot relay per target (bare `attach` → the target's
`launch`), so a fork, a worker thread, a browser worker and a worker's own
children each get a session named for their file; proven against the real
adapter (parent.js:3, child.js:2, worker.js:2 all hit) and real headless
Chrome (worker.js:2 in the worker's session). Lesson: a ledger entry that
waits on "a platform change" should be re-read against every platform
upgrade — the door opened with RELEASE310 (v2.35.0) and sat unnoticed for
120 releases. Before that: v2.154.0 (Contract Studio structs; ledgers 27, 86
and 36 closed by walking), v2.155.0 (the overnight ledger sweep — gutter
breakpoints, Mongo paging and Cancel, Watch over WebSocket, slither, Vyper)
and v2.155.1 (the walk's two finds — DB Studio's EDT freeze behind a
running query, slither's Vyper crash).*

## 2026-09-14: v2.153.1

*Currency addendum 2026-09-14, at v2.153.1 — the languages the arc closed
with were not the last ones. v2.148.0 made the window run right to left
before any right-to-left language shipped (Swing takes no direction from the
locale, measured), v2.150.0 gave each translation its own language's
conventions (`docs/i18n/conventions.md`), and Hebrew (v2.151.0) and Egyptian
Arabic (v2.152.0) took the product to fifteen languages, Arabic with the
Western digits a developer retypes. v2.153.0 translated the 21 tutorials into
every language; the translators, briefed to take names only from the shipped
bundles, found thirteen wrong English sentences, an English Standup report,
and one word for two windows in three languages, and `DocsMenuDoorsTest` now
holds every document to its own language's menu bar. v2.149.0 and v2.150.1 were
the release tooling's second homes: the cask generator and a hand bundle the
build double-encoded. v2.153.1 is a currency pass: CLAUDE.md carried its status
history three times over and a passage cut mid-word since v2.106.0, and five
ledger entries (4, 6, 24, 29, 33) read as open work that had been closed or
decided. What is still open is the ledger's own list, now honest: the owner's
calls are ledger 86 (official signing, v3.0), 96(b)/(c) (the Browser's home
page, the Tools menu split), the Agent Port execution dossier (F4), and
competitive-lens R4/R5.*

## 2026-09-13: v2.147.0

*Currency addendum 2026-09-13, at v2.147.0 — THE i18n/l10n ARC IS CLOSED,
and the record that closes it is docs/engineering/l10n-completion.md: every
covered surface with the gate that holds it, every ceiling with its
measurement. The closing walk found two defects nine gates called clean, both
because a gate's population was a SHAPE rather than the thing it was about.
Under it, at v2.146.0 — the popup census's population,
in the first dated section below: twelve mimes chosen by hand were a sample,
and the cluster's own layers name eighty-four. Widening it found four more
English rows and corrected one of v2.145.0's own ledger entries. Under it, at
v2.145.0 — the rows a RIGHT-CLICK paints,
in the first dated section below: the menu bar can be read live by process id
and a context menu cannot, so this release built an instrument that asks the
platform to BUILD the popup and reads what it would show. Under it, at
v2.144.0 — the menu rows a parser CANNOT
enumerate, in the first dated section below: their names are `NbBundle` lookups
inside the action classes, so a walk of a translated build is the only thing
that finds them and a grep for a shipped value equal to the English label is
the only thing that places them. The walk also read v2.143.0's work: two File
rows painting the ampersand itself (the mnemonic must MIRROR English, never be
invented), two of this release's own keys proved wrong on screen, and a
mnemonic collision that neither gate could see because each held half the
population. Under it, at v2.143.0 — the menu bar's own rows, a population
that CAN be derived, in the first dated section below. Under it, four more platform
dialogs walked and translated, with a ledger for the ones that are not.
Under it, the two dialogs the release before that owed a walk. Under that,
the RCP-idiom audit and the module descriptor. Under that, the filter that hid what the picture showed. Under that, a door's name is not
one key, in
the first dated section below. Under it, the value no gate was reading is
the first dated section below. Under it, the second home the arc review
itself left behind is the first dated section below. Under it, the arc review
of the three
catalogue releases opens the dated sections below: the fallback that cost
most on the majority path, and two finds inside the review's own work.
Under it, the catalogue-prose CENSUS: after three releases finding the same
defect in three places, the fourth search became a population. Under it,
the learning catalogue in twelve languages closes ledger 97;
under it the l10n completeness inventory that scoped it. The inventory
opens with what "100%" actually means, measured: what "100%" actually means, measured, with
the one population too large to fake named at its size. Below it, at v2.130.0 — four dated sections below open
the day, all four from one German walk: seed data speaking English below the
l10n gates, the narrow-pane budget gate that was never measuring English (and
then measured its own decoding), the Agent Port disclosure showing its own tags (two laws pulling
against each other, and three corrections that made its class gate honest),
and the dialog-chrome release
(v2.127.0): the platform's dialog buttons in twelve languages, and the walk
lesson that a fix aims at a SINK, which only the surface can confirm. Below it, at v2.124.0 — the walk arc (v2.119.0–v2.123.0)
is written up in the dated section below; a sibling session shipped the
coherence pass (v2.118.0) alongside it. Earlier, 2026-09-10, at v2.117.0 — the night shift ran to TWELVE
releases, closed by the walk it owed: the assembled app booted with
`user.language=zh user.country=TW` and no `--locale` comes up Chinese, tabs
and toolbars and balloons, zero SEVERE — and DB Studio's history pane reads
下午11:14, so the display clock followed the reader too. A lookup is not a
product; the boot is what proves it. The method note worth keeping: FEEDING HOSTILE UNICODE TO THE
NEWEST PURE CORE found a 900-release-old bug in the language least able to
report it — `words("cafe 😀 Übersetzung टास्क")` came back with three
one-letter Devanagari tokens, and nothing in nine hundred releases had asked.
The same probe over Numbers, Clocks and Collate came back CLEAN (NaN and
Infinity render honestly, epoch extremes do not throw, Collate is null-safe),
which is what makes the one find worth trusting. Earlier in the shift it ran
to SEVEN
releases (v2.104.0 through v2.112.0): the half of internationalization that
is not words (Clocks, Collate, Numbers, accent folding), then the user guide
finished in all thirteen languages, then the two properties that were true
and unheld (the system locale reaches the bundles on its own; search folding
is normalization-insensitive). Three things the shift found about its own
work rather than about the product: a gate can pass on a stale build artifact
(the reach gate asserted against a cluster that only exists after `package`),
a CI lane that fails where two others pass is worth reading as a defect before
a flake (the Agent Port's stream cap was a real check-then-act race), and a
hypothesis is cheaper to measure than to argue (Swing wraps CJK between
ideographs, so the width-bounded dialogs were clean in Chinese all along). Earlier:
v2.100.1 — the l10n arc closed out
(v2.96.0–v2.100.1; see the dated addenda below). Written 2026-09-06 at
v2.95.0, after two lenses, one
editor day, the senior-RCP and PM passes, the night the pipeline moved
in-repo, the keyboard day, and the day shift that walked the rack by
accessibility (v2.44.0–v2.75.0, ~48 releases in seven days). **The
competitive lens** (docs/engineering/competitive-lens.md — a rival's
relief list kept as a living backlog: R1 Edit with ORACLE, R2 Go to
Symbol, R3 the Tests window, R6 Pull Requests + Draft Commit Message,
R7 minimap AND sticky scroll, R4 on-demand ghost text, R6 review
threads + checkout (v2.62.0) — six of seven relief items closed or
partial, R5 remote dev honestly open); **the senior-RCP pass**
(v2.63.0 — every thread a named daemon by construction, ORACLE prefs
userdir-scoped, nine dead exports withdrawn, the return-type export law);
**the product manager's pass** (v2.64.0 — What's New in the product
from the bundled CHANGELOG, Report a Problem… with a redacted bounded
log tail the user submits, Keyboard Shortcuts… derived from the running
keymap); **the PM passes continued** (v2.64.1 the review — first-boot
UI belongs on the platform's @OnShowing hook, never a tab's showing;
v2.65.0 Report a Problem carries the rack's last failed run; v2.66.0 a
Getting Started column that ticks itself from the product's own
records, no telemetry); **the
futures lens** (docs/engineering/futures-2031.md — six bets each paying
today: WIT citizenship, the everyday-2031 JS and CSS vocabularies,
import maps, and F4 the Agent Port — a complete read-only MCP server
with tools/resources/prompts, structured output under declared schemas,
a build-failing read-only ledger); **the token faces** in Contract
Studio (ERC-20/721/1155 detection, Balance of…, Inspect tx…, History…,
mainnet-walked); and **today's editor day** (below). The rhythm changed
after David's "all our time waiting on gates": worktrees pipelined
branch-atop-branch, batch units per gate, background chains that
verify→ship→gate→post-ship unattended. Standing counts: 53 devices,
87 grammars, 93 learning spaces, 60 manifests. The previous currency
addendum follows.*

## 2026-09-13 — the arc closes with a walk (v2.147.0)

Nine gates said the thirteen languages were complete. The closing walk —
twelve windows of a Hindi build, painted by the product's own forge and read by
a person — found two things they could not see, and in both cases the reason
was the same: **a gate's population was defined by a shape, not by the thing
the gate is about.**

**The shelf headings.** `Run & Automate` and `Build & Verify` sat in English
over cards whose every word has been translated since v2.132.0.
`CatalogueProseLedgerTest` exists precisely to enumerate display-carrying enums
and force a decision on each; it keyed its census by FILE. `DeviceType.java`
holds two catalogues — the 53 device literals and a nested `PaletteCategory`
whose seven constants are those headings — so the file's verdict, which is true
about the devices, silently covered an enum it never mentioned. The fix is one
line of population: key per ENUM, `File.java#Enum`. It found the hidden
catalogue immediately, and the census floor now names both halves so the two can
never merge again.

**The Services door.** DB Studio's tree root read `Dienste`, `Servicios`,
`Serviços`, `服务` — for a window that says `Services` in every build, because
the NetBeans Platform ships no UI localization (measured: every non-English
bundle in the cluster belongs to a third party). That is v2.118.0's wayfinding
class exactly, and `WayfindingVocabularyTest` has a rule for it. The rule ran
over a population of *strings containing the menu arrow* — because when it was
written, every known instance was a menu path. A tree root names a door with no
arrow. Freed from the arrow, the rule named **66 values across 11 keys and 12
languages**: every sentence pointing at Output or Services with the door
renamed. All repaired, and the ordinary words deliberately untouched — Spanish
still says `salida` for an exit code, because that one is not a window.

**And the lesson that nearly escaped.** The first fix was to add `Services` to
the gate's list of untranslated windows. It read like a fix. The mutant that
renamed the door back **survived** — the list was consulted only inside the
arrow population, so the entry changed nothing. Only widening the population
made the mutant die by name. *A gate change that has not killed a mutant has
not been shown to gate anything*, and the mutation protocol is what separates
the two.

**The record.** `docs/engineering/l10n-completion.md` states what thirteen-
language support covers, with the gate that holds each surface, and every
ceiling with the measurement behind it: the 1.57M characters of tutorial prose
with its slot open, the platform's own absent localization, the update
catalog's DTD, the faceplate decision, the restart limit on the menu bar, the
macOS `AppleLanguages` refusal, and the five mimes whose context-menu rows no
file can reach. Done is a claim with evidence, not the absence of a next idea.

## 2026-09-13 — the sample that wore a population's clothes (v2.146.0)

v2.145.0 built the instrument and then pointed it by hand. `PopupCensus` read
twelve mimes — the ones a web IDE opens most — found 23 English rows, translated
them, and the re-census read zero. Every number in that release is true. The
claim around them was not: twelve mimes is a sample, and a sample can only ever
say what it sampled.

The layer says otherwise, and the layer can be parsed. Every
`Editors/<mime>/Popup` folder in the assembled cluster is enumerable, and **84
mimes add rows beyond the root**. That is the same correction v2.143.0 made for
the menu bar the day after v2.142.0's hand-kept dialog ledger: *derive the
population from the generated artifact*. It was owed here and not paid.

**Widening it cost four rows and bought one correction.** The four: the
platform's Run/Debug Focused Test Method (`text/x-java`), `Check DTD`
(`text/x-dtd`), and `View` (`text/xhtml`). The first three are ordinary
translation, each taking wording the product already speaks — the test rows from
our own `nmox-run-focused-test`, the DTD row from its `Check XML` sibling, so one
idea keeps one name.

The fourth is the release. `text/xhtml` painted `View` in English while
`text/xml` painted `देखें` — the same word, in the same build, from the same
census. The shadow explains it:
`/Actions/System/org-openide-actions-ViewAction.instance` declares

    displayName = org/openide/awt/Bundle#View

so xhtml reads openide-**AWT**'s bundle, and v2.145.0's ledger had recorded
openide-**ACTIONS**' `View`. That key is not wrong — it exists with exactly that
English, and `text/xml` really does paint it — which is precisely why nothing
caught this: the ledger's existence law asks whether the recorded key still says
what the ledger claims, and it did. A row can be recorded, checked, overlaid and
green, and still not be the row on screen. *One word, two mimes, two bundles;
only the surface says which.*

**And the census corrected the layer.** Predicting from the layer alone, two
mimes looked unreachable — `text/x-less` and `text/x-scss`, whose extensions
css-prep claims first (v1.230.0). Running the resolver measured **five**: `.dtd`
resolves to our own `text/x-dtd` grammar rather than the platform's
`application/xml-dtd`, `.env` to `text/x-properties`, `.markdown` to
`text/markdown`. Those five carry popup registrations that can never paint, in
any language. They are recorded with the mime each loses to, because a mime with
no reachable file is not covered and must not be counted as covered. *The layer
says a popup exists; only the running resolver says whether a file can reach
it.*

**`popup-mimes.txt` is the population**, in three buckets — 75 DERIVED (the
layer's own `MIMEResolver` attrs give the extension), 4 NAMED (recognised by
name: `Dockerfile`, `.component.html`, and two whose resolvers ship as
serialized bytes), 5 UNREACHABLE — and every non-derived entry carries a reason
a person can disagree with. The gate re-derives the same set from the cluster on
every build and holds the ledger equal to it in both directions: a mime the
layer gives a popup and the ledger does not name fails by name; a ledger row the
layer no longer backs fails by name. After this, a platform upgrade that gives a
new mime a context menu cannot ship an English row quietly — which is the
property twelve hand-picked mimes could never provide, no matter how carefully
they were picked.

Four mutants by name. Re-censused across all 81 reachable mimes: zero English.

## 2026-09-12 — the menu you cannot open (v2.145.0)

Two releases closed the menu bar with two different instruments. The rows the
layer declares could be ENUMERATED: a parser reads the assembled application's
own layers and the population is derived, so `MenuRowsSpeakTest` owns it. The
rows named inside action code could not, so a walk of a Hindi build read the
live menu bar through the accessibility API — `System Events`, by process id —
and a grep for a shipped value equal to the English label placed each one.

Neither instrument reaches a CONTEXT menu. The accessibility API hands back a
menu bar's rows because the menu bar is always there; a popup over a
Swing-painted editor pane exists only while a right-click holds it open, and a
right-click on painted Java content is the one gesture this automation has
never been able to deliver (recorded since v2.87.0, when Copy as Markdown got
an Edit-menu registration precisely so it could be walked). So every row a
right-click paints was unprovable — and unprovable is exactly where English
survives a whole arc of translation.

**The instrument.** Recon first, and the platform answered it: the editor's
popup is not special machinery. `BaseKit.BuildPopupMenuAction` is an ordinary
editor action, and its `createPopupMenu(JTextComponent)` returns the menu it
would show. Called reflectively — the method is not public, and the class is
in `editor-lib`, which the pane's own loader (`openide.text`) cannot see, so
the classloader has to come from `Lookup.getDefault().lookup(ClassLoader.class)`,
the v2.67.0 lesson in a new costume — it yields the real menu: every row, in
order, at every depth, with no gesture at all.

`PopupCensus` arms on `-J-Dnmox.popup.census=<file>`, beside the docs forge's
other shot switches. It opens one file per mime, asks the kit for its popup,
and writes `MIME|` and `ROW|` lines. Getting there took four wrong turns, and
the one that mattered was the last: rather than guess again at why the menu
came back null, the census started recording WHY, and the diagnostic named the
real cause verbatim — `ClassNotFoundException: org.netbeans.editor.Utilities
starting from ModuleCL[org.openide.text]`. *A guess costs a build; a
diagnostic costs a line.*

**What it found.** First run, Hindi, twelve mimes: 23 English rows. All 46
keys behind them are overlaid now — 552 values in twelve languages across
nineteen platform packages, with Navigate/Refactor/Tools taken verbatim from
the menu-bar overlays rather than re-translated, because one idea gets one
name (v2.118.0). A rebuild and a second census read zero English rows.

**The instrument corrected the guess twice, after the guess was written.** The
fold family paints the bare action id (`collapse-all-folds`) in a popup while
the menu bar paints the `_menu_text` sibling, so translating the sibling alone
left the popup English. And `Go to Declaration` paints a FOURTH spelling of
one action's name — `goto-declaration-trimmed`, beside the menu-bar text, the
keymap-sheet id and the main-menu item. That is the painted-key lesson at a
new depth: *an overlay covers a bundle, not a surface, and only the surface
says which key it reads.*

**The gate is the ledger's, not the census's.** `PopupRowsSpeakTest` takes the
`CodeNamedMenuRowsTest` shape: a hand-kept population cannot prove itself
complete, so it does not pretend to — every claim in it is checked against the
cluster this build assembled. The recorded key still exists in its shipped jar
saying exactly what the ledger records (so a platform upgrade that renames a
key or rewords a label fails the build instead of quietly shipping a
translation the popup will never read), every key is overlaid in all twelve
languages, no value invents a mnemonic English does not assign, no value
carries a straight apostrophe. Four mutants die by name.

**Two gates caught this release's own author**, and they are worth separating.
`DaemonThreadGateTest` was simply right: the census started its background
thread with a bare `new Thread`, and every thread in this product is
constructed through `core.util.Threads`. `PopupTargetGateTest` was not — it
named the census as a popup site acting on a stale selection, and the census
has no selection to be stale. The call it saw was
`setComponentPopupMenu(null)`, which the census makes between mimes so its
fallback read cannot return the PREVIOUS file's menu. A clear installs no
menu: there is no trigger to open it and nothing to target, so the property
the gate enforces is not merely satisfied, it is inapplicable. The gate strips
null clears before it counts now, and a mutant proves it still bites on a real
install. *A gate reads a shape; when the shape and the law disagree, the law
is what the gate is for.*

## 2026-09-12 — a name that lives in code (v2.144.0)

v2.143.0 could DERIVE its population: a menu row is a `Menu/**.shadow` and the
action it points at declares a `displayName`, so a parser reads the whole set.
The rest of the menu bar declares nothing. Those rows are named by `NbBundle`
lookups inside the action classes, and no census reaches them — a WALK of a
translated build finds them, and a grep for a shipped bundle value equal to the
English label places them. 111 keys across 88 rows, 1,332 values in twelve
languages, and the platform menu bar is closed.

**What the English values settled.** Where a module holds two honest names for
one action — the menu item and the Keyboard Shortcuts sheet read different keys
— the English tells you which the menu paints: it is the one carrying the
mnemonic. Both are translated, because leaving one behind gives a single action
two names, which is the v2.118.0 defect at the scale of a keystroke. And the
mnemonic MIRRORS English rather than being invented: the platform's own English
menus assign letters without colliding, so inheriting the letter inherits the
property, where inventing 75 more would have to dodge the 80 already placed.

**The walk read the previous release too.** Two File rows painted the marker
itself — `…(&P)` on screen — because those two are built by code that never
calls the platform's mnemonic helper, and because their English assigns no
accelerator while v2.143.0 had invented one. The fix is the class, not the two
rows: fifteen invented letters dropped, one English letter restored, and
`MenuRowsSpeakTest` fails on an invented one from now on.

**Two of this release's own keys were wrong, and only the screen could say so.**
Palette and Navigator went through a whole build translated and still English,
because the Tools row reads `Menu/Tools/PaletteManager` and the Window row reads
`LBL_Action`. A grep by value lists the candidates; it cannot rank them.

**A collision neither gate could see.** Two View rows both read `(T)` in Hindi
while `MenuRowsSpeakTest` was green, because its population is derived and the
other row is not in it. Splitting a law across two populations is the same
mistake as splitting a fact across two homes: the mnemonic laws now read this
release's ledger alongside the derived rows.

**The gate is a ledger.** `CodeNamedMenuRowsTest` follows
`PlatformDialogLedgerTest`: a hand-kept population cannot prove itself
complete — a row nobody has walked is simply absent — but every claim in it is
checked against the cluster the build just assembled. The key must still exist
saying exactly what the ledger records, so a platform upgrade that renames a key
or rewords a label fails the build instead of quietly shipping a translation
nothing reads.

**Two scars from the release's own work, both worth keeping.**

- *A format you can read is not a format you have decoded.* These overlays ship
  as escaped ASCII, so reading a line raw makes the character after an ampersand
  a backslash. The first seeding of claimed letters collected `\` for every
  Cyrillic and Devanagari row and concluded the menus were empty; the gate then
  named 53 collisions.
- *A ranking is not a reading.* The first placement pass scored candidate keys
  and got several wrong in ways only a person reading the list catches — Move Up
  landed on a database dialog's button, Save As on the Output window's toolbar.
  Every row in the ledger is now decided by hand against the menu shadow that
  produces it.

**Recorded, not changed.** `Git`, `IRC`, `Docker`, `Markdown` and `Agent Port
(MCP)` stay as they are: names, not prose. Four Window submenu headings and the
rows above are now translated, so the only English left in the bar is those
names.

## 2026-09-12 — a menu row can be enumerated (v2.143.0)

The previous release's ledger opened with an apology: this population cannot
be derived, because a dialog is whatever an action decides to show. The menu
bar is the opposite, and that is the whole reason to go there next. Every row
is a `Menu/**.shadow` in the assembled application's own layers, pointing at
an action whose display name is a bundle key — so the gate can own the
population, and a platform module added tomorrow fails the build until its
rows are translated.

Derived, it found 80 visible platform rows of which **77 had never been
translated**. v2.97.0 overlaid the menu bar's top-level names and nothing ever
went inside them; a Hindi build has shown फ़ाइल and संपादन over English
contents since the day thirteen languages shipped. The three exceptions were
Plugins, Templates and Check for Updates, picked up by the dialog work of the
last two releases — which is itself a small sign the arc is converging.

**The layer's `displayName` is a fallback.** After translating
`toggle-line-numbers`, the key the LAYER declares for that View row, the menu
still read `Show Line Numbers`. Where the action is a real class carrying its
own name, the menu paints a different key entirely
(`toggle-line-numbers_menu_text`). *Translating the key a surface DECLARES is
not translating the key it PAINTS.* This is v2.142.0's Rename finding one
layer deeper: there the two keys sat in one bundle, here they sit on two sides
of the layer/runtime boundary. A row has a modelled painted key now; the gate
requires that one, and the mnemonic belongs to it.

**A generator that writes a file deletes what it did not know about.** Eight
of these forty packages already carried overlays written by hand in earlier
releases — the toolbar's own keys live in the same bundle as the menu rows —
and the first cut of the generator wrote each file rather than merging into
it. It destroyed **1,224 existing translated values**. `ToolbarOverlayGateTest`
failed in the clean verify and named it. The generator merges now and a
hand-written value wins over a generated one, which is the right precedence:
the generated text is a default, the hand-written text is a decision.

**And the correction, which is the most useful part of this release.** Between
those two findings, the live menu bar read `Run` and `Debug` in English
between translated neighbours. I recorded that as two top-level menus the
v2.97.0 overlay had missed, found the keys, wrote new translations, and
watched them appear. All of it was wrong: `Menu/BuildProject` and
`Menu/RunProject` had been translated for releases, and **the generator had
just deleted them**. The walk was faithfully reporting a regression I had
caused seconds earlier, and I read it as a platform gap without running
`git show HEAD:` on the file. The original words are back.

*A walk tells you what the screen says, not whose fault it is.* When a walk
finds something missing in an area you have just touched, the first suspect is
your own change, and the check costs one command. The house already knew the
shape of this — v2.128.0's "a stale compile faked two dead mutants" is the
same error in the other direction — but this is the first time the
instrument's honesty was used as evidence for a conclusion it did not support.

**The gate's own scar.** `MenuRowsSpeakTest` first read the layers with a
regex and found 20 rows of 80: the layer writer orders attributes as it likes,
and `<attr bundlevalue=… name=…>` is as valid as the other way round. That is
precisely the v2.118.0 finding — an assumed layer attribute order — recommitted
by someone who had read the note. It parses XML now, and carries a measured
population floor so a broken derivation fails loudly instead of passing on a
handful of rows. The lesson is not "use a parser": it is that a scar you have
read is not a scar you have learned, and only a gate that counts the
population protects you.

**A gap a user found by looking.** David read `NMOX Studio 1.0` in the Welcome
footer of a build made for him and asked why, with v2 out. The answer is
correct and deliberate — the committed value is the dev sentinel that keeps
source builds out of the update check (v1.47.0), and the three release jobs
stamp the real version from the tag — but proving it meant downloading a
published asset by hand. Every other version claim here is gate-held; that one
was not. `BrandingVersionStampTest` pins the sentinel and requires all three
platform jobs to stamp that file and that key.

**Recorded and measured**: roughly sixty more rows remain English, and they
are not derivable — their names live in Java code rather than the layer, so
only a walk finds them and only a grep by VALUE places them, with several
ambiguous because the same English appears in more than one module. That is
the next unit.

## 2026-09-12 — the dialog where you ask for your language (v2.142.0)

The previous release ended with an honest list of what i18n still lacked,
and the first item was a long tail of platform dialogs nobody had
photographed. The instrument for photographing them had just been built, so
the next unit picked itself.

**Four dialogs, chosen for how often a web developer opens them**: Options
(Tools ▸ Options, which is where this product puts its own Language list),
Go to File, Find in Projects, and the Templates manager. All four came back
from a Hindi build English from title to button. The Options one is the
sharpest: *the surface a reader uses to ASK for their language greeted them
in English* — a category strip reading `General / Editor / Fonts & Colors /
Keymap`, and under it `Web Browser`, `Proxy Settings`, `Test connection`,
`Export…`, `Import…`, `Apply`.

**The class is v2.141.0's, and one detail settles it.** `OK` has been
overlaid in twelve languages since v2.127.0 — and the Options dialog and Go
to File painted it in English anyway, because each builds its own button row
from its own key (`CTL_OK`, `CTL_Open`). The shared message-dialog buttons
only reach dialogs that use them. *An overlay covers a bundle, not a
surface: two dialogs can show the same word and read it from different
homes.* The cure kept one spelling — the generator READS `OK` out of the
v2.127.0 overlay instead of authoring it twice, so the word cannot drift.

**The discipline is the whole release.** The General panel's bundle holds
over two hundred keys and paints eleven of them; the rest are Java package
views, code folding, Mozilla and Internet Explorer, and usage statistics for
"the NetBeans IDE". Only what the photograph showed is overlaid. Translating
the other two hundred would be work with no surface, and worse, it would
claim a coverage the product does not have.

**The same lesson arrived three more times inside the release**, and each
time the SECOND photograph is what found it. After every LABEL on the Find in
Projects form was translated, two English words remained: `Literal` in the
Match combo and `Open Projects` in the Scope combo. A combo's MODEL lives
wherever its provider lives, not with the form that displays it — the match
types in `org/netbeans/api/search` (a different package of the same jar), the
scopes in a utilities module entirely. The browser combo on the General panel
was the same shape, one module over. And the Templates manager kept an
English `Rename` beside nine translated buttons, because that one bundle
carries the word twice — `Action_Rename` for the popup action,
`BTN_TemplatesPanel_RenameButton` for the button — and the overlay had landed
on the key a reader never sees. *Translating a form is not translating what
the form shows, and a bundle holding the same word twice will let you
translate the wrong one.* Re-walking after a fix is not a formality; it is
where three of this release's finds came from.

**The ledger, and what it honestly cannot do.** `PlatformDialogLedgerTest`
is the census shape of v2.134.0 applied to dialogs, with one difference
written at the top of the file: **this population cannot be derived.** There
is no list of "dialogs" in the cluster — a dialog is whatever some action
decides to show, and only a walk can tell you what it paints. So the ledger
is hand-kept, and every claim it makes is checked instead: each action id
still resolves in the assembled cluster's own layers (a platform rename
fails the build rather than silently orphaning a row), each OVERLAID row
really carries twelve locale files, and each RECORDED row gives a reason
long enough to disagree with. That is the honest half of an underivable
population, and it is what lets the next walk extend a written census rather
than starting the search again.

**Recorded rather than translated**, each with its reason in the ledger: the
Advanced Proxy dialog behind Options ▸ General ▸ More… (opened by a BUTTON,
and the forge drives actions — reaching it needs an instrument that can
press a named button first, so the panel stays English rather than being
translated unseen); the interiors of the Editor, Fonts and Colors and Keymap
panels (several hundred keys each, whose category NAMES are now translated
so the strip reads right); and Go to Type, which was not photographed this
shift, so nothing is claimed about it.

**The gate's own correction.** `DialogChromeOverlayGateTest` resolved its
platform jars against `platform/modules`, and these modules ship across the
platform and IDE clusters — so the gate failed on the very overlays it was
being widened to hold. It finds a jar by name anywhere in the assembled
application now. Two overlays carry an empty must-differ list with the
reason written in place: `Editor` is the word in German, Spanish,
Portuguese, Indonesian and Filipino, and `Team` is the German word.

## 2026-09-12 — the dialog the walk could not reach (v2.141.0)

v2.140.0 changed what the Plugin Manager and About ▸ Details show and said,
honestly, that it had not seen either running: both are modal dialogs, the
DocsShots forge photographs the windows and the three dialogs in its docs
map, and `--modules --list` turned out to print no display names. "Keep
going" made that the next unit, and the order of work is the lesson:
**teach the instrument first, then read the picture, then fix what it
shows.**

**The instrument.** The forge's dialog map is the docs' own — every entry
must be referenced by a tutorial — so a walk-only shot needed a different
door: `-J-Dnmox.shots.dialogs=Category/id=file.png[#tab=N][#find=text]`
appends dialogs to the queue for one run without touching the map. `#tab=`
selects a tab of the dialog's first tabbed pane before the settle (the
Plugin Manager opens on Updates); `#find=` selects the first table row
whose text contains the words, after the settle, because the Plugin
Manager fills its table asynchronously. The first cut of the finder
compared `String.valueOf(cell)` and selected nothing: the cells are model
objects whose `toString` is a class name. It reads what the renderer
PAINTS now — *a table shows what its renderer returns, not what its model
holds*, the same distinction as v1.311.0's renderer sweep from the other
side — and only in a SHOWING table, because the Plugin Manager holds one
table per tab and the first one in the component tree belongs to the hidden
Updates tab (the second correction; the photograph with our own row in it
took three). The walker itself joined the root pom's pure-Swing coverage
exclusions with its reason: it runs only inside a booted window system,
and its parsers stay measured.

**The picture.** In a Hindi build, the Plugin Manager was English from
tab to button — and so were Close and Help, which v2.127.0 had translated
for every OTHER dialog, because this one paints its own buttons from the
`autoupdate-ui` bundle rather than NbPresenter's. The About dialog showed
the platform's `Product Version` / `Java` / `Runtime` / `System` / `User
directory` labels in English above our own paragraph, also in English.
And the paragraph read "the web developers studio": `developer's` is
inside a MessageFormat pattern, so the ASCII apostrophe opened a quote that
swallowed the rest of the sentence's punctuation — the v2.98.0 hazard, in
English, in the one sentence the product says about itself, since the
paragraph shipped. The picture found an English defect while looking for a
Hindi one.

**The fix is the v2.127.0 recipe, one family over.** Grep the cluster for
the VALUE on screen, find the bundle that owns it, overlay it in the
branding+locale slot: `autoupdate-ui`'s two bundles (89 keys) and
`core/ui` (11 keys), twelve languages each, 1,200 values authored with the
house vocabulary — Close and Help exactly as the dialog overlay spells
them, Name/Version/Category as our own bundles do (a census over the
shipped bundles gave the spellings). The About overlays leave out the
platform's font-family list because its quoted names are MessageFormat
quotes; the English paragraph gets U+2019; the no-updates line names NMOX
Studio instead of "NetBeans IDE".

**The gate found two things on its first run, both true.** German spells
Name as `Name`, and six of the twelve languages borrow `Plugins` as it is —
"equals the platform's English value" is evidence, not proof (v2.127.0),
and both are blessed in writing. The gate's MessageFormat pass had
formatted every value with two arguments; the About panel's
`LBL_description` takes eleven, so the pass now fills twelve slots and an
unresolved placeholder means a typo. And the mutation proofs re-taught the
v2.128.0 law within the hour: `surefire:test` on an edited gate ran the OLD
class and reported the OLD failure — `test-compile` first, always.

**Measured ceilings, recorded rather than fixed.** The platform's own
module rows (`Git`, `IDE Platform`, `Database`) stay English in every
language: the NetBeans Platform ships no UI localization (v2.101.1's
measurement, holding). And the update catalog cannot name a module per
language: the `autoupdate-catalog-2_8.dtd` the platform ships has no
per-language element, the catalog parser's vocabulary has none, and
`UpdateItem.createLocalization` is a separate NBM kind for DISTRIBUTING
translations, not for naming a row — so an incoming update is named from
the catalog's single `OpenIDE-Module-Name`, the bundle's English since
v2.140.0. Checked before it was called a gap.

## 2026-09-12 — the idiom nobody had finished (v2.140.0)

David's ask, with Fable on the shift: *take one last look at both i18n and
l10n, make sure we're doing both the idiomatic way for NetBeans RCP, finish
anything unfinished.* The audit is a checklist against the platform's own
mechanisms, and it is worth writing down what came back CLEAN before what
did not, because the clean list is the map a future audit starts from:

- **Strings a class owns** ride `@NbBundle.Messages` and the generated
  `Bundle.java` accessors; **packages with dozens of call sites** keep a
  hand-written `Bundle.properties` and `NbBundle.getMessage` (v2.102.1's
  rule — mixing the two in one package is what produced a bogus
  MissingResource during a mutation proof).
- **Layer display names** are `bundlevalue:` keys; `@TopComponent.Registration`
  and `@ActionRegistration` take their `displayName` from the bundle with the
  `#Key` form; `CTL_<window id>` is the window-name convention the live
  language switch walks (v2.103.0).
- **The platform's own strings** are overlaid in the branding+locale slot
  (`<jar>_nmoxstudio_<lang>.jar`), which `NbBundle.getLocalizingSuffixes`
  searches FIRST — the documented Maven path (v2.102.1), and the reason a
  product decision like `&Запустити` belongs there rather than in a patched
  platform jar.
- **Bundle siblings are named for a language, never a country**, so
  Taiwan and Quebec land on their own language (v2.111.0); an absent key
  falls back to English, the bundle's own parent.

**The one that was not finished: the module descriptor.** The Plugin
Manager, the update dialog and Help ▸ About ▸ Details read
`OpenIDE-Module-Name`, `-Short-Description`, `-Long-Description` and
`-Display-Category`, and the RCP idiom is one manifest line —
`OpenIDE-Module-Localizing-Bundle` — pointing at a bundle whose
`Bundle_<lang>` siblings localize them. The census over our eleven modules:
ten declared no such line, so the nbm plugin burned the pom's `<name>` and
`<description>` into the manifest and a Hindi Plugin Manager listed eleven
English rows; the editor was the exception that proved nobody had checked,
carrying twelve translated descriptors since v2.97.0 that nothing could
reach because its manifest never named the bundle; branding's bundle had
the four keys commented out, so the update dialog has read
`NMOX-Studio-branding` with a `<undefined>` description since the update
center shipped in v1.51.0. And `LocaleBundleParityTest` had been told to
STRIP these four keys before comparing, with a comment calling them "a rule
only one module could break". *A gate that excludes a family has decided
the family does not count* — the exclusion is where the audit should have
started, because it is the one place the product wrote down that it knew.

The fix is the idiom, finished: every module declares the bundle and carries
the four keys in its base bundle and twelve siblings (528 values, the names
built from the studio names the glossary already fixed), branding's bundle
filled in, the parity gate's exclusion deleted, and the splash window title
— the one string on the first screen that stayed English in every language
— overlaid through the same branding+locale mechanism the menu bar uses.

**The find was inside the fix.** The first verify failed its own gate: every
jar still carried `OpenIDE-Module-Name` burned in BESIDE the declared
bundle. The nbm plugin's `ExamineManifest`, decompiled: `processManifest`
reads `OpenIDE-Module` first, sets `netBeansModule` from whether it is
present, and skips EVERY other read — the Localizing-Bundle line included —
when it is absent. Our source manifests never declared `OpenIDE-Module`;
the plugin derives the code name from groupId + artifactId and adds it
AFTER examining, so at examine time our manifest was, to the plugin, not a
module manifest at all, `isLocalized()` was false, and the four
`conditionallyAddAttribute` calls burned the pom's English in. *A source
manifest that does not name its module gets none of its other lines read.*
Every source manifest now declares `OpenIDE-Module` — the Ant harness's own
idiom — and the burn is gone from every jar; the NBM's `Info/info.xml`,
which resolves from the bundle, reads the same sentence the installed
module does. That declaration is a second home for a pom-derived fact,
v2.131.0's class exactly, so `ModuleDescriptorsSpeakTest` holds the two
equal using the jar's own filename as the pom's side: a drift shows as a
manifest that disagrees with the file it is in.

**Two blessings, written.** `NMOX Studio API` in Chinese and Hindi is a
product name plus an acronym, and the acronym is the one the glossary keeps
Latin inside the studio's own translated name (`API 工作室`,
`API स्टूडियो`); nine other languages writing the module name identically is
the rule holding, not a key nobody reached. And one stray: the old
multi-line `Long-Description` left two continuation lines in core's bundle
that the parity gate read as a key named `Provides` — the gate doing its
job on the author's own edit.

**Not walked on a screen, and why that is honest here.** The surfaces this
release changes are the Plugin Manager's Installed tab, the update dialog
and About ▸ Details — modal dialogs the DocsShots forge does not map — and
the splash's native title bar, which Swing does not paint. The proof is
the assembled cluster's bytes under the gate, the NBM descriptor resolved
from the bundle, and the platform's documented read order (bundle first,
manifest second). One cheaper runtime proof was tried and MEASURED useless:
the app's own `--modules --list` prints code name, version and state, and
no display name in any locale — so the running dialogs owe a screen walk,
and this entry says so rather than claiming one.

## 2026-09-11 — the filter that hid what the picture showed (v2.139.0)

v2.138.0's gate needed a filter to be readable at all: ALL-CAPS values were
dropped as machine tokens, because without that the docker panel's column
headings flood every run. The filter was reasonable and it was wrong, and
the thing that proved it wrong was a photograph.

**The first Hindi walk ever taken** — Devanagari renders correctly in Swing,
which was itself worth knowing — showed three ALL-CAPS labels reading English
inside a window that was otherwise wholly Hindi: the rack's `DEVICE SHELF`
header, its `RACK EMPTY` placard, and the Infra Designer's red `DEPLOY`
button. None is a machine token. All three are labels a person reads.

**Two of them sat below the gate's own evidence line.** `DEPLOY` and `SKIP`
are translated by seven of twelve, under the eight the gate requires before
calling a value a word — so no filter setting would have caught them. *The
gate and the walk are two instruments, and the one that finds a thing is not
always the one you were holding.* That is the argument for keeping the walk
in the unit shape even when the gates are good, and this release is the
cleanest evidence for it the project has.

**The filter is gone; the ten real machine tokens are written down instead**,
with the reason a reader would give: they are the headings `docker ps` and
`docker system df` print, above rows that are that command's own output, and
the Russian and Chinese panels keep header and row in one vocabulary on
purpose. A blessing a person can disagree with beats a filter nobody can see.

**One word, two renderings, one window**: Hindi's Contract Studio said
`artifact` five times and आर्टिफ़ैक्ट once. That is v2.118.0's
one-window-two-names defect at the scale of a noun, and the same cure — pick
the window's own word.

**And one thing the picture showed that was NOT a defect**, checked before
touching it: `Projects टैब` names the PLATFORM's Projects view, which ships
no localization in any language (measured at v2.101.1). Naming a door as the
reader will actually see it is the wayfinding law working. *A walk finding is
a question, not a verdict.*

**The general class is now a measured refusal.** Three candidate signals for
"this value was never translated" were run against the assembled cluster:

- identical to its English — 226 rows, and `Name:` really is `Name:` in
  German while `Message` and `Structure` really are French;
- an English word inside a translated sentence — 1,875 rows, mostly
  `Authorization`, `multipart`, `schema`, `nosniff`;
- one word rendered both ways inside one package — 393 rows, mostly a term
  in one context beside a plain word in another.

None can carry a gate. The two that can — a half-translated ROW (v2.137.0)
and a word in the wrong script (v2.138.0) — ship and hold. *Writing down why
three candidates fail is worth more than a fourth attempt, and it is the
ledger-94 shape: a refusal with its measurement attached.*

## 2026-09-11 — a door's name is not one key (v2.138.0)

v2.137.0 left a class recorded rather than gated: a value left in English
with no sibling row to compare it against. 226 keys, almost all honest. This
release found the corner of that class where the noise is zero.

**Four languages cannot have a vocabulary coincidence.** Russian, Ukrainian,
Chinese and Hindi share no alphabet with English, so a Latin word in one of
their bundles is either a deliberate technical term or a key nobody reached.
Measured with two filters — the value is plain prose, and at least eight of
the twelve translated it — Ukrainian and Chinese held none, Russian two, and
Hindi twenty-eight. **Hindi was the language nobody had finished**, and the
twenty-eight were ordinary words a Devanagari reader has: Play, Stop, Watch,
Interact, Oversight, Certificate, Assertion, Motion, Load Balancer.

**The threshold is a measurement, not a round number.** At nine of twelve the
product reports a handful. At eight it reports six more, all ordinary words.
At seven and below the cloud PRODUCT names arrive — HZ Server, Reserved IP,
Spaces Bucket — which half the languages kept deliberately, and a gate
arguing with them would be arguing about names. Eight is where the evidence
stops being decisive, and the javadoc says so with the numbers.

**The find, and it caught this release's own author.** Translating
`EnvironmentDoctorAction_title` to परिवेश डॉक्टर was not translating the
door. The MENU ITEM still read `Environment Doctor…`, and five Hindi
sentences still sent readers to `उपकरण ▸ Environment Doctor`. One window,
two names — the v2.118.0 defect — and **every gate stayed green**, because
`WayfindingVocabularyTest` compares a hint against the MENU name and both
halves of that comparison were still English. Four more Hindi sentences named
the Contract Studio tabs by their English the same way. *A door's name is not
one key; before translating one, grep for every sentence that points at it.*

**The same trap settled the Russian pair the other way.** `Ask KVASIR` and
`Edit with KVASIR` are English in the Russian bundle — and so are the menu
item, both consent dialogs and the refusal that fires with no selection. That
is a translator treating them as the FEATURE's name, consistently. Changing
only the titles would have been the identical two-names defect. The titles
are restored and the reason is written into the gate.

**The gate moved under its own fix, which is the point of deriving
evidence.** Translating Hindi's `HZ Network` raised that key's translated
count from seven to eight, carried it inside the threshold, and made Russian
and Ukrainian keeping it newly visible. Both are blessed by the family rule
rather than split — the whole Hetzner family stays Latin in those palettes,
and one translated member would be the leftover, not the loanword (v2.132.0).
*Evidence is not static: fixing one language can make another language's
decision visible for the first time.*

## 2026-09-11 — the value no gate was reading (v2.137.0)

Thirteen languages, 2,848 keys, a parity gate over every bundle in the
assembled cluster, and a census of every catalogue that carries prose. All
of it measures whether a KEY EXISTS. None of it could see whether the value
behind the key had ever been translated.

**What that blind spot shipped:** all sixteen rack preset names in English
for German, Russian, Ukrainian and Polish readers, each sitting directly
above a description in their own language. Eight other languages translated
both halves. Nothing in the build could tell the difference.

**How it was found: a photograph.** The German walk of the assembled app
showed DB Studio's console reading `RUN` — and `RUN` is translated in ten
languages (`EXÉCUTER`, `运行`, `URUCHOM`, `ВЫПОЛНИТЬ`). One button was
enough to ask the general question, and the general question was worth
measuring before answering.

**The measurement is what shaped the release.** 226 of 2,848 keys hold a
value byte-identical to their English in at least one language, and the
overwhelming majority are correct: `Name:` is `Name:` in German, `Message`
and `Structure` are French words, Filipino borrows freely, and 129 keys are
identical in ALL twelve because they are names. A gate demanding a blessing
per key would need ~226 of them and would decide nothing — the definition of
a blessing that has stopped being a decision.

**So the gate reads a shape instead.** A `…Name` and its `…Description` are
two halves of one row on screen. A translated sentence under an English
heading cannot be explained by vocabulary, because the SAME translator wrote
the sentence beneath it. That signal is clean enough to gate with two
blessings, and both are real claims: `Minimap` and `Sticky scroll` are the
words those languages kept for controls whose own descriptions explain them.

*A gate that cannot be built for the general case can still be built for the
case where the evidence is unambiguous — and the general case is then
RECORDED at its measured size rather than pretended away.* The lone-button
class (a value with no sibling row to compare against) is written down at
226 keys, the same decision shape as the untranslated tutorials in v2.133.0.
`EXPLAIN` stays English in all twelve deliberately: it is the SQL keyword
the button emits, not a word.

**Two things the fix had to check before moving a label**, both from earlier
scars: nothing resolves a preset by its display name (every consumer names
the enum constant — the v2.130.0 `activeEnvironment` question), and the
translation rule was already settled by the eight languages that followed
it, which translate the prose and keep the technology tokens — v2.134.0's
`TemplateName_` rule, arrived at independently by eight translators.

**The gate's own first run refused to pass.** Its cluster path was wrong, so
it scanned zero jars, and the assertion that an empty scan proves nothing
fired exactly as written. That is the fifth mutant, and nobody had to write
it.

## 2026-09-11 — the fact had two homes, and one of them was in a gate (v2.136.0)

v2.135.0 gave the five catalogue seams one way to say "this key may be
missing". This release noticed that the same fact was also written down
somewhere else, and that the somewhere else had been wrong twice.

`LocaleBundleParityTest` compares each locale's key set against the base
bundle's. These keys have no base bundle on purpose, so every one of them
reads as extra — unless the gate is told. It was told by hand, in an
eight-prefix list inside the gate. v2.132.0 added two families to that list
after its first run called 708 keys extra; v2.134.0 added four more. Each
time, the symptom was a gate failing on keys that were perfectly correct,
complaining in a file none of the seams' authors would think to open, and
**the quickest way to make the complaint stop is to add an English copy to
the base bundle** — which is the second home the whole design exists to
avoid.

Twice is a class, and it is v2.131.0's class exactly: *the defect is the
second home, not the disagreement.* The two numbers agreed today; the
arrangement was still wrong.

**Where the fact belongs is beside the lookup.** Each seam declares
`KEY_PREFIXES` from the same string constant its lookups build keys with —
one literal per family in the file, so declaration and use cannot disagree
without someone writing a second literal — and the parity gate reads the
declarations. A sixth catalogue seam is exempt the moment it says what it
owns.

**The gate under it derives its population, and blesses a distinction.**
`SeamKeyPrefixDeclarationTest` finds every shipping file that calls
`Bundles.optional` by reading source, the `SpawnSiteTrustLedgerTest` shape:
enumeration beats recollection. One file is blessed, and the blessing is a
real claim rather than a skip — `LocaleRefresher` looks up other packages'
`CTL_<window id>` keys, which have a base bundle like any chrome string, so
it owns no family and exempts none.

**What it deliberately does not check.** That a declared prefix is the one
the lookups build. Two proofs already cover it and both beat reading source:
the seam tests assert real translated values come back from the shipped
bundles, and the parity gate this feeds names the real keys as extra. A
third assertion would be the weakest of the three and the likeliest to gate
a spelling (v2.19.1) — the mutant that declares `LearnFam_` dies in the
parity gate, by name, on thirty real keys in every locale.

**Two process notes, both already law and both re-learned here.** The
reader's first cut expected string literals inside `List.of(...)` while the
design it serves had moved them into constants; every seam read as declaring
nothing and the gate failed on its own author — the third release running.
And a mutant appeared to survive until it was recompiled: `surefire:test`
does not recompile, so a change to a compiled test class's data was
invisible, while the four mutants that edit source files the gates read as
text needed no compile at all. That is v2.128.0's stale-compile law running
the other way: there it faked two dead mutants, here it faked a live one.
*Before believing a survivor, ask what the test was actually reading.*

## 2026-09-11 — the fallback was the slow path (v2.135.0)

Three releases in a row built the same seam, and the review asked the
question none of the three had: WHERE does this cost fall?

The rule is one sentence — show the translation when somebody wrote one,
the English when nobody did — and all five seams wrote it as
`NbBundle.getMessage` inside a `catch (MissingResourceException)`. Correct.
And these keys have no English base bundle ON PURPOSE, which is the whole
point of the design: their English lives in the enum or the catalogue, and
a base-bundle copy would be the second home v2.131.0 spent a release
removing. Follow that through and the conclusion is uncomfortable: **an
English reader misses every key, every time.** The exceptional path is the
normal path, and it runs inside Swing paint loops that repaint on scroll
and on hover.

Measured before touching anything, on the Block Studio palette: 300,000
lookups cost 834 ms in English against 71 ms in German — twelve times
slower for the majority of users. `ResourceBundle.containsKey` answers the
same question without building a stack trace: 141 ms. The answers never
moved; thirty seam tests pass unchanged through the new path. *A fallback
written as an exception costs most where it is taken most.*

**The gate is structural, and that is a decision.** The property is "no
exception is constructed on the miss path", and the honest ways to assert
it are a timing ratio or the shape. A ratio on a shared runner is a flake
(v2.99.1), so the measurement goes in the changelog and the javadoc where
a person reads it, and the gate reads the catch.

**Then the review found its second bug in its own test.** `BundlesTest`
named a case "a key nobody translated" — but the fixture package shipped no
bundle at all, so that case and the absent-bundle case took the SAME early
return, and the ternary's fallback arm was never executed. A mutant lived
there and passed. The cure was a test-scope `Bundle.properties` beside the
class, which makes the two miss branches different code again. *A fixture
that cannot reach a branch is a test whose name is a claim.* This is the
v1.189.0 law one level in: it usually catches a comment disagreeing with
code; here it caught a test NAME disagreeing with its own fixture.

**And its third in the gate it was writing.** The first cut matched the
literal `catch (MissingResourceException`, and the mutant written to prove
the gate used `catch (java.util.MissingResourceException e)` — which slid
straight past. The mutation proof found the hole before any reviewer could:
gate the outcome, not the spelling (v2.19.1), and write the mutant in a
form you did not have in mind when you wrote the pattern.

**Verified clean in the same pass** and worth recording, because each was a
plausible place for this arc to have broken something: the learning-space
EXPORTER writes the teacher's checkpoint JSON verbatim and only parses it to
validate, so the new `label.<lang>` siblings survive an export untouched
(the v2.36.2 keep-both class does not apply); `shown()` on both records
resolves per call, so the live switch reaches a catalogue built once; and
the new gates read file names and CRLF-tolerant patterns, so the Windows
lane — the binding measurement — sees what macOS sees.

## 2026-09-11 — the fourth search is a census (v2.134.0)

Three releases in a row found the same defect: prose a user reads that never
passed through a bundle, so every l10n gate was green and correctly so.
v2.130.0 found it as a SEED, v2.132.0 as a device SHELF, v2.133.0 as a
learning CATALOGUE. Each time the fix was sound and the search was ad hoc.

**The move that ends a class is a population, not another search.** Every
enum in shipping source whose constants carry a string literal is a candidate
catalogue; there are eleven, and `CatalogueProseLedgerTest` requires each to
be written down as TRANSLATED — naming the seam that renders it, and the seam
must exist — or MACHINE, with the reason. That is
`SpawnSiteTrustLedgerTest`'s shape (v1.224.0) carried from spawns to prose:
*enumeration beats recollection*, and a twelfth enum fails the build until
somebody decides about it.

The census found exactly three undecided: the New Project templates, Block
Studio's palette, the Contract Kit's chains. It is worth noticing that a
person searching by hand would probably have found the first and possibly the
second; the third is eleven rows in a wizard, and ten of them are chain names
that must NOT be translated, so it is the sort of thing a search stops at and
a census does not.

**The gate caught its own author on its first run.** `CloudProvider` was
classified `MACHINE — API base URLs.` — true, and a shrug. A verdict that
short says nothing about the *names* sitting beside the URLs, which is the
only part anybody might have wanted to translate. The gate requires a reason
long enough to be a reason, and the rewritten entry answers the question the
short one skipped.

**The half of this release that is about NOT translating.** Ten of eleven
chain labels, thirteen of fifteen template names, and every block FACE are
things that must survive intact: a name a person searches for is a way in, and
a face is the user's own tag or string. Each has a mutant pinning it —
translating the other ten chains fails by name, and so does translating a
face. **A release that only proves what it translated has proved half of it.**

**A branch that waits, measured rather than assumed.** `BlockText.face`
translates a piece whose face is prose, and the test written to exercise that
branch failed: all fifteen pieces carry a parameter, so no face has ever been
prose. The branch stays, because `Block.face()` has the same guard and the two
must agree — and the test now asserts the emptiness with a sentence addressed
to whoever adds a parameterless piece. That is better than deleting a guard
today and rediscovering the need for it later.

**And three words blessed in writing.** German for `Element`, `Slot` and
`Timer` is `Element`, `Slot` and `Timer`. A gate that flags a translation
equal to its English is right to flag them and wrong to fail on them, so they
are listed with the reason, the v2.127.0 rule (`Error` is the Spanish word)
one catalogue over. The list is checked in the other direction too: each of
the three must still CARRY a key, so "same word" never becomes "no entry".

## 2026-09-11 — a catalogue is read in the reader's language, twice (v2.133.0)

The inventory below scoped this unit and the one before it. The shelf was
v2.132.0; the learning catalogue is this one, and it is the harder half,
because ledger 97 had already written down three good reasons not to do it.
Each survived contact with the work in a different way, and that is the part
worth keeping.

**"The drop-in half has no home for a translation" — answered by the schema,
not by a list.** A `blurb.de` sibling gives the built-ins and a stranger's
`~/.nmox/learn-catalog.d` file the same mechanism. Siblings rather than a
nested object, so adding a language is adding a line and a catalogue written
before this release parses unchanged; and an absent field falls back to
English ONE FIELD AT A TIME, so a drop-in author who translates only the
blurb has done a complete, correct thing rather than a half thing. The parser
assembles each language in two passes, because a single pass makes key order
decide the triple — a mutant that dies by name in the test that exists for it.

**"The tutorials are longer than the catalogue" — re-decided, with the number
in front of it.** 130,863 characters of English, about 1.57 million in twelve
languages. The argument that held two thirds of a toolbar back in v2.101.1
does not transfer, and finding out WHY is the lesson: those were two halves of
one toolbar, read in one glance. A catalogue and a tutorial are read at
different moments — you scan a catalogue to CHOOSE and open a document AFTER
choosing. A German reader now chooses in German and then meets an English
document, the same boundary every other IDE's documentation has, instead of
never seeing German at all. The slot is open (`tutorial.<lang>`, same parser,
a drop-in author can fill it today) and the size is written down. **A surface
with nowhere to put a translation is unfinished; a surface with the slot open
and the size written down is a decision.**

**"Each blurb is a sentence someone wrote to persuade a learner" — still
true, and it is why the names were the hard part, not the prose.** Ninety-three
names, and only three carry a translatable word: `Your First Web Page`,
`Solana (programs)`, `Sass (indented)`. `Python`, `Rails`, `SQLite` and
`BEAM` must survive intact — a name a person types is a way in, and
translating it closes that door. The same question decided the families:
thirty are prose (`Start Here`, `Data stores`) and fourteen are names, so a
family carries a key when somebody wrote one and is returned unchanged when
nobody did. That one rule also gives a drop-in author's own family the right
behaviour with no code at all.

**Where the file sits is the law, and it cuts a second way here.** v2.132.0
split `DeviceType` (the record) from `DeviceText` (the renderer). This
catalogue splits the same line in a different place: a space's own words
travel WITH the space, because their author is whoever wrote the catalogue
file; its category and family do NOT, because those are a shared vocabulary
the picker sorts by and no single space owns them. So blurbs live in
`learn-catalog.json` and grouping words live in a bundle beside the picker.

**The finding that only the gate could make.** `LearningCatalogSpeaksTest`
derived its category population from the SPACES, and failed on its first run:
`STACK` is a heading no built-in space uses today, and a drop-in can file
itself under it tomorrow. The population is the ENUM — the closed set the
picker can render — while families stay open because they are free strings.
*A population drawn from today's data is a population that a stranger's file
can fall outside of.*

**And a finding that was a comment.** `docs/learning-spaces.md` carries a
worked example, and the fixture beside it said it was "kept in sync by the
round-trip test." No test read the doc. That is the v1.189.0 law — *a comment
claiming a property is a test not yet written* — and it is now written: the
published bytes are fed to the real parser and byte-compared against the
fixture, so a one-word drift in the documentation fails the build.

**The half that would have quietly regressed.** Pointing the picker's search
at `shown()` alone is the obvious change and it is wrong: a German reader sent
here by an English tutorial, a README or a URL types the name the doc used and
finds nothing — v1.215.0's findability defect, re-created in twelve languages
at once by the very release that translated them. The filter runs over the
reader's words AND the English record, both mutants die by name, and the rule
is general enough to keep: **a translation adds a way in and never removes
one.**

## 2026-09-11 — making l10n 100% means measuring what is left (v2.132.0)

David: *make sure i18n and l10n are 100%, and lean on your own judgment.* The
first move was not translation — it was an honest inventory, because "100%"
is a claim and a claim needs a population.

**What the inventory found.** The CHROME half is done:
`ChromeLiteralRatchetTest` counts six literals across ten modules, every one
blessed by reason (a markup head, a wordmark, a faceplate's own LCD). What
remains is DATA — prose the product ships in catalogues rather than in
bundles:

| population | size | verdict |
| --- | --- | --- |
| device shelf descriptions | 59 × 12 = 708 | shipped here |
| learning-space blurbs | 93 × 12 = 1,116 | shipped in v2.133.0 |
| learning-space tutorials | 130,863 chars × 12 ≈ **1.57 M** | see below |
| learning-space names | 93 | technology names; 1 is prose |

That table is the point. Two of those rows are an afternoon's careful work.
One is a book — fifteen times the whole user guide — and the honest answer to
a body that size is not to pretend. The next unit gives the catalogue schema a
`tutorial.<lang>` slot so a translation CAN exist for built-ins and drop-ins
alike, and names the remainder with its measured size. **A surface with
nowhere to put a translation is unfinished; a surface with the slot open and
the size written down is a decision.**

**The shelf, and what its first photograph cost.** The cards were English
under a German heading — the v2.130.0 seed class one surface over, invisible
to every l10n gate because the English was a constructor argument in an enum.
The fix follows the v2.101.0 rule, and this time the rule is spelled by
FILE PLACEMENT: `DeviceType` stays in `devices` holding the English record
that generates `docs/devices.md`; `DeviceText` sits in `ui` beside the shelf
that renders it. It takes a catalogue `Entry` rather than the enum, so a JSON
drop-in passes through the same call, misses, and keeps its author's words.

Then the photograph showed the second thing: `…OK auslösen, wenn alle Spuren
bes`. German runs about 40% longer than English and a painted card line cannot
wrap. **A walk that only confirms the fix is a walk half read.**

**A lesson about gates that were right.** `LocaleBundleParityTest` failed on
all 708 new keys, calling them "extra" — correctly, by its own rule, because
they have no English base bundle. The tempting fix was an English copy in the
bundle. That is exactly the second home v2.131.0 spent a release deleting, one
day earlier. The gate was taught instead, and the exemption points at the gate
that covers the family MORE strictly: the shelf gate reads the shipped device
catalogue, which a base bundle could never be. *When a green gate goes red on
new work, the first question is whether the gate is wrong or the work is —
and the second is whether the cheap fix violates a law you just paid for.*

## 2026-09-11 — English below the gates, again (v2.130.0)

Fourth finding from the German walk, and the one that closes a shape the
project had already met once.

**The finding.** A fresh project's Task Board: three columns reading To Do /
Doing / Done, in a build where every other word on screen was German. API
Studio beside it: a seeded collection `My API`, a request `Health check`, an
environment `Local`. Every l10n gate green — `LocaleBundleParityTest`,
`ChromeLiteralRatchetTest`, `SystemLocaleReachTest`, all of them — and all of
them correct, because the English never passed through a bundle. It was six
string literals inside two model classes.

**The shape is ledger 88's, one layer over.** Ledger 88 (v2.100.0) was
`LiveRuns.since()` returning the phrase "since 14:32" and handing it to a
bundle as `{0}`: correct bundles in twelve languages, and a Chinese user
reading 「正在运行 since 14:32」. The English entered BELOW the gates, through an
argument. Here it enters below them through a seed. The general form is worth
naming: **a gate over bundles can only see what reaches a bundle.**

**The answer is the same rule both times.** The core returns data, the
consumer renders it (v2.101.0). `TaskBoard.starter(todo, doing, done)` and
`Workspace.starter(collection, request, environment)` know nothing about
words; `TasksIO.starterBoard()` and `ApiClientTopComponent.starterWorkspace()`
are the one place each artifact is created, and they read the bundle.

**The rule that keeps it honest: only a NEW file is named this way.** A board
or workspace already on disk keeps the names it has — in whatever language it
was made, and however the user has since renamed its columns. Seed data is the
product speaking *until the user edits it*, and after that it is theirs. This
is why the translation happens at creation and never at load, and why
switching language re-translates nothing. A test asserts exactly that, because
the tempting alternative — re-reading the bundle on load — would silently
rewrite a user's own column names.

**Two things stay English, and one is load-bearing.** `base_url` is an
IDENTIFIER the user types inside `{{…}}`; translating it breaks every request
that references it. And API Studio resolves its active environment BY NAME, so
the environment's name and `activeEnvironment` have to move together. Both are
mutants that die by name rather than comments that hope.

**Where to look for the rest of this class.** Anything the product WRITES on a
user's behalf that a person later reads: the remaining studio seeds, scaffold
file contents, generated comments. The gate added here
(`SeedNamesAreNotLiteralsTest`) covers the two seed factories by name and
carries a floor of two, so a renamed factory makes it say it has gone half
blind rather than pass quietly.

## 2026-09-11 — the population was the bug, twice (v2.129.0)

Third finding from the same German walk, and the one that says most about how
this house writes gates.

**The photograph.** DB Studio's connection tree: `Noch keine Verbindungen —
klicken Sie unte`, cut at the pane edge, no ellipsis, no tooltip. The sentence
simply stopped. This is the v2.119.0 narrow-pane class, and
`NarrowPaneHintBudgetTest` was written in v2.123.0 to catch exactly it. It was
green.

**Blind spot one: the module was not on the list.** The gate read two
hand-listed source directories — web3 and project, the two modules whose walks
had produced findings. dbstudio was not among them, so a hint there was
invisible. *A gate whose population is a list covers the cases that were known
when it was written.*

**Blind spot two, which is worse: English was never measured at all.** These
modules keep their English in `@Messages` annotations, which the annotation
processor merges into `Bundle.properties` at COMPILE time. The source tree
holds only the translated files. So the gate's `lang.isEmpty() ? "en"` branch
was dead code, under a javadoc claiming it covered thirteen languages. An
English hint too long for its pane would ship unmeasured — and English is the
value every translation is written from.

**The fix is the house rule applied one level up.** The population comes from
the assembled cluster: every shipped module jar, every bundle in it, every
language with English among them. The directory list is gone. A key is
measured the moment it has a budget, and the budget stays a hand-kept
judgement because a pane's width is a judgement, not something a test can
derive.

**And then the widened gate reported its own decoding.** Its first run named
every Cyrillic and Devanagari value over budget by two to three times.
`Properties.load(InputStream)` is ISO-8859-1 **by contract** — an old and
correct contract — and these bundles ship as raw UTF-8; the em dash is
`e2 80 94` in the jar. Each multi-byte character counted as two or three, so
the gate was measuring the width of its own mistake. The previous version had
been right by accident: it read source files with an explicit
`StandardCharsets.UTF_8`.

The lesson generalizes past this file: **when a measurement gate suddenly
indicts a whole class of input, suspect the measurement.** Every Cyrillic
value and every Devanagari value failing at once is not thirteen translators
being verbose; it is one decode being wrong. Read as UTF-8, the true list was
two keys.

**What shipped.** Both DB Studio tree placeholders short enough to read whole
in thirteen languages, and the button that creates a connection is directly
beneath — which is why the sentence no longer names it twice (the v2.123.0
rule: put the command on the button that runs it). Four mutants by name,
including the English value going long, a case that could not be written
before this release.

**Swept clean beside it.** v2.128.0 closed the string half of the
over-guarding class. The renderer half — a component html-disabled while its
cell values are authored markup — was swept in the same pass: three files both
author `<html>` and call `PlainTables.plain`, and in all three the guard and
the authored value sit on different components (a card renderer beside a
sprint dialog; a history list beside a keychain note; a results grid beside a
tree renderer that authors its own markup with every external piece escaped).
Recorded rather than changed, because the right answer was already in place.

## 2026-09-11 — two laws pulling against each other (v2.128.0)

The same German walk, one shot further along. The Agent Port dialog painted
a screenful of literal `<html><body style='width: 720'><b>Der Agent Port
lauscht auf 127.0.0.1:57511</b>…` across one unwrapped line behind a
horizontal scrollbar. The German was correct. The markup was being shown
instead of rendered — in every language, English included.

**The shape of it.** v2.84.0 gave that sentence a width-bounded HTML body
for a reason it had measured: a bare `<html>` label lays its whole text on
one line, and once that line outgrew the dialog's 0.8-screen clamp the
disclosure was clipped mid-word. The one sentence a person must read before
connecting an agent. v2.86.0's markup-render sweep then wrapped the same
value in `PlainText.plain`, whose whole job is to prepend a space so Swing
declines to parse text as HTML. Correct law, wrong value: `plain` exists for
text that might be EXTERNAL — a directory name, a branch, a tool's output —
and this value is the product's own paragraph.

**Why no gate saw it.** The sweep wrote `PLAIN-LABEL-EXEMPT: the disclosure
MEANS its markup` on the same line as the guard. `PlainLabelGateTest` asks
that a label site be guarded OR exempt; this one was both, so the gate was
satisfied twice over by a line that was wrong. The comment and the code
disagreed and the comment was right — the v1.189.0 law again, in its purest
form yet: *a comment claiming a property the code does not have is a test
not yet written.*

**Two gates, deliberately different in kind.** The per-site one
(`AgentPortDisclosureTest`) builds the real label and asks SWING whether it
parsed the markup — `BasicHTML.isHTMLString` plus the installed view —
rather than asserting on the shape of a string, because the string is not
the outcome. The class one (`AuthoredMarkupIsNotGuardedTest`) derives its
population from the ASSEMBLED cluster: every key whose shipped English value
begins with `<html` is authored markup, about three dozen of them, and no
source line may pass one through a guard.

**What it cost to make the class gate honest, which is the part worth
keeping.** Three corrections, each a general lesson:

1. **A stale compile faked two dead mutants.** `surefire:test` alone does
   not recompile, so the first two proofs measured the previous class file
   and reported the mutants surviving when the gate had never run. The
   memory law (*a mutation proof in a module with a hand bundle must run
   clean*) generalizes: **a mutation proof measures whatever was last
   built.** Every mutation here reinstalls first.
2. **"Mentions the key" is not "produces the value."** The first widening
   made a method a carrier if its body mentioned an authored key at all, and
   its first run named the Tasks window's `editSprint` — a long method that
   renders a velocity line somewhere in its middle and hands it to nothing.
   A carrier now has to RETURN the value. A method that merely touches a
   value does not carry that value's law.
3. **A boundary that excludes too much lets the real thing through.** To
   stop a key named `Foo_editSprint(` reading as a call to `editSprint(`,
   the match barred a preceding word character *or dot* — which also barred
   `Bundle.Key(`, the exact form the gate exists to catch. A planted direct
   guard survived. The boundary excludes a word character only.

**And the ceiling, stated rather than hidden.** The class gate follows one
hop, because the real instance needed one and two hops is a source scan
guessing. Past that, the per-site render test is the backstop. A gate that
cannot see everything should say where it stops.

## 2026-09-11 — the sink is not where the key is (v2.127.0)

The walk arc's own method, applied one release later, and it produced the
cleanest example of its central lesson the project has.

**The finding.** A German build's Standards Kit wizard, photographed by the
product's own shot forge: every product string translated, `Cancel` and `OK`
on its buttons. The same two words on every dialog and wizard in twelve
languages, invisible to every l10n gate because `LocaleBundleParityTest` and
its siblings derive their populations from OUR bundles, and these keys are
the platform's.

**The first fix, which was wrong and looked right.**
`org-openide-dialogs.jar` defines `CTL_OK=OK` and `CTL_CANCEL=Cancel`. It is
the Dialogs API. The class that paints the dialog is `DialogDescriptor`,
which lives in that module. The keys are spelled exactly like the words on
screen. Twelve overlays written, branding rebuilt, app reassembled, same
dialog re-photographed: **byte-for-byte the same English buttons.**

**The second fix, which the photograph chose.** A `DialogDescriptor`'s
buttons are built by `NbPresenter`, in `org-netbeans-core-windows.jar`,
from its own `services` bundle: `OK_OPTION_CAPTION`, `CANCEL_OPTION_CAPTION`,
`CLOSED_OPTION_CAPTION`, and the `ACS_*` accessible names beside them. The
Dialogs bundle is not dead — it still owns the wizard's Next / Back / Finish
and the message-dialog titles — it simply was not the sink for the two words
in the photograph. Both are overlaid now. The third photograph reads
`Abbrechen`.

**The law this sharpens.** *Gates gate outcomes, not mechanisms* has a
sibling for fixes: **a fix aims at a sink, and the only thing that proves
you found the sink is the surface.** Everything about the first attempt was
reasonable — the right module, the right-looking keys, a green build, a gate
that passed. It changed nothing a user would see. A grep that finds a
plausible key has not found the key that paints; only the picture has.

Practically, the recipe that found the real one is worth keeping: when an
English word survives into a translated build, do not grep for the key
name — **grep every bundle in every cluster for a key whose VALUE is exactly
that word**, then ask which of the candidates the painting class can reach.
Five modules defined a key valued `Cancel`; the one that mattered was named
nothing like the others.

**The gate.** `DialogChromeOverlayGateTest`, bound to `packaged-app-gates`
because it reads the assembled cluster's own bundles for its key population.
Four laws, ten mutants by name. One of them, the mnemonic law, caught the
release's only authoring bug on its first run — a Latin `P` accelerating a
Devanagari `< &पीछे` — and two of its complaints were **blessed in writing**
rather than fixed: `Error` is the Spanish and Filipino word. *Equalling the
platform's English value is evidence of an untranslated key, not proof of
one*, and a gate that cannot say so produces translations that are worse
than the English they replaced.

**Beside it, recorded not fixed.** The same photograph showed the New
Learning Space picker's chrome in German with all 93 catalog entries in
English. That is authored prose in a data file, not keys in a bundle —
2,232 pieces of persuasion across twelve languages, with a drop-in schema
that has no place to put a translation. Ledger 97.

## 2026-09-11 — the walk arc: what a picture shows that a test cannot (v2.119.0–v2.123.0)

The coherence pass (v2.118.0) left a lens behind — *after changing a
default, grep for what the old default made true* — and that lens wants a
picture, not a grep. Five releases came out of pointing the product's own
screenshot forge at a fresh install and reading what came back.

**The instrument.** `DocsShots` paints windows with Swing straight into 2x
PNGs: no screen-recording permission, no compositor, works from the
background. Boot the assembled app with a throwaway `--userdir`/`--cachedir`,
`-J-Dplugin.manager.check.updates=false` and `-J-Dnmox.shots.dir=<dir>`, and
it photographs every suite tab and several dialogs, then exits. Two setups
matter: a bare boot shows the product as a returning user sees it, and
`--open <a project with a manifest>` shows every studio's EMPTY state, which
is where this arc found most of its work. An empty DIRECTORY is not a
project and will not aim.

**What it found, in one sentence each.**

1. **v2.119.0** — the Workbench read `devices, cables, p…nes — Tab flips it`.
   One eliding helper served three readers who need opposite things: a PATH
   keeps its ends, a SENTENCE keeps its beginning, a LIST drops whole items
   and counts them. Measured at the same time: 36 of 53 subtitle values
   across thirteen languages were over the 38-character budget, English
   included.
2. **v2.120.0** — the learning-space picker clipped its blurbs mid-word and
   grew a horizontal scrollbar. An unbounded HTML label is as wide as its
   longest line; given a width it WRAPS, so nothing is cut at all.
3. **v2.121.0** — the Standards Kit opened pre-filled with `example.com` in
   two fields, both syntactically perfect, so pressing OK wrote a sitemap
   for a site the user does not own and an RFC 9116 `security.txt` promising
   a mailbox nobody reads.
4. **v2.122.0** — the Infra Designer was a dark rectangle with a DEPLOY
   button over it, while the rack one tab away has silkscreened its
   invitation since v1.0. Same idea, two doors, one silent.
5. **v2.123.0** — Contract Studio read `No artifacts found — Compile (forge
   b`: a tree row, 60 characters in English and 106 in Russian.

**The five lessons worth keeping.**

1. **A picture shows what the product IS; a test shows what someone thought
   to ask.** Every defect here was invisible to a green build and obvious in
   a photograph. None of them were wrong logic.
2. **Where text can wrap, wrapping beats eliding**, because nothing is cut.
   Where it cannot — a tree row is a row — the only honest answer is a
   shorter sentence, and the detail moves to where it belongs (a command
   goes on the button that runs it, the v1.38.1 law).
3. **A fixed character budget is a measurement of English.** Every instance
   was worse in every translation, and the author cannot see it. The budget
   that survives is the one a gate enforces in all thirteen languages —
   `NarrowPaneHintBudgetTest` found three more instances on its first run,
   one of them also carrying a bare ASCII apostrophe no gate had looked for
   in that bundle.
4. **A gate must read the population the product STATES, not a glyph it
   infers one from.** The first cut of the cut-text law took every label
   ending in an ellipsis to be truncated, and the Windows lane failed it on
   `detecting…` — a progress label that was never shortened. The window
   marks what it cut now. That is the house law about mechanisms and
   populations, broken by its own author, caught by the lane that is the
   binding measurement.
5. **Two doors for one idea, one of them silent, is a defect** even though
   nothing is broken. The rack teaches on an empty canvas; its sibling
   canvas did not, and no test could have said so.

## 2026-09-10: v2.118.0

*Currency addendum 2026-09-10, at v2.118.0 — the coherence pass (no new
capability; one vocabulary, one door per idea) is the first dated section
below, and it carries the walk method that works with no screen access:
the product's own screenshot forge, the running menu bar read by pid, and
censuses over the assembled cluster. Earlier the same day the night shift
ran to twelve releases; its own currency block follows.*

## 2026-09-10 — the coherence pass: one vocabulary, one door per idea (v2.118.0)

The brief: no new capability; make the product make more sense. A
first-time walk of the whole path on the shipped 2.108.0 build, then fixes
only where the product disagreed with itself.

**How it was measured, with no screen.** Screen control was unavailable this
session, so the walk used three instruments the product already has, and
they turned out to be better than a screenshot for this kind of work:

- **The product's own screenshot forge.** `DocsShots` paints windows with
  Swing straight into 2× PNGs — no OS screen-recording permission, no
  compositor. Booted with `--open ~/NMOX/pastry-shop` (a purpose-built
  Node/Express fixture the IDE had never seen: server, catalogue module,
  three node:test tests, a static front end, a git history, and no
  `node_modules`), it produced twelve real pictures of the shipping UI.
  Temporarily extending its shot list captured the six surfaces it does not
  normally photograph (Welcome, Task Board, Tests, IRC, Browser, NPM
  Explorer) plus four dialogs; the extension was reverted before any fix.
- **The running menu bar, read by pid.** `System Events` can read another
  process's menus by unix id without any grant to that app:
  `get name of menu items of menu 1 of menu bar item "File" of menu bar 1`.
  This is the channel that found the two rows both called "Tasks", and the
  one that verified the new submenu renders and is named. It works from the
  background; the AX *contents* of a Swing window remain unreadable, but the
  menu bar is native and fully legible. **Record this: it is the cheapest
  live-verification channel found so far, and it needed no permission.**
- **Censuses over the assembled cluster** — layers, bundles, branding
  overlays — which is where the 73 wayfinding defects and the Docker naming
  came from, and where the three new gates read their populations.

**What the walk found, in the order a newcomer meets it.** Launch: thirteen
windows, four irrelevant to the project — measured, written up as ledger 96a
with the counter-argument, and taken by David the same day: seven closed, a
first launch is now Welcome → Task Rack → Browser plus the three docked
panes, and `FirstLaunchWindowsLedgerTest` makes the set a stated decision
instead of whatever each window chose on the day it was written. The thing
that settled it was not taste but redundancy: discovery already had three
surfaces (the Welcome's TOOLING column, the Window menu, the chords) and the
tab strip was the fourth copy, the only one with a price.
Open: five doors to "aim a project", all funnelling through one
`RackService.openProject`, so coherent underneath even where the chooser's
start directory differs. Read: the file tree is in "Project Studio", the
recents in "Workbench", the scripts in "NPM Explorer" — three docked windows
about the project, none named after what it holds. Run: the beginner walls
hold. Rack: one MONITOR, eleven bare units, and an invitation the code has
painted since v1.0 that nobody has ever seen. Menus: the File dumping
ground, the duplicate "Tasks".

**The findings that became fixes** are in the CHANGELOG entry. Three lessons
worth keeping:

1. **A translator cannot know which names the product translates.** The
   wayfinding defects split perfectly both ways: names we DO localize left
   in English, and a platform window we DON'T localize translated anyway.
   Neither is carelessness; it is an un-answerable question, and the answer
   lives in the assembled cluster. That is what the gate reads.
2. **A gate that measures zero cases passes for the wrong reason.** Two of
   the six mutation proofs killed gate bugs, not product bugs — an assumed
   layer attribute order that matched nothing, and a `Window` folder name
   that appears twice per layer (the Menu shadows and the Actions instances)
   so the first match lost three studios. Both were invisible until a mutant
   failed to die. Every derived population in the new gates now carries a
   floor.
3. **`git checkout --` during a mutation proof eats anything committed
   later than the last commit — including a file you edited in a *different*
   unit.** It bit twice in one shift: restoring `layer.xml` after a
   Window-menu mutant silently removed the File submenu's folder declaration
   from an earlier, uncommitted unit. The build stayed green (the folder is
   created implicitly by the action references) and a full `mvn verify`
   passed — the menu simply painted the raw layer name `AddToProject` at the
   top of the File menu, which only the LIVE menu read caught. The standing
   law says commit before mutating; the amendment is **commit before
   mutating a file any other open unit has touched, and re-read the live
   surface after every restore**. A layer folder needs BOTH its attributes,
   and both failure modes are now written at the declaration.

4. **An affordance can exist, be correct, and never be reachable.** The
   rack's invitation was gated on `getDevices().isEmpty()`, which stopped
   being true the day the starter rack gained its MONITOR (v1.278.0). No
   test failed, no code was wrong, and the feature was gone. The v1.38.1
   law — *an affordance documented but never exercised is untested* — has a
   sibling: **an affordance whose condition another release falsified is
   deleted without anyone editing it.** Worth a review lens: after changing
   a default, grep for what the old default made true.

## 2026-09-09/10 — the night shift: the half of i18n that is not words

Thirteen languages of chrome had shipped and the product was still wrong
for most of its readers in ways no bundle gate could see, because the
defects were not strings. They were the SHAPE of values, and the pattern
that came out of the night generalizes:

**For each shape, build ONE seam that names the reader, wire the display
sites, then a file-keyed ledger so a new site fails the build until someone
decides which reader it serves.** Three shipped — `Clocks` (ledger 91),
`Collate` (ledger 92), `Numbers` (ledger 93) — and the blessings in each
ledger carry as much weight as the fixes: a collator over version
directories would select the wrong toolchain, and a drop-in read in
collated order would stop being predictable.

Measure before writing. Every one of the three started as a measurement
(Hindi writes `2:32 pm`; `Ćwiczenie` sorts after `Zamknij` under code
points; the ten number sites were already correct and got a name rather
than a change), and the third would have been a wasted rewrite if the
survey had been skipped.

**Gates covered mechanisms, not populations — four times in one night.**
`LayerPositionCensusTest` read only our own modules' layers while the boot
log named a collision with a platform row. `ClockSiteLedgerTest` hunted
`ofPattern` while a `LocalDate` renders through `toString()`. `SiteShipsTest`
named `en` and `es` while the site's whole gap was that it spoke two of
thirteen. `TranslatedGuideGateTest` proved a notice EXISTS while all twelve
said "chapters 1–2" after chapter 3 landed. Each widening found something on
its first run. The rule already written down — derive the population from
the artifact — needs a companion: **when a gate blesses a shape, ask what
OTHER shape produces the same outcome.**

A count floor cannot serve a ledger whose goal is zero. `NumberSiteLedgerTest`
proves its own regex on planted lines instead, because a pattern that matched
nothing would otherwise make it pass forever.

**Surfaces outside the app are surfaces.** The installer is the first text a
user sees and cannot be corrected by a later release; the Linux menu entry is
what a session shows before the app is even started; the website is the front
door. All three were English. The installer's translations are Inno's own
reviewed files and five languages are named as a deliberate absence, because
an unreviewed community file would put text nobody here can read in front of
every user of that language.

Two process scars: `git checkout --` after a mutation ate uncommitted work
twice in one shift (commit before EVERY mutation, not once per shift), and a
background `mvn verify` running beside a foreground `mvn test` in the same
checkout corrupted both — the one-tree-one-chain law reaches Maven, not just
git.

## Addendum — 2026-09-09, the argument is data (v2.99.1, v2.100.0, v2.100.1)

Three releases that were all the same lesson from different angles: a
claim nobody was checking.

**v2.99.1 — a test that raced the thing it measured.** The v2.99.0 gate
failed once on `McpSubscriptionsTest`, a DIFFERENT test on each of two
operating systems, while ubuntu and the local verify were green; a rerun
of the failed jobs on the same commit went green everywhere. Two flakes
in one class in one run is a signal. Both were asserting against a
deadline while a scheduler they did not own decided the tick count. The
cure was to stop racing: `fileSubscriptionFollowsTheFile` drives
`pollFiles()` itself with the period out of reach, which made the counts
a function of the change just made and let the assertions get STRONGER —
one change announces exactly once, a settled file announces nothing
further, the drop is final. The property that removal would have lost
(that the schedule is armed at all) became its own existence test rather
than disappearing. *A determinism fix that weakens what a test proves has
not fixed the test.*

**v2.100.0 — ledger 88, and the finding the opening missed.**
`LiveRuns.since()` returned the phrase `"since 14:32"` and the surfaces
that show a running command handed it to a bundle as `{0}`, so twelve
complete, correct translations still rendered an English word: the
English entered BELOW the bundles, as data. Every l10n gate was green and
right. `LocaleBundleParityTest` compares key sets and placeholders — both
correct. `ChromeLiteralRatchetTest` looks for a literal AT a sink — this
one was two modules away inside a helper.

What the closing found: **Hindi was broken the other way round.** Its
translator had already read `{0}` as a bare time and supplied the
postposition (`{0} से चल रहा है`), so Hindi rendered the preposition twice
while the other eleven rendered an English word. One key, one ambiguity,
two opposite defects, seven releases. *When translators disagree about
what an argument is, the code never told them* — and the answer is always
that an argument is data: a name, a path, a number, never prose.

Two gate lessons came out of it. The ratchet had never known
`putValue(SHORT_DESCRIPTION, …)` — a Swing `Action` sets its tooltip
through `putValue`, not a setter — so an English tooltip could be written
straight past it. And the new gate's FIRST cut was too weak to catch the
real regression: checking that a value is more than its placeholder
cannot tell `działa {0}` (the defect) from `działa od {0}` (the fix). It
pins the reviewed since-word per language instead. *Test the guard with
the input only it refuses* — the mutation that survived was the pre-fix
state itself.

The verify then caught three more claims that were not true: the Agent
Port's structured field, a Workbench test that reproduced the Hindi
doubling on a machine with no Hindi in it, and a changelog sentence
asserting the human-readable text still said the word when the renderer
had been taking that word from the field. *A claim in a changelog is a
claim a test should hold.*

**v2.100.1 — the count no census could read.** The docs say "thirteen
languages" and every matcher in `DocsCountGateTest` parses digits, so the
one number the l10n arc introduced was the one number nothing checked.
This is the gate's third blind spot (v2.18.0 lost three, v2.34.2 lost
two more), and they rhyme: the census sees the shapes it was taught, and
a claim written in an unanticipated shape rots silently. Ground truth is
`UiLocale.SUPPORTED` less the System row, proven in both directions — a
stale doc fails, and adding a language without touching the docs fails.

**What stays open, deliberately.** Ledger 89: the ■'s own tooltip and
status line are assembled as whole English sentences inside `LiveRuns`
and are English in every language. ~72 values with real plural forms
across Slavic and plural-less languages — a translator pass, not an
author with a dictionary. The boundary is the one v2.99.0 drew and
v2.100.0 kept: a preposition inserted into a phrase a translator already
wrote is grounded; six new sentences per language are not.

## Addendum — 2026-09-08, six more languages (v2.99.0)

David asked which other languages the product could reasonably speak,
and framed it by market: the countries most often hired as offshore and
nearshore software contractors, each given its own language rather than
English with a different flag. Six chosen and shipped: **Polski**
(Poland, the largest developer market in Central and Eastern Europe),
**Português do Brasil** (the biggest nearshore market for the United
States), **Bahasa Indonesia**, **Filipino** (the Philippines is the
largest outsourcing country by headcount), **Tiếng Việt**, and
**简体中文**. Thirteen languages now, 33,960 translated strings in twelve
beside English.

The seam held again. Six languages cost six `UiLocale.SUPPORTED`
entries, six entries in the parity gate's locale list, six sets of
branding overlays, and the translations themselves. `BundleHeadGateTest`
was the only gate that needed real work, and that was widening it, not
rewriting it: it now derives all thirteen Welcome-link/window-title pairs
from `MainWindow.java` rather than naming them.

**Three decisions worth keeping.**

*Ship a language without a country code until the variants must
diverge.* `pt` holds Brazilian Portuguese and `zh` holds Simplified
Chinese, and the menu names them that way. A plain language bundle is
what every regional variant falls back to, so a user in Portugal or
Singapore gets a usable IDE instead of English. `pt_BR` and `zh_CN`
would have been more precise and strictly worse for everyone outside
those two countries. The country bundle can be added the day the
divergence is real; the reverse — splitting a country bundle after the
fact — leaves every other region on English in the meantime.

*Plural rules are honored, not imitated.* Polish carries three forms in
its `{n,choice,…}` messages. Indonesian, Filipino, Vietnamese and
Chinese have no grammatical plural at all, so their singular and plural
keys hold the same words **on purpose** — plurality rides a numeral or a
separate particle, and an invented inflected branch would have been
wrong in four languages at once. A reviewer seeing two identical values
should read the brief before "fixing" them.

*The apostrophe rule carried forward.* Every value uses `’` (U+2019)
where a language needs one, so the v2.97.0 eaten-quote class stays
impossible by construction rather than by inspection. Six languages
added and zero new instances of it.

**The defect the pipeline found twice, and what that means.** The
Welcome's Docker Panel link and the window it opens are written in
different modules, and the brief handed to the translators was wrong
about Docker Panel until it was corrected mid-run. Polish and Portuguese
were translated under both briefs at once, so their halves disagreed and
the verifier caught each; Indonesian, Filipino, Vietnamese and Chinese
ran entirely under the corrected brief and came back clean on the first
pass. This is the v2.98.0 Workbench lesson with its cause made visible:
the shared brief is the single point of failure, and a wrong line in it
reproduces itself in every batch that reads it. Correct the brief and
the instances stop appearing — the four clean languages are the proof.

**Method notes.** The v2.98.0 wrong-tree cost was paid once: the batch
manifests now carry ABSOLUTE paths, because an agent's working directory
is the main checkout and not the worktree the release is being built in.
Menu bars were read live per locale from the running cluster rather than
from the overlay files, since an overlay that fails to load is silent.
And the verifier does more than key parity — it compares placeholder
index sets, scans for unterminated MessageFormat quotes, and derives the
cross-module Welcome-link agreement from `MainWindow.java`, which is what
turned the Docker Panel disagreement into a build-time finding instead of
a screenshot someone had to notice.

**One honest remainder — ledger 88.** `LiveRuns.since()` splices the
English word "since" into every translated build as a MessageFormat
argument. It has shipped that way since v2.73.0 and is invisible to every
bundle gate, because the bundle value is a well-formed `{0}` pattern and
the English leaks in through the argument. Deferred deliberately: fixing
it properly means 36 new strings across twelve languages, and writing
those without review would trade a visible small defect for an
unreviewed larger one.

## Addendum — 2026-09-08, the seventh language (v2.98.0)

David: "Add Ukrainian localization." One line, and the point of the
release is what it did NOT cost. The v2.97.0 arc built the road —
`UiLocale.SUPPORTED`, the launcher-conf `--locale` block, the
branding+locale overlay shape, and a parity gate that reads the assembled
cluster — so Ukrainian was one entry in a list, one entry in the gate's
locale list, 2,830 translated keys and thirteen menu strings. No
mechanism moved. That is the test of an extensibility seam: the second
customer is cheap.

**Two things worth keeping.**

*A hazard can be designed out of a language.* Ukrainian needs an
apostrophe constantly, and a lone ASCII `'` in a MessageFormat pattern
opens a quote that swallows the message — exactly the defect v2.97.0
found in the Navigator's colour attribute. Rather than police it, the
translation brief required `’` (U+2019) everywhere: it is the correct
Ukrainian typographic form AND inert to the format parser, so the class
cannot recur in this language. Prefer the input that makes the bug
impossible over the check that catches it.

*A gate that spans modules can be green and still wrong.* The Welcome's
Workbench link lives in `ui` and the window's title lives in `project`,
and `BundleHeadGateTest` compares them per locale. The brief handed to
the translators wrongly listed Workbench as a product name, so BOTH
halves stayed English — self-consistent, gate green, and the only
language in the product shipping an English window name in a fully
translated IDE. The gate enforces agreement, not correctness; agreement
between two wrong halves reads the same as agreement between two right
ones. What caught it was comparing the new locale against the five that
already shipped.

**Method note.** Eleven translation agents, one per module-sized batch,
each writing its own files. Two costs to remember: the batch manifest
carried REPO-RELATIVE paths while the agents' working directory is the
main checkout, so all 71 files landed in the wrong tree and had to be
moved (main stayed clean — they were untracked); and a shared brief is a
single point of failure, since one wrong line in it (Workbench) produced
the same wrong answer in every batch that touched it.

## Addendum — 2026-09-07 afternoon, the IDE speaks six languages (v2.97.0)

David: "internationalize NMOX Studio itself, so the buttons can be in
any language the user wants. Let's start with English, French, Russian,
Hindi, and Spanish and German." Ledger 85 had this recorded as a
dossier-first project, and the recon is why it went smoothly.

**What the platform already gives you, measured not assumed.** The
platform's `CLIOptions` accepts `--locale`; the launcher script sources
`<userdir>/etc/nmoxstudio.conf` AFTER the install's own conf, so a
`default_options` line appended there reaches it. That makes the
language switch a LAUNCHER edit, not a preference — which is why it
needs a restart, and why the dialog says so rather than pretending.
The file is sourced by a shell, so `UiLocale` writes only a
`[a-z]{2}(:[A-Z]{2})?` code inside a marker block it owns.

**The probe that had to come first.** A hand-written
`src/main/resources/<pkg>/Bundle_fr.properties` lands in
`target/classes` beside the annotation-generated English
`Bundle.properties`, French resolves, and an untranslated key falls
back to English — proven with a throwaway key before a single
translation was written. That fallback is what makes a partial
translation safe.

**The agent fan-out.** Extraction ran as one worker per module (never
an orchestrator — the first attempt returned having changed nothing
because it thought it was delegating), then translation as one worker
per (language × module group), 25 in all, all writing disjoint files.
The house rule that paid: a brief that says what does NOT move
(protocol, generated bytes, wire strings, faceplate vocabulary) is
worth more than one that says what does.

**The failure class this arc produced.** Nineteen source-grep gates broke —
each had pinned an English literal at a call site as a proxy for a law
(the confirm exists, the menu carries the verb, the row is visible),
and the literal moved into an annotation at the top of the file while
the law stayed exactly where it was. The lesson is the v1.326.0 one
again, one layer up: *a gate anchored on a literal is anchored on a
mechanism*. Re-anchoring on the call site — and, where the promise
itself is the law, reading the shipped bundle VALUE — made most of them
stronger than before.

**The trust the gates now extend, and its boundary.** The `Plain*`
markup gates accept `Bundle.X(…)` as the product's own authored
sentence. That is only true while the value's HEAD is the product's own
words: a value starting with `{0}` puts an argument first, and an
argument can be user text beginning with `<html>`. `BundleHeadGateTest`
derives its population from the built bundles and refuses exactly that
shape at a paint sink — the markup-render class (v1.208.0, v2.86.0)
carried across an arc that could easily have re-opened it. Two more
shapes of the same trust surfaced late: a sweep turns one-literal
calls into plural-aware TERNARIES of two bundle values, so
`PlainStatusGateTest` now accepts a conditional only when EVERY branch
is accepted; and thirteen dialog options compared with `==` were safe
as interned literals and are not safe as `Bundle.X()` calls, which
SpotBugs said out loud at each site.

**A floor is what catches a scan that found nothing.**
`LocaleBundleParityTest` reads the assembled cluster, and its first
run in a clean build reported perfect parity — over zero jars. It
filtered on `org-nmox-studio-` while a module's code-name-base makes
the assembled jar `org-nmox-NMOX-Studio-ui.jar`. Every per-item
assertion passed vacuously; only the floor on how many packages it
expected to see could fail. The gate now names the prefix it wants and
refuses an empty match, and the floor is the measured 71. The rule
generalizes: *a gate that derives its population from an artifact
needs an assertion that the population is not empty*, or a clean build
is the one place it will lie.

## Addendum — 2026-09-07 morning, KVASIR speaks three wires (v2.96.0)

David: "Make Kvasir work with Claude (already does), ChatGPT, and
Gemini." The design question was where the choice lives. Per patch (a
knob) would let project A use Claude and project B Gemini, but the
editor faces have no rack aimed and the key lives in the keychain per
install — so the provider is ONE preference for the whole product, set
from the device's KEY… dialog or Options, and every face reads it at
send time. The depth (FAST/DEEP) stays the user's vocabulary; each
vendor names its own pair.

**What had to stay true on every wire.** The three laws the original
KVASIR paid for are each provider-shaped now: the key in exactly one
header, named per vendor (`authHeaders` carries the key once, and a
test counts); keys that never cross providers (one keychain entry and
one env set each — the ORACLE-era fallback stays Anthropic-only); and
consent that names its recipient (the grant keys carry the provider id
for OpenAI and Google, bare for Anthropic so nothing already given is
re-asked). Each of the three got a mutant that dies by name.

**Recon paid before code.** Listing Gemini's models with the real key
and probing five candidates with a 64-token cap found that
`gemini-2.5-pro` answers 404 "no longer available to new users" (a
default that would have shipped dead), that the 3.x Flash line spends
a small cap entirely on thinking (so the cap is 4096 and thought parts
are skipped in the parse), and that `gemini-3.1-pro-preview` answers.
Model ids rot; the `kvasir.model.<provider>.<depth>` preference is the
door for a user whose vendor retires one, proven live by pinning
`gemini-3.8-flash` through it.

**Harness law recorded.** Inside `zsh -ilc '…'`, `$3:generateContent`
is a parameter with a modifier; `${3}:generateContent` is the model.
Two rounds of empty 404s were the harness, not the API.

**Honest ceiling.** OpenAI is proven over the canned transport only —
this machine holds no OpenAI key. `liveOpenAi` is written and gated
(`-Dnmox.kvasir.live.openai=1`) for the first box that has one.

**The walk (walk-45).** Both wires in one session on the assembled
app: Claude explained a real failed `npm test` behind the consent
naming Anthropic; the same userdir relaunched with `kvasir.provider=
google` seeded raised a NEW consent naming Google's API (Gemini) —
the Anthropic grant in the same file did not carry, which is the
per-provider law doing its job on the shipped bytes — and Gemini's
diagnosis landed on the faceplate. Two harness laws: the running
platform keys `NbPreferences.forModule` by the module's code-name-base
(`org/nmox/NMOX/Studio/rack.properties`), not the package (that node
exists only under the JDK fallback in unit tests — the first seed went
to a dead path); and a Swing `JComboBox` popup is undrivable from the
background (no AX action, `set value` ignored, no menu appears), the
Open Folder chooser's sibling — seed the preference instead.

**v2.96.1, minutes later.** David: "This machine has Gemini and ChatGPT
keys in ENV if you want to test." The ChatGPT key was exported as
`CHATGPT_API_KEY` — a name the product never read, the CLAUDE_API_KEY
lesson one vendor over; now honored second to `OPENAI_API_KEY`. The
live run reached OpenAI's API through the real wire and came back with
the account's own "no credits remaining" error, parsed into an honest
`KVASIR error:` line — auth, envelope and error path proven; the
answer path waits on credits. **Harness scar, recorded against
myself:** checking an env var's presence with zsh's
`${${(P)v}:-unset}` PRINTS THE VALUE when set — two keys landed in a
session transcript and had to be rotated. The safe form is a test,
never an expansion: `[[ -n ${(P)v} ]] && echo set`.

## Addendum — 2026-09-06 afternoon, ORACLE → KVASIR (v2.95.0)

David: "I'm concerned by the name conflict with the brand Oracle, and
wonder if there's a viking version of that greek name?" — then "do a
complete rename of ORACLE to KVASIR". The name: Kvasir, in the Norse
myths, was made from the truce of the two god-clans and was wise enough
to answer any question — the device's job in one word, and no dev-tool
product carries it (Mímir is Grafana's, Huginn is an agent framework,
Odin and Vala are languages).

**What a "complete rename" is.** Thirty-eight file moves and a
case-preserving substitution over ninety-seven files — code, tests,
labels, docs, images — with DB Studio handled by hand because "Oracle"
there is the database vendor. The interesting half is the three things
a user already HAS that the old name owns: a `.nmoxrack.json` with
`"type": "oracle"`, a keychain entry under `nmox.oracle.apikey`, and
`oracle.*` consent preferences. Each got a shim (a legacy-id alias in
the catalog, a keychain fallback-and-move, a preference key hop that
rides the existing userdir migration) and each shim a test whose
mutant dies by name. The rule: a rename that loses a saved grant, a
stored secret, or a mounted device is a data-loss bug wearing a
cosmetic hat.

**What stays.** History is not rewritten — changelog entries, dated
addenda and the version list keep the name that shipped. ⌘I answers
to "oracle" through the vocabulary synonym so muscle memory lands.

## Addendum — 2026-09-06 afternoon, the developer-evangelist docs pass (v2.94.0)

David, after the finish line: put on the senior Developer Relations
hat and make the docs and website package all it can be — current,
interesting, illustrated, demo material, tours, walkthroughs. Then, on
the first screenshot: "I really hate react; can we do Angular?" — so
every new picture and the demo script are Angular, the framework bet.
And on the AI device's name: ORACLE collides with a company; the
Norse answer is KVASIR (the being who answered every question), and a
complete rename is the next unit after this one.

**The survey said** (before any writing): the website had zero
screenshots; the README was a wall that interleaved the Homebrew block
with feature paragraphs; the front-page hero shots and the visual tour
were from July, before v2.0, and the tour still said 78 grammars and
88 spaces; four tutorials were bare; nothing walked the Task Board or
the presenting kit; there was no demo script. The coverage grid over
guide/README/tour/sink/tutorials made the gaps visible in one table —
worth doing again before the next docs pass.

**How it was built.** Three writers in parallel on disjoint files in
one worktree (tutorials; README + tour + index; website + demo script)
while the capture walk ran on the shipped 2.93.0. The walk's cost was
aiming: the Open Folder chooser refused every background route (raw
type, AX set-value, row select, row AXPress); the platform's own
`--open <dir>` handshake to the running instance opened the folder as
a project and the open hook aimed the rack. Two traps behind that:
`--open` on an already-open project fires no hook (the rack kept its
first in-memory patch through three "re-aims" until Close All Projects
cleared the way), and Close All Projects also closes the Welcome, Rack
and Browser tabs. The rack hero needed the React fixture's patch
re-dialed for Angular (SURGE `auto` → the project's `ng serve`, port
4200, SCOPE at the address) — a rack shot showing `vite / 5173` on an
Angular project would have been a lie in a picture.

**What could not be pictured.** The Show Keystrokes pill: from the
background, Escape arrives as an accessibility cancel, not a key
event, and the overlay window never appeared (CoreGraphics census: one
window). It was photographed in the v2.89.0 walk; this release
describes it in text and the alt reads what the frame shows. Bringing
the app to the front would have produced the picture and broken
David's no-takeover rule; the rule won.

**Lessons.** (1) A docs pass starts with a coverage grid and an image
inventory by date — the two measurements that turned "make it better"
into a list. (2) The demo project is a product decision, not a
writer's default: the first draft reached for Vite + React because the
fixtures did; the framework bet says Angular, and a beat that depended
on a bundle resolving to a source file had to become the Language
Service's squiggle, which is the better Angular story anyway. (3) When
the writers cannot be messaged mid-flight, the merge is where the
direction lands — budget for it.

## Addendum — 2026-09-06 late morning, the pipeline under the ship-when-green rule (v2.88.0–v2.90.0)

Three releases in ninety minutes, each a pipelined branch forked from
the previous one's head and rebased `--onto main` past its squash by
`ship-branch.sh`: **v2.88.0** (the README motion: Copy Project Tree as
Markdown, bounded three ways, hardened by its own walk — the IDE's
`.nmox*.json` were listed as noise — and two lenses; the presenting
family on the front page and in the Kitchen Sink), **v2.89.0**
(Presentation Mode reaches the Terminal — the walk found the exact
class-name match reaching nothing, `ActiveTerm extends StreamTerm
extends Term`; the Agent Port reports `presenting`; the keystroke pill
finally walked through a `-Dnmox.keystrokes.linger` seam: a raw Escape,
a second 112×63 window, photographed reading `Esc`), and **v2.90.0**
(the reader's side: derived, gate-held contents blocks for the two long
documents; a docs index that had omitted eight of the eleven documents
beside it, now gated from the directory; the tour's presenting frame).
Two update gauntlets passed on the way (2.86.0→2.87.0, 2.87.0→2.88.0,
11/11, zero SEVERE).

Two process lessons. **The fold law bit back the day after it was
written**: a one-unit branch had made the queue three deep — the exact
shape called out on 09-05 — and was folded into the open PR (cherry-pick,
one item, a fresh full verify of the folded head). **A guard is a
freeze**: a chain front armed behind "start after PR N merges" fired on
the merge line while its worktree was being amended a minute later; the
delta was docs-only and gate-checked by hand, but the verified sha and
the shipped sha differed — so the next units go to ANOTHER worktree from
the moment a guard is armed, and a fold happens only before the gate is
armed, with its own full verify. Recorded in memory, not just here.

### The finish line (2026-09-06, 11:05 MT — David: "aim for a finish line for today")

Seven releases in one day from one persona ask — v2.87.0 through
v2.93.0 — with the pipeline finishing the last two on its own:
v2.92.0 (the engineering index made true and gated banner-aware; the
Markdown tree stats once per entry) and v2.93.0 (the front page points
at the two indexes it never linked; the 2.88.0→2.90.0 gauntlet recorded).
Three gauntlets passed across the day's own releases. The lanes caught
two more things before any tag: a `CommandExecutorReaperTest` flake on
macOS (rerun on the same sha, green — the v2.21.4 rule held) and a real
Windows-only bug in a day-old gate exemption (`release/website` matched
as a string; Windows paths read `release\website` — separator-normalized;
the CRLF trap's sibling, now in memory). Nothing was built after the
finish line was named; every worktree with a chain stayed frozen and the
close is this addendum, one commit, verified before its own ship.
- **Presentation Mode reaches the Browser and the Output window** — one
  product-wide state (`core.util.Presentation`, symmetric listeners);
  the page at 150% of the user's zoom, restored exactly; the Output
  font +10 pt through the platform's own push
  (`Controller.updateOptions(copy)`, decompiled) — because the first cut
  set the DEFAULT singleton and reached NO tab: every OutputTab listens
  to its IO's own options copy. The walk (run vite, present, photograph)
  found it; the same walk showed the follow's refusal being overwritten
  by the mode's own status a moment later.
- **Copy Project Tree as Markdown** (v2.88.0) — the README motion;
  `HeavyDirs` and the fence rule promoted to core on their second
  reader; the walk found the IDE's own workspace files listed as noise.

**The insurance verifies earned their keep — four of eleven were red**,
each a class worth naming: a scp-like remote regex was the ReDoS shape
(replaced by an index walk); a `double` field written from a listener
hop was `AT_NONATOMIC_64BIT_PRIMITIVE` (volatile, EDT-only by contract);
a lazily-built static overlay was `LI_LAZY_INIT_STATIC` (built under a
synchronized `setOn`, the PresentationMode idiom); and the night's own
PlainLabelGateTest refused `label.setText(text)` on a chord — the law is
the outcome. Two module floors tripped on pure-Swing shells and were
answered by named exclusions with reasons, never by lowering a floor.

**Walk laws recorded:** `pbpaste` transcodes to MacRoman in a non-UTF-8
shell (read with `LC_ALL=en_US.UTF-8`; ASCII files hid it for two
walks); the status line is seen by an `app_screenshot` taken right
after the gesture, never by an AX static-text probe; a painted tab
strip refuses AX clicks (the Window menu selects the tab); AX
`set value` never reaches a Swing chooser's model (raw-input typing +
a click-by-description does); a JVM's `-p`-less `ps` needs the full
command line to find the walk instance.

**David's refinement (09:30 MT):** "Stop stopping and waiting for
hours for the next shift" — the boundary is not the point, the ONE
gate is. A verified fold ships the moment it is green; the next branch
forks and keeps building while the chain flies. The 15:05 timer was
deleted and v2.87.0 shipped at 09:28. The update gauntlet then proved
it the close way — a stock 2.86.0 portable updated itself to 2.87.0
in-app, 11 of 11, zero SEVERE — while v2.88.0 (the README motion) sat
in its gate and v2.89.0 (the Terminal follows Presentation Mode — its
first cut matched the class NAME and reached no terminal, because the
terminal module's component is `ActiveTerm extends StreamTerm extends
Term`; the walk found it, the hierarchy is walked by name now) was
being built one worktree over.

## Addendum — 2026-09-06 morning, the developer-evangelist lens (v2.87.0)

David's ask, verbatim in spirit: put on the hat of a very senior
Developer Evangelist, decide what that persona needs to do the job, and
grant it. The job, enumerated before a line was written: live-code the
product on a projector, paste its code into a README at noon and a slide
at three, make screenshots for docs and posts, demo on a venue's wifi.
The grants that fell out are small and coherent because each names one
motion of that job and reuses a mechanism the platform already had:

- **Presentation Mode** — the room can READ it. The platform editor's
  `text-zoom` client property (the ⌥-wheel zoom) applied across
  `EditorRegistry` with a focus hook; live, non-persistent, restorable.
  Decompiled, not guessed — `DocumentViewOp.updateTextZoom` reads that
  exact key — and walked: `App.jsx` doubled on one menu press and
  restored exactly on the next.
- **Copy as Markdown** — the code can be SHARED. The one mime→language
  vocabulary (`LspLanguageIds`) as the fence tag, a small table where an
  LSP id is not a name GitHub renders, the trailing-newline law, and the
  CommonMark longer-fence rule a hand-typed fence gets wrong.
- **Save Screenshot…** — the screen can be SHOWN. The docs forge's own
  2x Swing painting as a user gesture: no capture permission, no desktop,
  no crop. Walked: a 2646×1658 PNG, exactly twice the window.

Two method notes. First, a persona lens turns "what should I build"
into "what does this job need", and the answer is usually three small
grants, not one speculative feature. Second, a popup-only action is
outside what this automation can open (a right-click would front the
app; Quick Search is undriveable — the v1.324.0 ceiling) — and the
answer was not to pretend a walk but to register the action on the
Edit menu too, for keyboard and menu users, which is also what made
it drivable (`app_menu` + `pbpaste`) — and the walk that allowed is
the third catch below.

Two catches worth keeping. Night unit 3's own gate rejected
Presentation Mode's first status text — `setStatusText(cond ? "…" : "…")`
has a variable at its head even when both branches are ours; lead with
the literal. And the kit wizards take FREE TEXT where the New Project
scaffold slugifies: the I18n Kit wrote malformed JSON for a name with a
quote and the Standards Kit malformed XML for a URL with an ampersand,
both found by extending the night's injection audit into the generators.

And the third catch was the walk's own: with Copy as Markdown on the Edit
menu the automation could finally drive it, and the first paste came out
tagged `javascript` for a `.jsx` file — the product opens JSX under the
JavaScript lexer's mime, so the mime vocabulary is coarser than the file's
kind. The unit test written that morning had passed on a `text/x-jsx`
mime no `.jsx` file carries. The rule: where the lexer's mime is coarser than the file,
the fence reads the extension first. A test can only exercise the inputs
you imagine; the walk hands you the real one.

### The rest of the morning (units 7–14, v2.87.0 shipped at 09:28 MT as PR #700)

The persona kept paying. After the three grants, seven more units in
the same shift — each a daily motion of the same job, each reusing a
mechanism the platform already had:

- **Save Editor Screenshot… / Copy Editor Screenshot** — a slide wants
  the code, not the IDE: the editor area's selected tab alone at 2x
  (the v2.83.0 activated-if-editor-else-selection rule as a pure
  function), named after the document; the clipboard variant is an
  image-ONLY transferable. Walked: 1828×1404 = exactly 2x the tab,
  both to disk and to the clipboard (`osascript 'clipboard info'`).
- **Copy as Markdown with Link** — the block plus the GitHub
  `blob/<branch>/path#L3-L14` link from disk facts alone
  (`core.util.GitLink` pure over every remote form, GitHub-only by
  design; `GitFacts.originUrl` bounded, worktree-aware, the `commondir`
  pointer confined like ledger 43's `gitdir:`). The branch, not the
  sha: a local sha never pushed is a 404 dressed as a permalink.
  Every un-vouchable rung refuses and copies nothing. Walked both legs.
  The arc review added a rung: an UNSAVED buffer refuses (the block
  would be the buffer while the link names the committed file).
- **Show Keystrokes** — the presenter's chord pill via the toolkit's own
  AWTEventListener, chords-and-function-keys ONLY so typed text never
  reaches a projector; `core.util.Chords` promoted from the v2.64.0
  sheet as the one vocabulary. NOT walkable in background mode (a chord
  arrives as an AX action, not a key event; the pill is a 1.6 s separate
  window) — recorded as such, until a walk seam closed it the same
  morning (v2.89.0): `-Dnmox.keystrokes.linger` holds the pill, a raw
  Escape reaches the listener, and the second window photographs as
  `Esc`. A record that says "not walked" is an invitation, not a verdict.

## Addendum — 2026-09-05/06 night, the markup-render class closed (v2.86.0)

The night shift after v2.85.0 shipped had one theme, closed end to end:
the v1.208.0 fetch class — Swing painting any component text that
BEGINS with `<html>` as HTML — across every sink the product feeds
external text into. The units, in order: the plain-message sweep
(PlainDialogs over 74 dialog sites), the dialog-constructor law
(balanced-paren scan past the anchored-regex blind spots), the status
line (PlainStatus, the leading-space guard), labels/buttons/tooltips
(PlainText.plain / PlainTables.plain), the escape hardening + eight-
escaper consolidation, and combo renderers. Then the class documented
as a codebase-guide house law, and four sibling injection classes
swept clean.

Three lessons worth keeping:

- **A passing gate can hide an ineffective fix.** The first cut wrapped
  a label as `PlainTables.plain(new JLabel(text))` and the gate went
  green — but `BasicHTML` installs the html view when the TEXT is set,
  so the property landed one step too late and the label still rendered
  markup. Only opening a project directory literally named
  `<html>PWNED` in the running app exposed it. The property is right
  only for a renderer (per-paint setText); a plain label/button guards
  its TEXT, order-independent. Probe the mechanism, then WATCH it in
  the live app — a gate proves the shape, not the effect.

- **A census sees only the sinks it names.** The JLabel census missed
  that the recent-project rows are real `JButton`s, and an
  `AbstractButton` renders `<html>` exactly as a label does. The walk
  found the whole second sink family the census could not. When you
  close a class, enumerate the sink family from the platform's
  behaviour (a probe of each component type), not from the sites you
  happened to touch.

- **A hostile-named fixture can split under you.** The first fixture,
  a directory named `<html><b>bold</b>`, does not exist as one
  directory: `</b>` contains a `/`, so the filesystem made
  `<html><b>bold<` containing `b>`, and the leaf name was the harmless
  `b>` — the walk "confirmed" nothing until the fixture was corrected
  to `<html>PWNED` (no slash). Check what the OS actually created.

The Windows lane earned its keep again on the v2.85.0 ship itself: a
new v2.85.0 test searched source for `"\n    }\n"` (a newline AFTER the
brace) without normalizing CRLF, and `.gitattributes text=auto` gives
the Windows checkout native line endings, so `indexOf` returned -1 and
`substring(start, -1)` threw — only on windows-latest, past fourteen
green macOS insurance verifies. The fix is the CRLF normalization its
sibling gate tests already carry; the fragile shape is specifically a
newline required after the brace, not a search that ends at the brace.

## Addendum — 2026-09-05 (evening), the pipelined branch after v2.84.0 (v2.85.0)

The first eight-hour shift shipped at T-5h and kept building; this is
what the remaining hours built, in a branch forked from the shipped
head and rebased past the squash the moment it landed.

**The walks paid four times in ninety minutes.** API Studio ~45
releases on (a live local server; the find: a copy notice ERASED the
response verdict until the next send — a transient-notice model now,
the verdict comes back). The Environment Doctor (101 probes read
through the table; three real tools read as failed probes because the
dialect was wrong — `lua -v`, `odin version`, `instantfpc -h`). The
Docker Panel (reached by its tab: "ENGINE: checking…" over an empty
pane until Refresh All — its refresh ran only from the open-action,
the verbs and the off-by-default timer; the first SHOW refreshes now,
never construction, never open-but-hidden). And the boot LOG the walks
left behind: 237 WARNING lines, 229 of them TM4E "No grammar source
for scope" for forty-two scopes vendored grammars and the platform's
markdown fences include and this product never shipped — forty-two
scope STUBS (empty grammars registered for their scope names, the
embed idiom) plus two positions on the JS fold/braces rows took a fresh
boot to two warnings, both the platform's own.

**The wall behind the last warning.** One WARNING per file open was a
stack trace: "Could not find a valid TypeScript installation". The
global typescript beside the language server was 7.0.2 — the Go port,
no tsserver — because `typescript@latest` on npm IS 7.0.2 now (the F5
watch trigger, fired under the plain package name), and the product's
own installer had installed it unpinned. The editor's TypeScript
intelligence had been dead on the machine the product is built on,
silently. Three fixes: the catalog pins `typescript@5`; a pure
precheck reads the same candidates the server does and refuses a
tsserver-less typescript BEFORE the spawn; a once-only balloon names
the version and installs 5 on click. The lesson beside F5: **a
version pin the product depends on must be a pin the product's own
installer writes** — the ceiling in the templates never reached the
LSP catalog.

**The first-show sweep.** Every suite tab reached through the Window
menu on a fresh userdir after the Docker find: all honest; the one
copy find ("1 pieces") became the plural law — `core.util.Plural`,
seven sites, a repo-wide gate for the nouns the sweep fixed.

**The wizard loops, walked (units 27–29).** New Project ▸ Vite + Vue driven
through accessibility — the template list's rows carry their text as
their DESCRIPTION — install included, then ▶ → Vite → the Browser at
`[::1]:5173` → ■ → `[exit 143] stopped`: the product's own path from
nothing to a served page, clean on the pipelined bytes — and then
Svelte 5 and Solid the same way, three framework loops through the
one New Project surface without a find; then Express and Vanilla
(8080 held, http-server on 8081, the chip reading the banner's port)
with the find both shared: `?? package-lock.json` on a fresh
scaffold, because the initial commit precedes the install — now a
guarded amend folds the lockfile in (one commit, ours, no remote,
lockfile-only diff, else it stays untracked). And the spawn-site
ledger's builder scan matched a substring that a line break defeats:
two files had evaded it since v2.39.1, both blessed now under a
whitespace-tolerant matcher. And the learning-space loop walked
clean end to end — until Check My Work passed 3 of 3 on the
untouched seed: two task checkpoints that could never fail (a
double-escaped `\\n` in an absent clause; a contains the seed
already satisfied), shipped in v2.39.1 and blessed by a walk that
checked the work after doing it. The law that came out: a task
checkpoint must fail on its own seed, a guard must pass on it —
gated through the real runner, and written on the page that
claimed to hold the schema and didn't. Two smaller finds rode the
same walk: the manager's header named itself to screen readers with
a constant instead of its text (now a ui-wide gate), and the
footer's "(no package.json)" beside a learning space — the
polyglot IDE's footer measuring every aim by one manifest. The
Experiments loop then read "Browse 92 Learning Spaces…" beside a
93-space catalog — the docs-count rot one layer in, now gated across
every module's string literals. The review of the fresh code found
the branch's one real bug in its riskiest unit: resource updates and
keepalives bypassed the per-stream backlog cap the log lines
honored — one enqueue path now, every frame kind bounded and the
overflow announced — and the precheck's unbounded read of a
project-controlled package.json, bounded. The Help menu walked
last: the shortcut sheet had never listed the Welcome's own doors
(they live in the global Shortcuts folder, not the profile's
Keymaps) — it reads both now; and the Check My Work report, a String
laid out as a JLabel per wrapped fragment, became a plain text area
before a drop-in catalog's `<html>` hint could render; the Task
Board walk found four text areas with no accessible name — a gate
now, product-wide; the same lens counted 46 inputs with neither a
name nor a labelFor (the wizard's own fields among them) — all
46 named from their dialogs' own labels, and 26 tables, lists and
trees after them — three gates hold the name law over the whole
input family now. One
observation recorded, not judged: after the wizard the platform's
Projects, Files and Services windows appear in the left column
beside Project Studio (the OpenProjects bridge lets projectui open its
own windows on the first project open) — whether the chrome pass
(v1.11) should hide them is David's call.

**When the fold came.** The branch closed at 21:35 MT on 2026-09-05
with forty-four units, twenty walks and fourteen insurance verifies
(one red — SpotBugs on a runtime-built option compared by identity —
fixed before the next), the day shift's second branch built entirely
while v2.84.0 flew; it ships as v2.85.0 at the night shift's start
(one gate per shift, the pipelined branch riding the next), and the
night's first unit — the plain-message sweep over the 66 dialog sites
that still hand external text to a String message — begins in the
next worktree before that gate opens.

**Method notes.** A Swing JTable reads through AX as rows of AXCell
whose VALUE is 0 and whose DESCRIPTION is the text; a JTree's rows are
not selectable by AX hit-test; dialog buttons press by DESCRIPTION,
never by index (the same index was Close under one dialog shape and
Stop under another); the menu bar is sometimes not exposed to AX in a
fresh instance — the Welcome's door buttons and the Window menu are
the two roads. And two insurance verifies inside one shift: the first
found two SpotBugs findings; the second proved the branch after the
walks' fixes.

## Addendum — 2026-09-05, the first eight-hour shift (v2.84.0)

David's three calls at the shift's opening (15:10–15:20): a shift is
EIGHT HOURS and gets ONE release; a release in flight is no reason to
idle; use the clock. Everything below accumulated in one worktree and
shipped as one gate.

**The Agent Port pushes (units 6–8).** `resources/subscribe` and the
Streamable HTTP GET stream: the port's first server-to-client channel,
carrying only `notifications/resources/updated` frames for subscribed
URIs — runs, servers, diagnostics, history, the last failure, the
editor, and `nmox://context` behind all of them. The design kept two
laws: the frame writes ride one named daemon (LiveRuns fires on the
EDT; a socket must never be written there), and every watch has its
remove (DiagnosticsBus gained `removeListener` to make that true).
Proven twice — over a real socket in AgentPortStreamTest, and with the
official SDK client: a ▶ pressed in the IDE arrived as `nmox://runs`
within the second. The review capped streams at eight (503 beyond) and
blessed the one thing a cap cannot fix: a subscriber that stops
reading stalls the push daemon's writes and nothing else. One harness
lesson cost an hour: a mutant that served the stream to a refused
caller handed a discarding body handler a body that never ends, and
the mutant run hung until every security request got a five-second
leash — a test that can wait forever is a test that will.

**The official client (unit 3).** The curl walks of v2.77.0 and
v2.79.0 never exercised a real client's handshake; the
`@modelcontextprotocol/sdk` StreamableHTTP client did, and every
primitive answered: twelve tools, nine resources and two templates,
three prompts, the argument refusal as a typed `-32602`.

**First Steps knows the port (unit 2).** A sixth Welcome step with a
ui-side door over the rack's action (the mcp package is not exported,
so the started-once record is read by preference path) — and the
door gate's blind spot: it read only actions that had menu shadows;
a door with no menu item is registered just as well, so the gate now
reads the layer's nested form. Seen live in the walk's capture:
"FIRST STEPS — 2 of 6", the agent row ticked.

**The walk's find, fixed at the source (unit 10).** The Angular loop
re-walked clean on the day's bytes (Angular 21 on node 24 — the CLI's
node floor and npm 11's own install failure both external, both
recorded), and `run_history` called the user's ■ `failed [1]`. The
executor knew it had killed the process and told no one; the recorder
read the exit code. One line changed hands: the handle marks the kill,
the exit line reads `[exit N] stopped`, and the recorder, the history
tool, BLACKBOX and ORACLE's failure context all learn the difference
from that line — a stop is the latest verdict and never a failure to
explain. The lesson is the v2.69.15 faceplate law applied one layer
down: a verdict belongs where the knowledge is, and the executor is
the only party that knows a kill from a crash.

**The rest of the server (units 12, 15).** `completion/complete` and
logging — the two MCP capabilities the port lacked — both bounded the
house way: completions capped at a hundred with the honest total;
logging at `info` by default so a token holder hears runs start and
end and nothing else, the debug firehose on request and bounded per
stream (pending until WRITTEN, overflow counted and announced, never
silently lost).

**The hostile lens found the env file (unit 17).** `search_text` read
every text file under its cap, `.env` included; the editor's env law
(v2.31.0 — a key's name, never its value) had a way around it one
tool over. Secret-bearing files are now a named class — the `.env`
family, rc files carrying auth tokens, private keys and certificates
— never searched, never counted, never completed, and refused by
`outline` before the index reads a byte. The lens to keep: **every
new read surface is a new disclosure path for every old secret law**
— sweep the laws, not the feature.

**The shift review (unit 18).** One writer daemon for all streams was
the v2.84.0 design's blessed limit ("a subscriber that stops reading
stalls the push daemon's writes") until logging made a slow client
ordinary — and a stalled writer also stalls the keepalive that exists
to notice dead clients. Per-stream writers: a stuck agent stalls only
itself. The equivalent-mutant lesson repeated once more in this code:
a `closed` flag checked before `execute` made the
RejectedExecutionException catch unprovable; the flag went, the catch
is the mechanism, and the snapshot-vs-drop race it guards is pinned
structurally because it has no deterministic reproduction.

**The second walk's find (unit 21).** The dialog's disclosure gained a
sentence and stopped fitting: an `<html>` JLabel lays its text on one
line, the line outgrew DialogFit's 0.8-screen clamp (v2.69.7), and
the clamp did what it promises — a scroll pane — with the disclosure
clipped mid-word. A width-bounded body wraps, and the probe that found
the working shape is worth keeping: Swing's CSS honors a UNITLESS
`width: 720` on a body and silently ignores `width: 720px` (one line,
935 px), as it ignores the same on a `div` or a `p`; a `<table
width>` works too. The comment at the site says so, because the
units-bearing spelling is the one every hand would reach for.

**Two lessons from one unit (unit 22).** Outline subscriptions follow
their file (a bounded poll, containment before any read), and the
proof protocol paid twice in ten minutes: the containment mutant
SURVIVED because the fixture escaped to a path that did not exist —
the missing-file law masked the containment law (test each guard with
an input only IT refuses); and the mutant runs surfaced a flake the
green runs had hidden — `drop()` ran inside the stream's own writer
task and `shutdownNow` threw away the frames queued behind it, the
test barrier included. A mutant run is also a stress run; a timeout
under one is a finding, not noise.

**The rest (units 1, 4, 5, 11, 13, 16).** A sixth Welcome step; the
status-line chip (a port that can read the IDE is never invisible);
the dialog's honest disclosure; the story's Agent Port scene. The Workbench a11y contract polls for
the run's own Stop (the v2.82.0 law's sibling); `initialize`'s
instructions name every tool, pinned; the tutorial's dialog shot with
the token redacted under the forge property, pinned by a real-port
test — a screenshot is a file that outlives the port.

**The shift's shape (for the next one).** Twenty-nine units between
15:15 and 18:00, one worktree, one verify, one gate — folded at
T-5h, not T-2h, because the arc was complete, the insurance verify
was green, and every hour after the fold builds the NEXT release in a
pipelined branch instead of waiting on this one. What the clock
bought: the insurance verify at 17:44 — twelve minutes that found two
SpotBugs findings the unit tests never see (a lazily published
scheduler, DC_PARTIALLY_CONSTRUCTED) three hours before the chain
would have died on them. What the walks bought: three instances,
every one with a find the tests had blessed (a stop recorded as a
failure; a dialog that outgrew its screen clamp; a process name that
changed under the automation). The rhythm to keep: build with tests
→ mutants → walk on the assembled bytes every four or five units →
an insurance verify at mid-shift → fold when the arc closes → the single chain →
the next shift's branch forked from the shipped head while the gate
runs.

## Addendum — 2026-09-05, the tenth parallel batch (v2.83.0)

Built beside v2.82.0's chain: the Agent Port arc's review.

**The review (unit 1).** Two lenses over v2.77.0–v2.82.0 — security
and bounds; protocol conformance. One find, fixed: `URLDecoder` is a
form-encoding decoder and turns `+` into a space, so the resource
template `nmox://outline/{file}` could not address `a+b.js`; the tail
now keeps `+` literal and decodes only percent-escapes (mutant by
name: the raw decode dies on the new case). Verified clean: the
transport refuses in the right order (Origin, token, method, cap) and
its last-resort net answers JSON-RPC rather than dropping the socket;
`tools/call` turns a handler throw into `isError`, never a protocol
error; `outline` resolves real paths and refuses outside the aim;
`search_text` walks without following symlinks and reads only under
its caps; `editor_state` never blocks an HTTP thread past 3 s; the
ledger bans every write and stop primitive in the package.
Blessings: a looping agent can keep its own port busy (`search_text`
is bounded per call; loopback; the user's own token) — no other
surface slows; `find_symbol` and the ⌘I bridge share the index's
`synchronized` refresh, bounded by the 2,000-file cap.

**The gauntlets (unit 2).** The CI update gauntlet ran after each
release today and passed six times in a row — stock 2.74.0 → 2.75.0
… stock 2.79.0 → 2.80.0, each updating in-app and booting clean.
Recorded from the workflow's verdicts, not re-run locally.

**No walk this batch.** A one-character decode fix under an existing
protocol test.

## Addendum — 2026-09-05, the eleventh parallel batch (folded into v2.83.0)

Built beside v2.83.0's chain.

**The walk's honest null, made useful (unit 1).** `editor_state` read
`TopComponent.getRegistry().getActivated()`, which is focus — and
focus sat on the Welcome while server.js showed in the editor area,
so the tool said `activeFile: null` beside one open file. The rule is
now the editor's, not focus's: the activated component when it is an
editor tab, else the editor mode's selected tab (`WindowManager.findMode
("editor")`), pure and pinned (`activeEditor`), with the fallback's
mutant dying by name. An agent asking "what am I looking at" gets the
file on screen.

**No walk this batch.** The rule is pure; the EDT snapshot around it
is the v2.78.0 one the walk already exercised.

## Addendum — 2026-09-05, the twelfth parallel batch (folded into v2.83.0)

Built beside v2.84.0's chain: the day's own flake, explained.

**A machine-wide census is not a test of this process tree (unit 1).**
`ProcessSupportTest.shouldKillGrandchildHoldingPipeOnTimeout` went
red twice today under load — once in a pre-verify, once in a runner's
front — each time naming three living `sleep` pids as orphans. They
were not orphans: they were the ship pipeline's own `sleep 10` polling
loops, born after the test's baseline census and alive inside its
15-second grace. The product's kill was correct both times; the
test's census was the whole box. The grandchild now sleeps 617 s and
the census counts only sleeps carrying that argument. The proof took
two tries: three `sleep 10` loops beside the test did NOT fail the old
census (a foreign sleep only counts when it is born inside the ~0.6 s
between the baseline census and the first re-census, after which the
15-second poll never empties — a 6%-per-loop chance, which is why the
day saw two reds in five core runs); a decoy that spawns a `sleep 3`
every 0.2 s is born inside any window, and under it the old census
fails and the new one passes, deterministically. The earlier
diagnosis ("the load flake") was wrong in the way flakes usually are:
the failure was real and deterministic given the box's state, and
the state was ours.

**No walk this batch.** A test census, proven by decoy.

**The fold (David's call, 14:50).** Three batches had queued behind one
gate and a runner was shepherding them one release at a time — the
opposite of "bundle the batches into one gate". Batches 2830, 2840 and
2850 were already a linear chain, so they ship as ONE release, v2.83.0,
and nothing new is built until the queue is empty. The efficiency
problem was never CI's; it was one release per batch.

## Addendum — 2026-09-05, the ninth parallel batch (v2.82.0)

Built beside v2.81.0's chain, in the fourth worktree again.

**The Agent Port gets its tutorial, and the README its section (units
1–2).** Eight releases into the Agent Port arc the README still did not
name it — the user guide and the Kitchen Sink did, the front page did
not. The tutorial follows the house shape (do/see, the config snippet
with placeholders, the roster table, a curl walk, the refusals table),
and AgentPortDocsTest makes it a gate in both directions: the code's
rosters must appear in the page, the page's table must be exactly the
code's roster, and the snippet must never carry a token-shaped string.

**The review of v2.81.0 (unit 3).** Verified clean: `packageManagerOf`
answers null without a package.json (a Cargo project is not "npm");
`run_history` resolves an exit to the latest launch AT OR BEFORE it, so
a device relaunched after an exit never claims the newer command; the
seamed detectors keep the disk walk out of the pure tests. One
blessing: `run_history` reads the recorder's whole timeline under its
monitor and folds newest-first afterwards — the timeline is bounded by
the recorder's own cap.

**No walk this batch.** Docs and a gate.

## Addendum — 2026-09-05, the eighth parallel batch (v2.81.0)

Built beside v2.80.0's chain, in a sixth worktree.

**The Agent Port's orienting answers get their last two facts (units
1–2).** `project_state` names the toolchain (`ProjectInspector`'s kind
through a seam, the tests handing in answers) and the Node package
manager only where a package.json exists — a Cargo project has none,
and null is the honest value. `run_history` reads the flight
recorder's timeline newest first; the first cut put the recorder's
`[exit 0]` line where the command belongs — an agent reading "FORGE ok
[0] [exit 0]" learns nothing — so an exit resolves to its device's
latest launch at or before it, the rule `last_failure` has used since
v1.52.0. Three mutants by name: the ERROR filter, the order, the
resolution.

**The review of v2.80.0 (unit 3).** Verified clean: a templated read
percent-decodes the tail and a malformed escape names nothing rather
than throwing; the prompt's argument name stays the agent's while the
tool keeps its schema; the ledger's new bans matched nothing in the
package (the walk and the read are the only I/O). One blessing:
`FlightRecorder.parseExit` went public for the mcp package — it was
package-private only by accident of history.

**No walk this batch.** Both answers are pure folds over records the
v2.77.0 and v2.79.0 walks already proved reachable.

## Addendum — 2026-09-05, the seventh parallel batch (v2.80.0)

Built beside v2.79.0's chain, in the freed third worktree.

**The Agent Port's last two primitives grow up (units 1–3).** Resource
templates make the argument-taking tools browsable
(`nmox://outline/{file}`, `nmox://search/{query}` — the tail
percent-decoded, an empty tail and a malformed escape both -32002 by
naming nothing); the first argumented prompt (`where_is`) keeps the
prompt's vocabulary (`name`) apart from the tool's schema (`query`) and
refuses a missing argument as -32602 by name; the read-only ledger
bans every `Files` mutator, the stream writers and `AtomicFiles` in
the package, because two tools now read the project and the law must
name the ways to write it before anyone reaches for them.

**The review of v2.79.0 (unit 4).** Verified clean: `Files.walk` does
not follow symlinks (a link to a large tree is not walked); the size
cap is read before the bytes; `outline`'s containment runs on
`toRealPath()` so a symlinked escape resolves outside and refuses.
One blessing in writing: the NUL probe reads the first 8 KB — a file
whose first binary byte sits past that is read as text, bounded by the
256 KB cap either way.

**No walk this batch.** The transport is the v2.77.0 walk's; the
template read and the prompt argument are protocol tests over the real
handler.

## Addendum — 2026-09-05, the sixth parallel batch (v2.79.0)

Built beside v2.78.0's chain, in a fifth worktree.

**The Agent Port reads files the way the IDE does (units 1–2).**
`outline` is the Navigator's extractor behind the seam (the seam grew
its second method; the fakes in the tests became anonymous classes —
a functional interface was a convenience, not a contract), with
containment on `toRealPath()` so `a/../../etc` and a symlink out of
the project both refuse before any read. `search_text` is a bounded
literal grep in the rack (pure `TextSearch`): the same skip list as the
index, a NUL probe for binaries, and an EXACT `truncated` — the first
cut set it whenever the cap was reached and a file with exactly `cap`
matches would have lied; the test caught it before the mutant did.

**The review of v2.78.0 (unit 3).** Verified clean: `editor_state`'s
FutureTask is cancelled on timeout so a late EDT never runs it into a
dead answer; `find_symbol` blocks on the index's own `synchronized`
refresh — bounded by the 2,000-file cap, and the ⌘I bridge takes the
same lock, blessed. One blessing in writing: the provider holds its
OWN ProjectSymbols cache beside the jumpto provider's — two bounded
walks of one tree rather than a shared mutable index across modules.

**The walk (wt5 bytes = v2.78.0 + v2.79.0, one throwaway instance,
background mode).** `--open <dir> <file>` in ONE flag (two `--open`
flags are refused by the launcher); the Agent Port's config read the
System Events way again — the text control surfaced as `text field 1`
this time where the v2.77.0 walk saw `text area 1`, so read whichever
`entire contents` names. Over curl: `find_symbol check` →
`checkout (function) — shop.js:4`; `outline shop.js` → Cart (class)
/ total (method, depth 1) / checkout; `outline ../../.zshrc` →
`outside the aimed project`, never read; `search_text "is live"` →
`server.js:2` with 2 files scanned; `editor_state` → server.js open,
`active:false` because the Welcome held activation, `activeFile`
null — the honest answer; `tools/list` eleven, `resources/list`
eight.

## Addendum — 2026-09-05, the fifth parallel batch (v2.78.0)

Built beside v2.77.0's chain, in the third worktree.

**The Agent Port learns the editor's own index (units 1–2).** Two
read-only tools the Agent Port's first three days never had:
`find_symbol` (the v2.49.0 ProjectSymbols index behind a new
`core.spi.SymbolIndex` seam — the editor module provides, the rack
consumes, the soft-dependency idiom of v1.46.0; prefix before
substring under the bridge's folding; the limit capped at 100; the
walk's file cap reported as `truncated`) and `editor_state` (the
window registry read on the EDT through a FutureTask with a 3 s
leash; a timeout answers a `note`, not an empty list — "could not
look" and "nothing open" are different truths). `ide_context` carries
`activeFile`. Five mutants by name: the prefix ranking, the limit cap,
the unavailable branch, the resource binding, the folded field.

**The review of v2.77.0 (unit 3).** Verified clean: the census gate's
population is the source annotations, its exemption list is checked
for staleness both ways; API Studio's `menuMask()` mirrors
RackTopComponent's headless fallback exactly (a local variable of the
same name reads the method — legal, and the contract test compiled it
under both); InfraPalette's drag flag is skipped only where JList
would throw; `live_runs` reads the registry under its own lock and
never holds it across the JSON build.

**No walk this batch.** Both tools answer through the same transport
the v2.77.0 walk proved by curl; their shapes are pinned by the schema
contract and the protocol tests over the real server.

## Addendum — 2026-09-05, the fourth parallel batch (v2.77.0)

Built beside v2.76.0's chain, in the other worktree.

**The Agent Port learns what is running (unit 1).** `live_runs` (and
`nmox://runs`) lists every LiveRuns entry with its label, "since HH:mm"
and the epoch start; `ide_context` gains `runCount` + `runs`. Read-only
by construction stayed the law: the ledger test now bans
`LiveRuns.stop`/`LiveRuns.remove` in the mcp package — the mutant that
planted a stopAll in the tool died by name. Five mutants total.

**The name law made total (unit 2).** WindowNameLawCensusTest reads
every `@TopComponent.Registration` in `*/src/main` and demands a
`*A11yContractTest` that constructs it, or a written exemption. The
population is the source, not a hand list, so tomorrow's window fails
the build until it is under contract. Writing the studio contracts
found the thing the census exists to find: API Studio and the Infra
Designer could not be CONSTRUCTED headless (Toolkit menu-mask read;
`JList.setDragEnabled(true)` refuses without a display) — a window the
contract cannot reach is a window no gate covers. Both now take the
RackTopComponent idiom (headless → the cross-platform mask; no drag
flag without a display). The Browser is exempt with its reason.

**The review of v2.76.0 (unit 3).** Verified clean: LiveRuns listener
symmetry holds in every window that subscribes (Tests, Workbench, NPM
Explorer add on open and remove on close; StopRunAction's one listener
lives for the session, blessed — one toolbar action per JVM);
`SCRIPT_BY_RUN` entries drop at exit so `runningSince` can never name a
finished run; the tooltip's since string is local-zone by the v2.73.0
rule. **One flake recorded, not excused:** v2.76.0's first windows
lane failed WorkbenchRunningRowsTest on the serving row's Open button
(the run's row, the Stop button and the RUNNING section all present;
the serving absent from the snapshot the refresh read); the same test
was green on the previous windows lane, is green 8/8 locally in the
lane's own alphabetical order, and touches no code this batch or the
last changed. Rerun on the same sha before the tag, per the v2.21.4
law. If it recurs, the suspect is the refresh reading
LiveServings.find() before the registry's notifier has delivered —
a drain that makes it deterministic is the tell of a real race
(flaky-test-can-hide-a-real-bug).

**The walk (wt4 bytes, one throwaway instance, background mode).**
▶ ran `npm run dev`; Tools ▸ Agent Port (MCP)… opened; the dialog's
Copy Config button is not AX-pressable (the Exit-IDE class) but its
config text area IS readable through System Events — `text area 1 of
scroll area 1 of window "Agent Port (MCP)"` (the scroll area is the
parent; the bare index is "Invalid index"). With the token held in a
shell variable and never printed: `live_runs` answered
`Run — batch-walk6 (since 12:24)` with the epoch start, `nmox://runs`
was byte-identical, `ide_context` said `Running: 1 command`, a
tokenless call got 401; after the ■ (AXPress) `live_runs` answered
"Nothing is running." and the watcher saw the node tree gone. Two
legs stay automation-unreachable in background mode and are pinned at
unit level: the ■ tooltip (a dwelling hover is display-scope) and the
NPM Explorer's "● running since" marker (a JTree row gesture).

## Addendum — 2026-09-05, the third parallel batch (v2.76.0)

Built beside v2.75.0's chain. Smaller by design: the alternating
rhythm means each batch is whatever fits the other batch's pipeline
window, and this one fit the name law's last windows and a review.

**The name law reaches the ui and editor windows (unit 1).** Headless
contract tests over the Welcome, IRC and the Tests window: every button
each paints at construction is named. With v2.73.0's Workbench,
v2.75.0's rack windows and NPM Explorer, every window the product
constructs headless now answers the rack's v1.41.0 law.

**Since when, everywhere (units 2–3).** The ■'s tooltip names each run
with its start ("Run — shop (since 10:41)"), and the NPM Explorer's
running marker reads "● running since 10:41" — the Workbench had it
since v2.73.0; the two other faces of the same registry caught up.

**The review of v2.75.0 (unit 4).** Verified clean: the forge's seeded
run is a no-op killer that the forge's own exit reaps; the chip's menu
items lead with fixed text (the prefix rule, decompiled in v2.70.0)
even where the tooltip needed escaping; `markStoppedByUser` sits in
Stop All's loop only, never the shutdown reaper's (a verdict at exit
is meaningless).

**No walk this batch.** The three units are a headless contract and two
string suffixes over a registry the v2.73.0/v2.75.0 walks already
exercised live; the tooltip and marker shapes are pinned by name
(LiveRunsTest, NpmRunLaneTest) and the mutants for each died. The next
walk instance batches these with whatever the following batch adds.

## Addendum — 2026-09-05, the second parallel batch (v2.75.0)

Built beside v2.74.0's chain the way v2.74.0 was built beside
v2.73.0's — the alternating-worktree rhythm is the shift now.

**The review's finds.** The ⇄ chip's tooltip builds `<html>` from
serving titles and URLs, and since v2.70.0 a title can carry an npm
SCRIPT NAME from a cloned package.json: a `<img src>` script would have
rendered in the tooltip — the v1.208.0 fetch class one component over
from the trees the v1.306 gate covers (unit 1; escaped, mutant by
name). The rack's own Stop All reached devices through `panic()`, the
internal cancel, so after a user's Stop All every device read OK or
FAIL while the faceplate STOP and the toolbar ■ read STOPPED (unit 4).
The first fix routed it through the ■'s door and would have killed
asynchronously, leaving the bounded panic nothing to wait on — the
v1.44.0 orphan guarantee, measured, silently gone; the shape that
survived is a flag-only hook (`markStoppedByUser`) set before the
unchanged panic. **A law with two halves (mark, then kill) must be
addable one half at a time.**

**The name law, wider (unit 3).** Headless contract tests over Task
Rack, Project Studio, Block Studio and the NPM Explorer: every button
each paints at construction is named. They passed on the first run —
the earlier passes had paid.

**The forge paints RUNNING (units 2, 5).** The docs forge's workbench
shot could never show the RUNNING section (nothing runs during a
forge boot); `-Dnmox.shots.fakerun=<label>|<url>` seeds one run and its
serving before the first tab is painted, and the script asks for it —
the guide's illustration now shows what the guide describes.

**The walk (unit 5, the forge boot).** This batch's app boot was the docs forge itself:
`scripts/docs-shots.sh` on wt4's assembled bytes (run from the tool
shell — under the interactive shell its own `mvn clean package` could
not read the provided-scope JavaFX jars, a harness fact, not a product
one), eleven tab shots regenerated, and the Workbench shot read "● Run
— meridian http://localhost:3000/ since 11:38 [Open] [Stop]" with the
⇄ chip lit — the seeded run painted as the guide describes; the shot
was looked at, not assumed.

## Addendum — 2026-09-05, the parallel batch (v2.74.0)

David, watching the pipeline wait: "I'll bet there are some things you
could do in parallel." There were. This batch forked from the long
shift's head while that PR was still in its gate, ran its reads and
drafts beside the chain, and ran its own maven only once the chain's
verify had finished — the pipeline's twenty idle minutes became units.

**The ■ is total (unit 1).** Two ledgers had blessed the rack's devices
as exempt from the toolbar ■ ("they have their own STOP"). Once the
Workbench listed every running command and ⌘I could stop any of them,
the exemption read as a hole: a SOLDER serving a site was the one
running thing the product would not stop for you. Now every
`RackDevice.exec` registers its run under the device's title, an
outside stop routes through `stopFromOutside()`, and `CommandDevice`
answers that with its own user-stop — the faceplate reads STOPPED, the
verdict never flips to OK or FAIL (the v2.69.15 law kept across the new
door). The test's first cut passed in 36 ms: the pending handle answers
"alive" before the spawn, so it had stopped a process that never
existed; a marker file the command touches now proves a real process
ran. A device run owns the serving its bus announced (unit 6:
`device:<bus>#n` ↔ bus), so it is one row on the Workbench, not two.

**Rows are doors (unit 2).** Every Workbench row's title became a
focusable button named "title — subtitle": the v2.69.9 lesson (a
painted row with a mouse listener is a door only a mouse can open) one
window over; the panel's click stays for the mouse.

**The review's finds (units 4–5).** Every refused Run raised a fresh
balloon, so three presses stacked three bell entries for one wall — one
live balloon per key now, the previous cleared. The NPM Explorer's tree
had only the double-click; Enter runs the selected script.

**The walk (unit 9).** One announced instance (verify C's bytes, throwaway
userdir, `--open` a start-script fixture): the ▶ ran and the Workbench's
RUNNING row appeared with Open and Stop; a press on the row's TITLE
answered as "AXPress on AXButton" and re-opened the page — the row is a
button now, not a painted label (the walk's whole point). The ■ over a
rack device, the balloon replacement and the Enter door stay at their
tests (no rack device dialed from this harness, no wall, no keyboard
input in background mode).

## Addendum — 2026-09-05, the long shift (v2.73.0, a several-hour batch)

David, after three one-hour batches: "these shifts are lasting about an
hour; I'd prefer you to work several hours — maybe you need more than
12 things per gate." So this batch ran through the afternoon in a
second worktree, forked from the morning PR's head while that PR was
still in its gate (rebase --onto past the squash once it landed),
with a full verify after every three or four units. Twenty-three units,
one gate.

**The arc: what the product is running for you.** Two batches had built
the ■'s registry; this one made it KNOWLEDGE with faces. The Workbench
gained a RUNNING section (units 1, 2, 5, 6): every command the product
started, joined with the ⇄ chip's servings by id (the ▶ and the NPM
lane register the serving under the run's own id), the rack's servers
as rows of their own, "since 10:41" on each, and real Open and Stop
BUTTONS (keyboard- and screen-reader-reachable — a context menu is a
mouse-only door), proven on a headless Workbench by pressing them.
⌘I reaches the same runs (unit 10: "Stop · npm run dev — shop since
10:41", Enter stops exactly that one). The Tests window got its own
Stop for test runs only (unit 3). Every lane the ■ knows also shows in
the platform's progress bar with a Cancel that IS the run's stop
(unit 12 — the ▶ had one since v1.2; the NPM lane and the installs
never did; the rack module gained the progress API for the wizard).

**The beginner's walls, all three with doors.** A run that could not
start (the tool not on PATH) now says so on the status line AND raises
a balloon whose click opens the Environment Doctor by its action id —
tools carries no dependency on the ui module that owns it, and the id
is pinned against the Doctor's SOURCE (units 4, 15). A Node Run with
declared, uninstalled dependencies — a clone, a wizard project whose
install was skipped or stopped — is refused out loud before it can die
in "Cannot find module", pointed at NPM Explorer ▸ Install, and offered
a balloon whose click IS the install through the trust-gated lane
(units 13, 17). The morning's run-while-installing guard was the second
wall; these are the first and third.

**The review's find (unit 9).** STOP reads STOPPED (v2.69.15) held for
rack devices but not one registry over: a deliberate Stop of a setup
install — from the new RUNNING row, ⌘I, the ■, the progress Cancel —
ended the process with the same exit code a crash would, and the
wizard's exit handler raised its "install didn't finish" dialog; a
stopped Focused Test read "FAILED [143]". LiveRuns now remembers a
user's stop (marked at every stop surface, consumed once by the exit
handler), and both report *stopped*. The batch also caught two of its
own gates lying: the progress gate's first mutant survived an order
check that never demanded the START (a handle created but never
started paints nothing), and the chord gate of the morning had read a
sibling module's target/ — both re-pinned (source, and the start).

**The walk (unit 16).** One announced instance of the assembled app (verify
D's bytes, throwaway userdir, `--open` a start-script fixture): the ▶
ran, announced, the Browser auto-opened; Window ▸ Workbench showed the
RUNNING section leading the page — "● Run — batch-walk4
http://localhost:63874/ since 10:43 [Open] [Stop]"; the row's Stop,
pressed by accessibility (it answered as "AXPress on AXButton 'Stop Run
— batch-walk4'" — the per-run name, though the truncated AX capture had
not listed it), killed the tree within four seconds, the status line
read "Stopped: Run — batch-walk4", the row lost its Stop and the ■
greyed. The Tests window's Stop, the balloons, the third wall and the
chip's Stop item stay at their tests (no test run, no missing tool, no
uninstalled fixture and no popup item reachable from this harness).

**Method notes.** A core timing test (ProcessSupportTest's
grandchild-kill) failed once inside a verify while leftover walk
watcher loops were still polling the box, and passed 3/3 alone in
2.5 s — kill every watcher before a verify; a timing test that fails
only under load and passes alone three times is a load flake. A gate
test committed red (unit 6's wiring gate still named a helper the same
unit had replaced) — the targeted run's failure line was in the
output and I read past it; every commit's own tests must be green in
the SAME output before the commit.

## Addendum — 2026-09-05, the bundled morning shift (v2.72.0, twelve units in one release)

Third run of the batch method in a day and a night. The ■'s registry,
built over the last two batches, paid off as KNOWLEDGE this morning: the
product can now answer "is this project still installing?" — and it
does.

**The units.** The v2.71.0 review (unit 1) found the run→script entry
put AFTER the spawn — the night's own synchronous-failure law, missed
one line over: a failed launch removed the entry before the put and
leaked one per failure. The NPM lane's `run`/`start` now arms the
Browser auto-open like the ▶ (unit 2 — the v1.212.0 "show me the thing
running" gesture, one door over). Unit 3 is the morning's substance:
the New Project wizard and the New Experiment dialog start an install
so the first Run succeeds (v2.36.0), and a ▶ or an Explorer
double-click pressed before it finished ran against a half-written
`node_modules` and ended in a wall of MODULE_NOT_FOUND; since the
installs joined the registry in v2.71.0 under ids their dialogs own,
`InstallGuard` refuses both lanes out loud while THIS project's install
is live (own path only — a sibling whose path merely starts the same
does not count; mutation-pinned), naming the ■ as the way out. Unit 4
made FIRST STEPS honest: the ▶ ticks "Run something" (the IDE lanes and
the rack are one mechanism, and the walk had shown the ▶ ticking the
old "in the rack" wording). Unit 5 measured futures F5:
`@typescript/native-preview` is `7.0.0-dev.20260707.2`, one binary
`tsgo`, no `tsserverlibrary.js` — the TS-5 pin still binds, the watch
stays recorded. Units 6–7 wrote the README's ▶/■ paragraph, ledger 87
(two stop registries, two populations, deliberately), and the guide's
guard and auto-open. Unit 8 gave the ■ a chord: ⌥⌘. (DA-PERIOD,
unclaimed in every shipped cluster layer and editor keybinding —
measured) as Keymaps shadows in all five profiles, the ui layer being
the house's home for cross-module chords; StopChordTest pins the
TARGET against the tools module's generated layer, and its first mutant
survived an unbounded folder search (the parity gate caught it; the
gate was bounded to the profile's own folder and re-proven).

**The walk (unit 9).** One announced instance of the assembled app (verify B's
bytes, throwaway userdir, `--open` a start-script fixture): the Welcome
read "Run something" in FIRST STEPS; the ▶ ran `npm start`, announced,
the Browser auto-opened the page, the chip lit; the ■ killed the tree
(the watcher read empty within four seconds, read BEFORE the quit so
the app's own exit reaper could not stand in for the button). Not
walkable by this harness: the ⌥⌘. chord (background input cannot send
⌘-chords — the shadow and its target are gate-pinned, the parity gate
keeps the five profiles identical), the NPM lane's auto-open (a JTree
double-click), and the install guard (no wizard from here); all three
live at their pure and lane tests.

**Method notes.** A `cp` to /dev/null inside the tool shell hung on
the interactive `-i` alias and stalled a whole call for two minutes —
`/bin/cp -f` or no cp at all; the law was already in memory and was
still missed. The batch cadence held (A after unit 7, B after unit 8,
the final one on the PR head).

## Addendum — 2026-09-05, the bundled night shift (v2.71.0, twelve units in one release)

The day's method ran again at night: one branch, twelve commits, a
full verify after every few units, one pipeline pass. The theme fell
out of the day's residue — the ■ that v2.69.10 gave the ▶ and v2.70.0
gave the NPM and test lanes became a product-wide law, and the review
found the phantom the shape had been hiding all along.

**The units.** The day chain's post-ship could not delete its own
branch because the worktree still held it (unit 1: post-ship detaches
the holder first, the ONE worktree it touches). The ■ said nothing
about what it would stop (unit 2: the tooltip names the runs with a
count, pure). NPM runs shared one Output tab while the ▶ named tabs per
run (unit 3). The v2.70.0 review (unit 4) found the running marker
parsing the script back out of the run LABEL — a script named with a
space, legal in package.json, never showed ● running and could not be
stopped from its row; the run→script map is structural now and the
lane test runs `my dev`. Then the sibling-registration lens once more:
`ng generate` (unit 5) and the four setup installs — New Project, New
Experiment, Project Configuration's add/remove, the language-server
installer — (unit 6) spawned with no stop on screen; each joined
LiveRuns, and LiveRunsLedgerTest made the law structural in the
v1.224.0 spawn-ledger shape: every `CommandExecutor.run` site registers
or carries a written `LIVERUNS-EXEMPT:` reason (the rack's devices have
their own STOP; HARBOR's docker verbs are fixed and the things that run
long are containers).

**The review's find (unit 7).** Reading the fresh registrations with
the hostile lens asked: what if the launch FAILS? `CommandExecutor.run`
answers a `pb.start()` IOException by calling the exit callback
synchronously, before it returns — so every "handle = run(…);
LiveRuns.add(…)" site (the ▶ since v2.69.10, the NPM lane, the Focused
Test lane, ng generate, the installs) withdrew a run that was not there
yet and then added a PHANTOM: the ■ lit for a command that never
started, its tooltip named it, and a press "stopped" a no-op handle.
The tool-not-on-PATH case is the beginner's commonest wall, so this was
the common path, not a corner. Fixed at ONE place: a withdrawal of an
unknown id leaves a tombstone and the late add dies on it (ids are
unique per spawn, so a tombstone can never block a real run; the set is
bounded); the platform's own Stop item is registered BEFORE the spawn
at both IdeRunItem sites because that registry has no tombstone; and
the failure shape is spawned for real in the lane test (`no-such-pm run
dev` → exit −1 → nothing live). Law: **a callback that can fire
synchronously inverts every register-then-spawn order — register
first, or make the registry tolerate the inversion.**

**The walk (unit 8).** One announced instance of the assembled app (verify B's
bytes, throwaway userdir, `--open` a fixture whose scripts include one
named `my dev`): the ▶ ran `npm start`, announced, the Browser
auto-opened the page, the chip lit; the ■ killed the tree (`[exit
143]`, the chip gone, the button greyed) — the tombstone change left
the normal cycle intact. Harness limits held: the Java window is
opaque to System Events (no `help` attribute to read the tooltip
from) and the NPM Explorer's row gestures need a real double-click, so
the tooltip, the per-run tab and the space-named marker stay at their
pure tests plus a user's click; every package manager exists on this
box, so the failed-launch phantom stays proven by the lane test.

**Batch method, second run.** Verify A went red on a source-gate whose
literal the unit-6 edit had reshaped (the report call moved inside a
block) — repinned to read the call the gate exists for. The cadence
held: A after unit 6, B after unit 7, the final one on the PR head.

## Addendum — 2026-09-05, the bundled day shift (v2.70.0, twelve units in one release)

David's call at the top of the day: "we're spending a lot of time on
each release waiting for CI/CD — bundle the next 12 releases into a
single one at the end." So the day ran as one branch in one worktree,
twelve units accumulated as commits (each verified locally, each
mutation-proven by name, a full `mvn clean verify` after every two or
three units), and ONE pipeline pass at the end. The rhythm held: three
full verifies before the ship (4,806 → 4,809 tests), zero CI waits
between units, and the review units happened INSIDE the batch instead
of a day later.

**What the units found, in order.** The v2.69.19 review's
sibling-registration lens (unit 1): the ⇄ chip learned the in-app
Browser one release earlier, and ⌘I "Live Servers" — the registry's
twin door — still sent its pick to the system browser; one opener
(`ServingLinks`) now serves both, and the Docker panel's published
port and SONAR's Browse ride it too (unit 3), the opener answering
whether anything took the URL so Docker keeps its three truths. The
same lens on v2.69.10 (unit 2): the ▶ had joined the ■ and the
platform's Stop Build/Run, but NPM Explorer's double-click, Run Script
and install spawned through `NpmService.runCommand` with the handle
dropped on the floor — nothing on screen could stop an `npm run dev`
started there, and (the v1.212.0 law's sibling) its dev server never
announced. Unit 4 moved the pure `LiveRuns` registry into core.spi so
the editor's Focused Test / Tests-window lane could join too (a hung
test process had NO stop), and answered a tools coverage trip with a
REAL-SPAWN test (`sh run dev` — argv[1] is the verb the rule reads, sh
exists on every CI lane) rather than the floor; the floor then rose
0.75→0.78 (unit 11). The batch's own review (unit 5): the ▶ forked on
the EDT since v1.2 (the v1.57.0 class the rack's RUN buttons left
behind) — it posts to an "IDE Run" lane after the trust gate now; the
NPM Repeat rerun posts to its lane; and the html-render lens over the
labels the product hands the platform's status line (a JLabel) and the
Run menu's Stop item (a JMenuItem): Swing's sniff is PREFIX-ONLY
(`BasicHTML.isHTMLString`, decompiled — `<html` at index 0), every
label begins with fixed text, and `LiveRuns.Run` now sets off a
markup-leading label by construction rather than by convention. Unit 6
came from that same lens one component over: the v1.306.0 gate covered
`new JTable`, and NPM Explorer had painted package.json script and
package names through the default `JTree` renderer — the same JLabel —
since v0.1; the gate learned trees, the Tests window folded its own
spelling into `PlainTables`, the Navigator (means its markup, escapes)
and DevTools (own idiom, own gate) carry the written exemption, and
the four custom tree renderers (API/DB/Web3/IRC) were read and verified
clean. Unit 7 gave NPM Explorer the affordances the registry made
possible: `● running` on a script's row, Stop Script on right-click
(one run, not all — `LiveRuns.stop(id)`), and a second copy refused
out loud.

**The walk (unit 8)** ran once, announced, on the assembled app from
the third verify with a throwaway userdir and `--open <dir>` (which
opens AND aims a project on a fresh userdir — no seeding needed):
the hostile-named script painted as characters; the ▶ ran, announced,
the Browser auto-opened the page, FIRST STEPS ticked 2→4 of 5; the
chip's popup listed the serving; the ■ killed the tree (`[exit 143]`,
chip gone, button greyed). Harness laws added: a JTree row's
double-click is an AXPress that toggles expansion (fourth strike) — the
row gestures stay a user's click; a JPopupMenu ITEM under raw input
dismisses without firing (its own NSWindow), so the closed-tab-then-
pick proof of the chip was not obtained (the code path was read:
`showUrl` opens+activates a PERSISTENCE_ALWAYS window); tab clicks via
AX are "ineffective" on the split group — reach windows through the
Window menu; and raw-input clicks DO front the Java app despite
background mode, which is exactly the flicker David objected to —
prefer AX-actionable targets (buttons, menu bar) and keep raw input to
the minimum.

**The batch method, recorded.** Verify after every two or three units,
never two verifies in flight; edits wait for a running verify to finish
(a reactor compiles module by module — an edit mid-run makes the
verdict about no committed state); one CHANGELOG entry at the end names
every unit; the PR body is written before the final verify. The cost
of the batch is the loss of the per-unit CI walk — the reason to keep
the local verify honest and the walk in the batch.

## Addendum — 2026-09-04, the day shift: the rack walked by accessibility (v2.69.12–v2.69.17)

Six releases after the keyboard day, driven by the walk toolkit the
morning matured. **v2.69.12** reviewed the keyboard day's five
releases: one change (the duplicate Run-menu stop dropped — the
platform's Stop Build/Run owns the menu, ours is the toolbar ■), three
blessings, and the user guide's first paragraph on Run/Build/Test/Stop
(the toolbar lanes had shipped in v1.233.0 without one). **v2.69.13**
walked the platform's Run menu by name through System Events: "Stop
Build/Run: Run — first-web-page" stopped our run, Repeat re-ran it,
our Stop killed that. **v2.69.14** recorded the keyboard day in this
file. **v2.69.15** was the first accessibility walk of the Task Rack
itself — a faceplate RUN pressed by coordinate (RackButton's v1.41.0
role answers AXPress), the project aimed by ⌘I keystrokes, a process
watcher recording each server's life — and it paid twice: SOLDER
printed a local address and never announced it (the learning spaces'
own racks serve through SOLDER; the ⇄ chip, Live Servers and the
VITALS/BEACON targets stayed dark), and STOP read "OK 37.985s" because
node's http-server traps TERM and exits 0. The verdict became a pure
seam and the user's gesture a flag — and the first cut hung that flag
on `stopProcess()`, which the engine itself calls before EVERY spawn
(second-exec-cancels-first, v1.57.0), so every pipeline step read
STOPPED and no ok/fail trigger rippled: the train test and
RealPipelineTest caught it, and `stopByUser()` (26 STOP buttons, 15
patched STOP jacks) carries the intent now. **v2.69.16** made the
announce the command-device default after a census found NPM-9000
(`npm run dev`) and DYNAMO (`gulp serve`) equally dark, with HELM (a
remote host's localhost) and STELLAR (a container that outlives the
run) refusing by construction. **v2.69.17** reviewed the two: SURGE's
STOP was the internal cancel one device over, and the wiring gate
became an allowlist — only `stopByUser` and the two RackDevice-based
devices with their own verdicts may call `stopProcess()`.

The method lessons, stated as laws: **never hang user intent on a
method the engine also calls** — find every internal caller before
flagging; **the exit code is not the verdict when the user pressed
STOP**; **a printed local address is a server** — the same rule at
every spawn site, with refusals written where the address is not
this machine's; **stale surefire reports fake a green** — wipe the
report directory before a targeted run and read the verdict from the
log; **a chain that echoes its parent's verdict must prefix it**; **one
worktree, one chain** (third strike: a chain's final detach ran under
the next unit's branch); **surefire forks register as java processes**
and confuse an accessibility walk — walk only when no verify runs, or
drive System Events by unix id, and the app must be frontmost for its
menu bar to be readable; **the platform's stop and repeat items carry
the run's name in their titles**; **a Swing chooser takes a typed path
and a Return through System Events** where accessibility cannot press
Open; **`screencapture -x` plus a crop is the cheap enabled-state read**
when the accessibility tree truncates before the toolbar.

## Addendum — 2026-09-04, the keyboard day (v2.69.6–v2.69.13)

Eight releases, and the most productive lens of the whole project's
history was a person clicking. **v2.69.6** closed the night's docs.
**v2.69.7** was the screen walk David granted: the first-boot What's New
had been created but NEVER VISIBLE since v2.64.0 — a modal opened from
the platform's UI-ready hook, before the main window is active, stays
unmapped on macOS while the same dialog from the Help menu shows fine
(MainWindowUp waits for showing AND active, else the first activation);
two dialogs wider than a 1372-pt display (DialogFit clamps a body to 0.8
of the screen); and three boot Ordering warnings naming our own rows,
fixed and made a build law by LayerPositionCensusTest over the assembled
cluster's module layers, whose first run named two more collisions in
lazily loaded folders the boot log never reports. **v2.69.8** put the
walk's proof shots in the user guide. Then David sat at the keyboard.
**v2.69.9**: the five Getting Started rows were labels with a tooltip —
every step is a door now, its target gated against the generated layer.
**v2.69.10**: "there's no way to stop a running server when I click the
play icon" — the only stop was the progress-popup Cancel; a Stop button
beside Run/Debug (LiveRuns, every live tree) and registration with the
platform's BuildExecutionSupport (Run ▸ Stop Build/Run + Repeat).
**v2.69.11**: "We have both a Start and a Getting Started" (FIRST STEPS)
and a three-second server that never ticked "See a server go live" —
the tick was poll-at-repaint; listener-driven now, for the Welcome's
whole OPEN life (the first cut listened only while showing, measured
dead behind an editor tab). **v2.69.12** reviewed the day: the duplicate
menu stop dropped, the user guide's first paragraph on Run/Build/Test/
Stop. **v2.69.13** walked the platform's Run menu by name: "Stop
Build/Run: Run — first-web-page" stopped our run, Repeat re-ran it.

The method lessons, stated as laws: **a painted list item that looks
like a link must BE a link** — a checklist without doors reads as
broken; **a user's click is the walk automation cannot do** on painted
Java content (no AX, display hit-tests refuse) — and a watcher of prefs,
window titles and processes started BEFORE the click turns the click
into a record; **a record-driven tick must be listener-driven when the
record is transient**, and the listener lives for the tab's open life,
not its visibility; **AX says a window exists, only a display capture
proves it is visible** (the phantom dialog answered accessibility with
the right title and buttons); **an equivalent mutant proves nothing**
(`[ 1 -eq 1 ;` is a runtime error bash -n accepts; a commented-out call
still matches a `contains()` gate — strip comment lines); **`-pl` without
`-am` prints nothing offline**, and nothing is not a pass; **the headless
`--update-all` CLI loops** (waiting on update_tracking's `last="true"`
and TERMing the JVM is the harness); **write the PR body before the
verify step**; and **surefire forks register as java "Launcher"
processes** that confuse an accessibility walk — walk only when no
verify runs, or drive System Events by unix id.

## Addendum — 2026-09-03/04, the night the pipeline moved in-repo (v2.62.2–v2.69.5)

Two directed passes and a night shift of ten releases. **v2.62.2** took
Dependabot's bump through the gate the split way. **v2.63.0**, the
senior-RCP pass (David's ask): every background thread a named daemon
by construction (core.util.Threads at 22 sites; DaemonThreadGateTest
reads every module), ORACLE prefs userdir-scoped, nine never-imported
public packages withdrawn — and the nbm runtime check taught the
return-type export law: a package whose types are RETURNED to friends
must stay exported even when nobody imports it. **v2.64.0–v2.66.0**,
the product manager's wishes: What's New from the bundled CHANGELOG,
Report a Problem… with a redacted bounded log tail the USER submits,
Keyboard Shortcuts… derived from the running keymap (D=⌘ A=⌥ O=⌃ S=⇧
rendered), the last failed run in the report, a Getting Started
column that ticks itself from the product's own records. **v2.67.0**
was the find of the week: every product-version read (Welcome footer,
What's New, Report a Problem, the Agent Port's initialize, and the
daily update notifier since v1.25.0) loaded the branded startup bundle
through the MODULE classloader — MissingResourceException, null, in
every shipped build. Found because the day-close gauntlet saw the
What's New preference never written while the Getting Started tick
was: an ABSENT preference means the path never ran. One reader now
(core.util.ProductVersion: the netbeans.productversion property, then
the branded bundle via the system classloader), a gate banning raw
reads. **v2.67.1/.2** proved it live: the update gauntlet, a live boot
ending in an orderly quit writing lastSeenVersion, and the notifier's
first working day — the check ran, the API answered the newer tag,
Plugins opened on Updates (11). **v2.68.0** closed ledgers 64 and 67
(OpenOnServe's synthetic rescan; ⌘I device ranking exact-before-loose),
**v2.68.1/.2** moved the ship pipeline in-repo (ship-branch.sh with the
fork sha as a parameter and the docs-collision resolver embedded;
post-ship.sh with every wait leashed), **v2.69.0** delivered futures F7
(a .ts entry runs through Node's own type stripping; the pump's third
wall), **v2.69.1** pipefail in both scripts, **v2.69.2/.3** the
update-center gauntlet in-repo with its first-boot half — its two
rehearsals paid for the night's biggest harness finding: the headless
`--modules --update-all` CLI LOOPS (the running JVM never sees its own
update, so it installs the same eleven every ~6 s; 386 iterations and
~4,200 NBM installs in 40 minutes with --refresh, 4 in 25 s without),
so waiting on update_tracking's `last="true"` entry and TERMing the JVM
is the harness, not a workaround; the version proven is the one that
INSTALLED. **v2.69.4** pinned those laws in the build; **v2.69.5** made
CI run the gauntlet after every Release under xvfb, both halves.

The method lessons, stated as laws: **capture the fork sha at fork
time** — a parent's own ship rebases it, and a stale fork replays a
whole lineage; **the docs resolver refuses non-docs collisions on
purpose** — two pipelined units editing the same gate TEST are resolved
by hand (take main's file, re-apply the insertion, rerun the gate) and
the docs edits are checked to have LANDED before continuing (a
mid-rebase assertion silently left them out once); **an equivalent
mutant proves nothing** — `[ 1 -eq 1 ;` is a RUNTIME error bash -n
accepts, an unclosed `if` is the parse error the gate exists for; **a
`| tail` masks the exit code** — pipefail in every chained script;
**zsh -ilc aliases cp/rm to -i** — a background task hung on
"overwrite?" (second strike; /bin/cp -f inside the interactive shell);
**netbeans.close exits before post-UI hooks** — first-boot UI is proven
by a live boot, and NbPreferences persist under SIGTERM so a timed
boot + TERM is honest; **the catalog cache lives in the cachedir** —
a fresh cachedir on a loaded userdir reads "Updates not found"; and
**pushes touching .github/workflows need SSH** (a GIT_CONFIG env
rewrite on the ship script, the remote stays HTTPS).

## Addendum — 2026-09-02, the editor day (v2.58.0–v2.61.1)

Six releases, one product-wide bug older than most of its victims, and
three editor surfaces the competitive lens had recorded as a rival's
relief. **v2.58.0** added learning space #93 (WebAssembly Components,
contract-first). **v2.58.1** was the day's review of two CSS fixes —
and its walk found that BOTH fixes read "No suggestions" live while
their tests passed on identical strings. A probe cluster split the
layers instead of guessing: the provider WAS queried, the pure core
answered correctly, the auto-popup rendered the item, and the explicit
Ctrl+Space arrived as queryType 9. Decompiled from CompletionImpl: a
Ctrl+Space while a popup shows re-queries as COMPLETION_ALL, and an
empty type-1 result is auto-upgraded the same way — and all ELEVEN NMOX
completion providers gated createTask on `queryType !=
COMPLETION_QUERY_TYPE`, so a second press wiped every NMOX item while
the platform's own survived. Invisible to every walk that pressed the
chord exactly once. The mask at all eleven sites plus
CompletionAllQueryGateTest (a source law AND a behavioral law driving
every real createTask) made it a build law twice over. **v2.59.0** the
minimap and **v2.60.0** sticky scroll closed R7: both ride the editor
side-bar SPI decompiled from the error stripe's own registration (root
Editors/SideBar, a location, non-scrollable, a position), so ONE
registration reaches every editor; both keep pure cores (MinimapModel's
fit-never-scroll rows and bounded shape; StickyScope's END lines per
family — brace balance with quote-blanking, indentation, next-item —
over the outline's (line, depth) items), both mutation-pinned, both
walked across families. **v2.61.0** moved R4 to PARTIAL on the house's
terms: Complete with ORACLE, ghost text on demand — the gesture is the
gate, the CODE consent is shared because the same data classes travel,
the reply paints as VIRTUAL text through the platform's own
`virtual-text-prepend` highlight attribute (editor-lib2's view factory
wraps such a highlight in a PrependedTextView), Tab inserts as one undo
unit, the document is untouched until Tab. Its walk paid four times:
a fixed-size highlight layer is merged as a colors-only pass whose
attributes never reach the view factory (fixedSize=false is
load-bearing); NetBeans keystroke notation on macOS is D=⌘, A=⌥, O=⌃
(so "DO-G" bound ⌃⌘G and only the popup ever reached the action until
"DA-G"); Escape never reaches even a runtime-registered
KeyEventDispatcher inside a docked editor (the v1.205.0 law holds at
the dispatcher level — the docs say what dismisses instead); and a
positioned ROOT MimeRegistration warns on every boot for every mime.
**v2.61.1**, the review, found the action reading the whole document
to send a bounded window — bounded at the read now, gate-pinned.

The method lessons, stated as laws: **"tests pass, app says no" → a
probe cluster by layer, never a guess at the platform**; **press the
chord twice** (and once with the auto-popup up) — every prior walk
pressed it once; **the status line is not evidence** (StatusDisplayer
texts time out in seconds — read messages.log); **"(built)" is not a
verdict** — guard mvn's exit code explicitly and byte-check the cluster
jar for the change before driving, or a stale cluster judges the walk;
**commit before probing** — a probe's `git checkout --` reverted four
uncommitted fixes (a reapply script rebuilt them); and find-sec-bugs
reads an angle-bracketed marker as XML under construction — remove the
trigger (⟪CURSOR⟫), keep the rule.

## Addendum — 2026-08-29→09-01, the two lenses and the Agent Port (v2.44.0–v2.57.0)

Two directives, two documents, one method. **The competitive lens**
(David: read the product as a rival's developer would, find where they
feel relief, build until the relief is gone) became
docs/engineering/competitive-lens.md — a relief list ranked by what an
outsider would exploit, not by what an insider finds interesting — and
its first pass closed the daily-driver gaps in four releases: Edit with
ORACLE (a single-fence reply, BEFORE/AFTER preview, one-undo apply
behind a stale-buffer guard, refuse-not-truncate), Go to Symbol
project-wide (one SymbolProvider over the outline family lighting the
platform dialog and its ⌘I bridge — the walk found the leading-sigil
miss and the bridge's query folding), the Tests window (TestIndex
speaking the focused runner's own patterns), Pull Requests on the git
chip via the user's own gh (keychain-only by never holding a token),
and Draft Commit Message with its own git.diff consent kind. **The
futures lens** (David: return from five years out and bring the product
up to speed early) became docs/engineering/futures-2031.md — six bets
argued from real 2026 trajectories, every shipped unit required to pay
today: WIT/Component-Model citizenship with its own outline family; the
everyday-2031 vocabularies (Temporal, navigator.gpu,
startViewTransition, the built-in AI namespaces; then anchor
positioning, view transitions, @starting-style in CSS); import maps
(exact-then-longest-prefix, ⌘-click and ⌃Space); and **F4, the Agent
Port** — an MCP server READ-ONLY BY CONSTRUCTION (loopback-witnessed
Streamable HTTP, per-start bearer, any Origin → 403, a ledger test that
fails the build if any mcp class names a spawn/write/trust primitive),
then made the best server a developer could point an agent at
(structuredContent under declared outputSchemas, readOnlyHint
annotations, one-shot ide_context, all three primitives with Resources
as URI-views over tools and Prompts folding live state), then reviewed:
the output schemas had never been VALIDATED against their own output —
a walk must exercise the contract, not the presence of one.

Laws recorded in those five days: full verdict lines only (a -q grep
faked two surviving mutants); JSONObject hash order needs a
deterministic distinguisher or a first-match mutant survives;
`rebase --onto` for pipelined branches past a squash, with the remote's
real sha as the lease; audit background tasks (a hung rm -i fed
`git add -A` a junk file); the bare-jar walk trap for any module that
bundles org.json (only an assembled cluster is an honest walk target);
`mvn -pl <module>` alone compiles against the INSTALLED sibling jar —
include the changed sibling in the reactor.

## 2026-08-28: v2.43.4

*Currency addendum 2026-08-28, at v2.43.4, after the distribution-and-trust
day (v2.39.6–v2.43.4, ~14 releases in ~36 hours, all four of David's
greenlights delivered): the canonical PUBLIC Homebrew tap with zero-secret
self-sync; THE PRODUCT SHIPS ITS OWN WEBSITE (Help ▸ NMOX Studio Website
(local) — SiteServer loopback-witnessed, traversal→404, the ⇄ chip on the
product's own story; a11y.css/i18n.js ARE the kits' output, build-gated)
and the same bytes deploy publicly to GitHub Pages with a host-honest hero
note; the README leads with a 20-second live-recorded tour gif
(ImageRefsTest learned .gif failing-first); upstream issues filed on
David's behalf (apache/netbeans#9581 instance-keyed LSP reuse, #9582
project×mime bindings + rename-merges-all); CONTRIBUTING rewritten around
the nine laws and CLAUDE.md gained the Working Method section; and THE
SELF-SIGNED TRUST CHAIN (official certs = v3.0 by decision, ledger 86):
NBM signing ON via the v1.58.0 seam, GPG-signed SHA256SUMS as assets
20–21, KEYS at the repo root, the blessed certificate in-product
(KeyStoreProvider at TRUST — walked: the GUI update runs with ZERO
certificate interruptions), the unsigned→signed boundary gauntleted, and
the arc's own review turning the degrade-path comment into a
mutation-proven test. New failure patterns recorded: one working tree one
chain (chains branch-assert), a multi-line grep -F pattern is an OR of its
lines, delete surefire reports before mutant runs (a non-compiling mutant
reads stale verdicts as SURVIVED), and this tool-shell does not honor
set -e — every chained step guards its own rc.*

## Addendum — 2026-08-23, the fourteen-release day (v2.35.0–v2.37.2)

The platform advanced and the campaign began. RELEASE310 shipped on
David's GO (v2.35.0/1 — every dossier gauntlet measured, the update
boundary observed: the UI holds old installs back gracefully; the
headless --update-all does not, recorded as a gauntlet law).
Experiments became the first tool for learning a stack (v2.36.0/1 —
born teaching, install-for-success, the manager speaking count and
disk cost; both walks caught defects in day-old code). The law sweep
(v2.36.2/3) ran the sibling lens: eleven IRC handlers answering into
the wrong transcript, four parsers a keep-both merge could corrupt
(three of them wiping keychain secrets), the infra node-swallow that
could orphan a live billed resource — the parse-time-heal audit now
COMPLETE across all seven studio files. The zero-defect campaign
(v2.36.4/5, David's directive) opened with an honest inventory and
closed ledger 80 structurally; the hostile-input lens made a
generated type never-invalid-source. The Docker walk (v2.36.6) proved
the corpus callosum on a real daemon. The scrum master got the sprint
(v2.37.0 — burndown from done stamps, the report, velocity), and the
output gauntlet (v2.37.1/2) proved everything the product GENERATES
against today's world: 15 templates run for real, 4 Dockerfiles
built + containers answering, 25 exporter-only pins checked live.

Laws established or re-proven:
- **Never script --update-all across a platform boundary**; the UI's
  refuse-by-range holds, the CLI half-installs.
- **The sibling-sweep lens pays**: when a law lands in one twin, grep
  every other — sixteen defects from three sweeps, zero features.
- **A missing verdict line is a failed run, never a kill**; and
  REDUNDANT guards make single mutants equivalent — the pin is the
  double mutant (the sprint heal recorded it).
- **A generated type is never invalid source**; **a walk shot is a
  doc asset**; **warm the pulls before you judge a Dockerfile**;
  **anchors come from grep, never memory** (the fold-script law's
  third bite).

Standing: 86 grammars, 92 spaces, zero known actionable defects;
ledger 82 (suffixless template mechanism) is the one research item —
the recorded direction: features-without-the-mime (register the
template intelligence for text/html, self-gated on angular.json +
a templateUrl reference), since MIMESupport's declarative-first
ordering forecloses programmatic resolution.

## Addendum — 2026-08-23, the overnight tail (v2.34.2–v2.34.5)

The night ran walks and audits rather than features: the Kitchen Sink
caught up to the class-intelligence era with its count gate's double
blind spot closed failing-first (v2.34.2), the zero-boot-spawns law
re-verified live ~340 releases after v1.38.0 with the tools floor
ratcheted to 0.75 (v2.34.3), and the IRC client walked live on Libera
~25 releases after its last proof (v2.34.4) — connect/join/echo/
/lastlog all CLEAN, one find fixed and gated.

Laws established:
- **Command feedback lands where the command was typed** (v2.34.4):
  a malformed /filter add answered into the network-status transcript
  while the user watched a channel — spoken in the wrong room reads
  as silence. Active transcript first, network status only as the
  nothing-selected fallback.
- **A sed-derived gate literal rots silently** (v2.34.4): the gate
  template's docs-landed check had pinned "## [2.26.0]" through many
  derivations — an entry present on every sha proves nothing. The
  derivation checklist now includes repinning the literal to the
  CURRENT release's entry, beside PR= and TAG=.
- **A walk shot is a doc asset, not a byproduct** (v2.34.4): the live
  Libera session became the user guide's first IRC illustration under
  the ImageRefsTest law — captured wired, in the same commit.

Standing: 86 grammars, 92 spaces, RELEASE310 GO-READY (David's call).

## Addendum — 2026-08-22/23, the wishlist night (v2.31.0–v2.34.1)

Eleven releases across the day+night: the full-stack wishlist and its
second helping (every recorded wish granted same-day), the illustrated
docs (ImageRefsTest + the capture recipes), batch 10's server-side
twin of the fetch→route jump, two same-day reviews each catching real
defects in hours-old code, and the 2.30.1→2.33.1 update gauntlet PASS.

Laws established:
- **A codec's output must be deterministic to be pinnable** (v2.33.0):
  org.json's key order is undefined — emit sorted.
- **The v1.189.0 law's third strike** (v2.33.1): JsonTypes' javadoc
  claimed | null unions the code never emitted. Probe the claim live
  BEFORE writing the fix.
- **A generated type must never lie about the data it came from**
  (v2.33.1): a null sibling vanishing into `string` is corruption of
  trust, not a cosmetic miss.
- **The open buffer wins over disk bytes** (v2.34.1): any editor
  gesture that reads "the file" must prefer the document on screen.
- **Glue actions earn named exclusions, cores earn tests** (v2.33.0):
  the SassCompileAction precedent now covers RunScript/TestInApiStudio/
  CopyTsTypes; every exclusion carries its reason at the pom line.

Standing: 86 grammars, 92 spaces, RELEASE310 GO-READY (David's call).

## Addendum — 2026-08-21, the class-intelligence arc (v2.27.0–v2.29.1)

One theme, three batches, capstone shipped the same day: completion
(class="…" from real stylesheets), navigation both directions
(usage→rule, rule→usage), then Rename Class project-wide.

Laws established:
- **A partial rename is corruption — refuse whole** (v2.29.0): any
  cross-file rewrite bounded by a capped census must refuse when the
  census hits its cap; totality is the feature.
- **The platform's mime dispatch consults the TOP mime only** for
  hyperlink providers (HyperlinkOperation decompiled, v2.27.0):
  embedded-mime registrations are dead rows; position beats the CSL
  goto when your claim is narrower and theirs answers wrong.
- **Proof protocol reads full verdict lines** (v2.29.0): a -q grep
  extracting failure NAMES reported two dead mutants as survivors;
  only `Tests run: N, Failures: M` lines count as a mutation verdict.
- **The hover consultation is the provable hyperlink leg** (v2.27.0):
  synthesized clicks cannot carry ⌘ into Swing; pin the span via a
  temporary probe logger under hold_key hover, record the click leg
  manual-only (ledger-76 extension).

Standing counts unchanged: 86 grammars, 92 spaces, 60 manifests, 53
devices. RELEASE310 GO-READY (David's call pending).

## Addendum — 2026-08-21, the class-intelligence day (v2.27.0–v2.28.1)

Batch mode standing. Two feature batches: the class attribute became
navigable BOTH directions across the markup family, and the boot log
went quiet about every row we own.

Laws established:
- **The platform's class navigation only knows linked sheets**:
  HtmlDeclarationFinder answers "Class … not found" for unlinked
  project stylesheets — the everyday case. Our provider outranks it at
  position 10 (narrowest claim), reason in the javadoc; the dispatcher
  truth is decompiled fact (HyperlinkOperation: top mime only,
  HyperlinkProviders position order, first isHyperlinkPoint wins,
  legacy providers only after every Ext declines).
- **Synthesized modifier-clicks cannot reach Swing hyperlink
  listeners** (ledger-76 extension): hold_key delivers the modifier
  for HOVER consultation (provable via an in-app probe logger), but a
  click with modifiers never arms the chain. Walk law: pin the hover
  consultation, record the click leg as manual-only.
- **The CSL processor emits platform rows into OUR generated layer**
  (GsfCompletionProvider, CodeTemplate, WaitScanFinished — all
  unpositioned): a layer-law gate must scope to org-nmox rows and
  bless the rest in writing.
- **The auto-pair walk-technique law**: batch-typing attr="prefix as
  one string lands the prefix OUTSIDE the auto-closed quote; type the
  quote, wait, then type the prefix (v1.332.0's trap, harness-side).

Standing counts: 86 grammars, 92 spaces, editor floor 0.67
(windows-binding), RELEASE310 GO-READY (David's call pending).

## Addendum — 2026-08-20/21, the batch-mode night (v2.24.0–v2.26.1)

David's call: batch several units per gate so CI/CD gates once per
BATCH (~50 min) instead of once per unit. Adopted as the standing mode.

Laws established:
- **The hardened gate template**: batch mode broke the old script's
  assumptions (it read docs from a live worktree and could have tagged
  uncommitted wip after silent polling misses). The template now
  captures the MERGE SHA from the PR's own record and proves
  docs-landed, main-green, and the tag against THAT sha — no worktree
  access anywhere. Never derive away the lesson: gates verify commits,
  not directories.
- **An interrupted walk leg is a leg not done** (v2.26.0): v2.24.0's
  changelog example (bgc:tomato) was never in the Emmet dialect — the
  walk was interrupted before that leg and the claim outran the proof.
  A claimed example must exist as a pinned test; fixed by making it
  true (the v2.21.5 way) with the written-declaration law.
- **Doc SHAPE breaks are invisible to content greps** (v2.26.1): the
  README's table absorbed a paragraph and stranded a caption row while
  every word survived — only rendering broke. MarkdownTableShapeTest
  now gates both shapes over the live docs (the v1.314.0
  conflict-marker lesson, one format over).

Standing: 86 grammars, 92 spaces, RELEASE310 GO-READY (David's call
pending), CommandExecutorReaperTest + UpdateCheckTest on the CI flake
watchlist (one offense each; second offense earns isolation fixes).

## Addendum — 2026-08-19, the polish + senior-RCP day (v2.17.1–v2.19.1)

David's directives, in order: "give the project a polish pass to see
what needs polishing" (v2.18.0); "look at the project like a Senior
NetBeans RCP Developer and implement or modify anything that catches
your eye professionally" (v2.19.0); "keep going on for the night
shift" (v2.19.1+).

**Laws established or re-proven this day:**
- **Gate the outcome, not the mechanism** (v2.19.1, the v1.311.0
  lesson's third home): a gate that enumerates HOW a rule is followed
  (classes implementing MultiMime) misses lawbreakers expressed
  differently (a multi-mime CLASS registration). Derive the gate's
  population from the artifact itself (the generated layer).
- **The platform's reuse maps key on INSTANCE** (v2.19.0): layer
  class registrations instantiate once per FOLDER; sharing anything
  across mime folders requires methodvalue singleton factories.
- **A refused gesture writes nothing and says why** (v2.18.0): the
  mutate() verdict pattern — persistence only on accepted mutations,
  StatusDisplayer on refusals.
- **Process counts lie under init failures** (v2.19.0 walk): a
  missing toolchain dependency makes an LSP server die at initialize;
  the platform's retry churn fakes any process-count measurement.
  Verify zero init failures in messages.log before counting.
- **A plugin update mid-walk swaps a writable dev cluster in place**
  (v2.18.0 walk; the screen is shared with David during walks): every
  dev-tree walk launches with -J-Dplugin.manager.check.updates=false,
  and when a new behavior fails to show, byte-check the running
  cluster's jar before suspecting the harness.

**Standing counts** (gate-checked): 85 grammars, 91 learning spaces,
60 manifests, 53 devices. Editor JaCoCo floor 0.67 (windows-binding).
Ledger 83 CLOSED; the ledger holds no actionable open items beyond
the standing deferred-with-reasons set.

**The night's behavioral close**: the update-center gauntlet PASS —
stock v2.10.0 → 2.19.1 in-app across twelve releases, eleven jars
byte-verified, originals in the cluster's update/backup, clean reboot
(recorded in the v2.19.3 changelog entry).

## Addendum — 2026-08-15/17, the directed-pass stretch (v2.11.0–v2.17.0)

David's directives, in order: the Kitchen Sink tutorial (v2.11.0),
"bring back DHTML with a full keyframe system and timeline strip"
(v2.12.0 the Motion pane), "add support for MooTools" (v2.13.0), "give
some special attention to Vue and Svelte" (v2.14.0), a badge
investigation that spun off the orphan audit (v2.15.0, its own
session), "take a look with a critical eye" (v2.16.0 the arc review),
and "work the day shift" (v2.17.0 debt + walk + this docs close).

What the stretch established:

- **The kit-AND-loader law** (v2.14.0): a grammar alone does not make a
  mime (v1.217.0), a KIT alone does not either — with no DataObject
  loader the platform opens files through DefaultDataObject and never
  consults the mime kit. The Emmet differential (same chord, expands in
  HTML, inert in .vue) is the cheap in-session probe for the class.
- **The Volar wall** (v2.14.0): @vue/language-server 3.x speaks
  tsserver/request to a client-hosted tsserver — unusable by ANY
  generic LSP client, no init options revive it. The 2.x line with
  {typescript:{tsdk}, vue:{hybridMode:false}} answers fully. Headless
  stdio probes before wiring (the deno-pass method) found this in
  minutes; the ceiling is written at the provider and the catalog.
- **The v1.172.0 law's third appearance** (v2.16.0): the Motion
  preview belonged to the selection, not the element that started it.
  Three appearances make it a REVIEW LENS: any feature that applies
  state to a picked target must answer "what happens when the pick
  changes underneath it?"
- **Floors bind on their weakest lane** (v2.17.0): the editor floor
  ratcheted on macOS numbers flaked the windows lane (POSIX-gated
  tests skip there). The v1.299.0 rack call generalized: read the
  windows measurement out of the failed run's own log, floor to
  windows-minus-margin, write the law at the pom line.
- **Pipeline laws from the v2.16.0 obstacle course**: sibling-session
  releases can take your tag mid-gate (check `git ls-remote` for the
  planned tag + fetch main before deriving a gate); force-with-lease
  against a URL remote needs the explicit `branch:sha` form; a gate
  sitting silent past its checks window usually means a CONFLICTING
  PR — the watcher now carries a tripwire for it.
- **The exec-reaper held live** (v2.15.0 confirmed in the v2.17.0
  walk): SIGTERM on the app took its serve process down with it — the
  scenario that used to build the 8000–8004 orphan ladder.

Standing counts unchanged this stretch except: 91 learning spaces,
completion catalog mootools 105, editor floor 0.67 (windows-binding).

## Addendum — 2026-08-14/15, the night shift (v2.8.0–v2.10.2)

David's directives, in order: "what's missing? add it" → **the Standup**
(v2.8.0, one button turns the board's records into the daily report),
then "work the night shift, improving the product." Seven releases:

- **v2.9.0** the board-arc review — fromJson heals merged session
  lists; the parse-time-heal pattern recorded (a checked-in file's
  parser owes a heal for every runtime invariant).
- **v2.9.1** docs truth — CLAUDE.md caught up eleven 2.x releases.
- **v2.10.0 WeeChat tranche 2** — custom /filter regexes + /lastlog,
  the same placement law as tranche 1 (transcript append decision
  only; the engine-side log tap keeps everything; a filtered spammer
  never mints a query tab). Live Libera proof: a sent line carrying
  the filtered word never reached the transcript while the disk log
  kept it verbatim. Triggers and buffer merge stay honestly out.
- **v2.10.1** the locks — floors ratcheted (ui .57→.67: the board arc
  and IRC tranches became a build law) and the 2.x update chain
  gauntleted headlessly (stock v2.2.1 portable self-updated in-app to
  2.10.0, all 11 jars byte-verified in place, clean reboot).
- **v2.10.2** the night review — the find: the two LOCAL-ECHO sites
  (send path and /msg on a server without echo-message) bypassed the
  new filter, so whether your OWN matching line hid depended on a
  server capability you cannot see. Both guarded (the log keeps the
  line either way) and FilterWiringGateTest makes the pairing a build
  law: every local-echo append must consult the verdict.

Lessons: *a display-side filter must be applied at EVERY append site,
and the echo-message cap splits one logical path into two* — the same
double-authority shape as ledger 81, one layer down; and a `&`-launched
gate orphans silently — the run_in_background wrapper is the law
(re-learned, v1.199 memory).

## Addendum — 2026-08-13/14, the board becomes a sprint suite (v2.2.1–v2.9.0)

Eight releases in one run, each through the full gate with live proof.
The WeeChat tranche closed with its Libera walk (v2.2.1: a
`WHEN_IN_FOCUSED_WINDOW` binding is DEAD inside a docked TopComponent —
the v1.205.0 Escape law's second strike; bind on the component). The
keymap release (v2.3.0) made every NMOX chord ride all five platform
profiles — the recon found the machinery already ships in the defaults
module, our chords just never joined the non-NetBeans profiles — and
fixed QuickSearch's actions registered INSIDE the Keymaps folder,
where they masqueraded as a profile. KeymapProfileParityTest is the
law: a new chord that misses a profile fails the build.

Then the Task Board arc, from David's screenshot of the Sprint Studio
artifact ("I'd like that kind of view in the product"):
- **v2.4.0 Board Overview** — a dashboard face on the Tasks window,
  every number from stated definitions in pure BoardStats. The walk
  caught what no unit test could: bare `JComponent.getAccessibleContext()`
  is NULL, so naming a painted widget NPE'd mid-build — painted
  widgets extend JPanel now, pinned by a headless render probe.
- **v2.5.0 tranche 2** — the blocker register (owner / unblock action /
  auto since; a blank action is refused because a register row must be
  actionable; finishing IS the unblock), the derived epic legend
  (SpotBugs killed `abs(hashCode)` — floorMod), retro notes.
- **v2.6.0 the time clock** — [start,end] session pairs on cards, ONE
  clock board-wide, sub-minute blips dropped whole, the TIME report
  clips per calendar day (the live walk read "today 2h 07m · week
  4h 00m" across a planted midnight session).
- **v2.7.0 the senior pass** — hygiene sweep came back clean after
  300+ reviewed releases, so the value was structural: FilePulse
  promoted to core BEFORE a second copy grew, Card de-telescoped, and
  the window's own recorded v1 limit (no live watcher) closed and
  proven live. Lesson: `-pl <module>` resolves siblings from the STALE
  local repo — install core first after adding a core class.
- **v2.7.1 the junior comments pass** — measure-first again: 638/638
  class javadoc already held, the real gap was packages (4/79 had
  package-info). 22 neighborhood maps + guide Flow 5 +
  JuniorDocsGateTest.
- **v2.8.0 the Standup** — the gap analysis pick: the product records
  the whole working day and had no way to TELL anyone. Pure
  StandupReport (board + commits + clock in, markdown out); empty
  sections OMITTED; commits from a bounded fixed-argv git log with the
  honest no-git path; walk-proven including the clipboard round trip.
- **v2.9.0 the arc review** — the find: fromJson never enforced its
  own open-session claims, so a keep-both merge could plant a phantom
  forever-running session no gesture could reach while TIME and the
  Standup counted it to NOW. healOpenSessions closes strays at their
  OWN start; the latest start keeps the clock.

Two patterns worth reusing. **Every runtime invariant over a
checked-in file needs a parse-time heal** — .nmoxtasks.json's parser
now carries two (duplicate ids v1.325.0, open sessions v2.9.0); when a
third invariant lands, its heal lands the same day. And **fixed-clock
model tests build boards via fromJson**, because the mutation verbs
stamp wall-clock time — the JSON is the seam where a test controls
every timestamp.

## Addendum — 2026-08-13, the WeeChat-power arc opens (v2.2.0)

David's directive: *give IRC all the power of WeeChat.* The tranche was
scoped by an honest parity read against WeeChat's real feature set, not
by cloning its menu. Already present before this arc (don't rebuild):
multi-network sessions, queries + channel tree, SASL/TLS/IRCv3 caps
(echo-message, away-notify), mention badges with counts, unread bold,
nick hash-colours, logging with reattach gap markers (v1.344.0), tab
completion, /list, WHOIS, ignore, the network editor. The true gaps —
WeeChat's signature moves — became tranche 1:

- **Smart join/part/quit filter** (`SmartFilter`, pure + clock-seamed,
  ON by default like WeeChat): presence lines show only for nicks that
  spoke in that channel within five minutes; renames carry history;
  kicks and self always show; the log tap keeps everything.
- **Ctrl+J hotlist jump** (`Hotlist.pick`): mentions outrank unread,
  tree order within a tier.
- **Operator toolkit** (`OpModes`): /op /deop /voice /devoice batch one
  MODE line; /kick /ban /unban /invite /mode with WeeChat's
  bare-flags-mean-this-channel shorthand; bare nick bans as nick!*@*.
- **/alias**: persisted user commands, ONE expansion level by
  construction (no loops possible), built-ins unshadowable.

Design note worth keeping: the filter sits at the TRANSCRIPT append
sites only — nick-list bookkeeping and the engine-side IrcLogTap are
upstream of it, so hiding a line never loses data. Both new pure cores
are mutation-proven by name (always-show SmartFilter mutant dies by
five tests; Hotlist without its mention tier dies by
`mentionsOutrankUnread`). Candidate tranche 2, recorded not promised:
custom text filters (WeeChat `/filter` regex form), triggers, buffer
merge, /lastlog.

## Addendum — 2026-08-13, v2.0.0 and its walk (v2.0.0–v2.0.1)

David delegated the call: *decide what would make a good v2.0.0 and
build it.* The decision was grounded in this plan's own recorded
direction — every shipped catalog gets a user-writable drop-in
sibling — and the grep for the seventh sibling found the omission: the
DEVICE catalog, the rack the product is named for. v2.0.0 makes a JSON
file in `~/.nmox/devices.d/` a real device: knobs, buttons, LEDs,
ports, patch cables, trust-gated spawns, flight-recorded. The
architecture made a major version cheap: because the v1.55.0 shape-B
host enforces every law itself, the JSON adapter added no law of its
own. **When the host holds the laws, a new plugin LANGUAGE costs
almost nothing.**

**The GUI walk (same day) paid immediately.** Following the tutorial
verbatim in the installed 2.0.0: the tutorial's own knob-carrying
example — which declares no `units` — parsed, passed validation,
reached the shelf, and threw `IllegalStateException` at the first
mount, because the fit law ran only at face-build time and a knob does
not fit the silent 1U default. Editing the file and re-mounting used
the STALE parse captured at palette-listing time. And a third scare —
no knob or button visible on the mounted plate — was dismissed by
measurement: the headless probe's bounds matched the GUI exactly, with
the controls past the right edge of a default-width window (the rack
scrolls; known since v1.95). The happy path held: trust prompt on the
press naming the right root, FAIL leg showing git's real stderr
honestly ellipsized (the v1.282 law, observed live), success leg
putting `main.js` on the LCD from a real spawn.

**v2.0.1 made both findings structural.** The load path now dry-builds
the real face: absent `units` auto-sizes to the smallest height that
fits, a declared-too-small height is skipped at load with the fit
message as its reason, and `DeviceFileDocsTest` requires every
documented example to BUILD, not merely parse — the docs gate had
stopped one level short of the mount the reader will attempt. Mount
re-resolves a JSON device through the drop-in reader, so an edited
file mounts from its current contents. The `units` range now tells the
truth (1–3, matching the host's clamp). Mutation-proven ×2, each
failing by name.

Two lessons for the failure-pattern list. *A validation gate that
stops one stage short of what the user will actually do is a gate on
the wrong door* — parse-level docs fixtures blessed an example that
could never mount; the fixture must exercise the reader's next step.
And *a scare in a walk deserves a measurement before a fix*: the
"missing controls" would have sent a rendering hunt; printing the real
bounds headlessly took two minutes and dismissed it.

## Addendum — 2026-08-13, v2.0.0: the programmable rack

David's directive: *decide what would make this software a good v2.0.0
and build that.* The decision was delegated, so it was grounded rather
than invented.

**How the call was made.** The gap list here is drained — what remains
is settled won't-fixes with written verdicts — so a 2.0 could not come
from debt. It came from the extensibility arc's own recorded direction:
*every shipped catalog gets a user-writable drop-in sibling.* Six had
one by v1.305.0. A grep for the seventh found the omission: the DEVICE
catalog — the rack, the thing the product is named for — could only be
extended by authoring a NetBeans plugin in Java. That is the one
extension point whose absence changes what the product *is*, which is
what a major version should mark.

**What shipped.** `~/.nmox/devices.d/*.json` → a real device on the
shelf. `DeviceFile` is the pure judge (parse + validate, no I/O, no
Swing); `JsonDeviceExtension` is a deliberately thin adapter onto the
frozen SPI; `UserDevices` is the drop-in reader with the family's lazy
signature cache and skip-with-note law; `DeviceCatalog.all()` merges
them beside Lookup extensions so both face the same `validate()`.

**The design decision worth keeping: the host already held the laws.**
Because `ExtensionDevice` gates every `exec` on workspace trust, derives
button colour from role, and demands accessible names, JSON devices
inherited the entire security and consistency model on day one — the
adapter adds no law of its own. *When a host enforces the rules instead
of trusting its plugins, a new plugin LANGUAGE costs almost nothing.*
The v1.55.0 shape-B decision (a small declarative contract hosted by the
rack, rather than freezing `RackDevice`) is what made a 2.0 buildable in
a single session, three hundred releases later.

**The validation posture.** A device file executes commands, so it is
the strictest drop-in: argv only (no shell metacharacters), a bare tool
name (never a path), no knob-built tool names, no unknown `{{vars}}`,
declared ports only — and any breach skips the file WHOLE with the
reason logged against its filename. Three mutation proofs pin the ones
that matter (shell refusal, tool-path refusal, catalog wiring).

**A gate worth copying.** `DeviceFileDocsTest` reads the fenced JSON out
of `device-files.md` and the tutorial and feeds it to the real parser,
so a documented example cannot rot into syntax the product rejects; it
also asserts the tutorial's deliberately-refused example really is
refused. *Worked examples are fixtures, not prose.* Its first run caught
the gate's own too-loose heuristic — ports carry `"id"` too, so the
discriminator had to be `"buttons"`.

**Compatibility.** Additive: 1.x patches, presets, workspaces and SPI
plugins load unchanged; the drop-in directory does not exist until a
user makes one. The major version marks the identity change, and the
CHANGELOG says so rather than implying a break.

## Addendum — 2026-08-13, the documentation pass (v1.361–v1.362)

David's ask: "we've made lots of changes to the product — let's go over
the documentation and make sure it's current and instructive." Two
releases, and the second one exists because of what the first one found.

**Instructive (v1.361.0).** The elevation arc (v1.357–v1.360) had
shipped a source-aware Browser that no document explained. The new
`docs/tutorials/browser-to-source.md` walks the whole loop in one
sitting on a page the reader builds in two minutes — pick an element,
land on the producing line, restyle from DevTools, watch the stylesheet
change on disk — and ends with a limits table naming every refusal, so
a reader who hits one knows it is a decision and not a failure. Before
shipping it, every claim was checked against `DevToolsPanel`: the
button labels, the double-click gesture, and all six refusal strings
match the code verbatim. *A tutorial promising a gesture the product
does not have is worse than no tutorial.*

**Current (v1.361.0).** The user guide's DevTools bullet, a new
toolchain-native-lanes paragraph (the v1.350–v1.352 deno/rust/go
passes, including the gofmt exit-contract note), the seven-tab
correction, a README feature section, CLAUDE.md caught up over six
releases.

**The finding, and the structural answer (v1.362.0).** Sweeping the
tutorials turned up counts that had been wrong for months: 51 devices
(two device releases stale), 78 learning spaces (twelve stale), "~50"
manifests. Nothing in the build had ever read those sentences. So the
pass ended in a gate rather than another sweep: `DocsCountGateTest`
binds every count claim in the LIVE documents to its ground truth —
devices from the generated device reference, spaces from the catalog's
slugs, manifests from `WebProjectFactory`'s own array — while the
historical logs are deliberately excluded, because *a record that
silently updates itself is not a record*.

The gate's first run rejected the docs edit that created it. The
manifest count written by hand was 64, taken from a shell range that
had swept in the adjacent `GLOB_SUFFIXES` array; reading the real array
bounds gives 60. The lesson is the familiar one in a new place: *a
number produced by a one-off shell command is a guess until something
in the build recomputes it.*

## Addendum — 2026-08-13, the elevation walk closes the arc (v1.360)

**The loop, click-proven where it ships.** The installed 1.359.0 app
walked the whole source-aware loop with real UI gestures: Pick element
→ page click swallowed, h1#headline auto-selected and highlighted;
Open Source → editor at index.html:9, the exact producing line; Edit
Style… color: tomato on the tagline → instant in-page repaint +
"Saved to style.css (.tagline)" + the on-disk file showing gray
replaced by tomato IN PLACE with every other byte identical. The
elevation arc (v1.357 inspect-to-source, v1.358 style write-back,
v1.359 review fixes, v1.360 this walk) is complete: build → review →
walk, all three findings caught by the review were invisible to the
walk (the poll leak has no pixels) and the walk proved what the tests
cannot (the real WebKit bridge, the real editor, the real file).

## Addendum — 2026-08-13, the elevation-arc review (v1.359)

**The review pays on day-old code, again.** Three finds over
v1.357–v1.358: the pick poll ran FOREVER after a successful pick
(setSelected(false) fires no ActionListener — the programmatic-disarm
trap; every timer exit path now stops explicitly, with a self-stop
backstop and a removeNotify), a duplicated selector edited the DEAD
first rule while the cascade honors the last (findRuleBlock keeps the
last match now), and page-controlled selector strings gained the
Java-side re-clip the sibling parsers already had — skipped, not
truncated, because a truncated selector silently matches the wrong
rule. The lifecycle find generalizes: **a programmatic
setSelected/setValue never fires the ActionListener that user
gestures do — any cleanup living only in the action handler is
skipped by every programmatic path.** The poll-freeze proof idiom
(fake-runner seam, count must stop growing) is the cheap way to pin
any timer-lifecycle law.

## Addendum — 2026-08-12, the elevation loop closes (v1.358)

**Style write-back ships.** Edit Style… on the picked element applies
inline instantly, then lands the declaration in the SOURCE stylesheet
— rule chosen by the page's own cascade answer (el.matches over
document.styleSheets, last match wins), file resolved through the
inspect-to-source channels, replace-in-place or indent-matched
insert. The refusals carry the design: inline <style>, unserved
sheets, compiled .css with a preprocessor sibling (the edit would be
LOST on recompile — v1.230's recompile-on-save would do the losing
immediately), unsaved editor buffers, and structural characters all
refuse with reasons while the inline preview stays. With v1.228's
save-to-reload watching, the loop is: pick in page → tweak → source
updated → page reloads from source. The elevation arc (v1.357–v1.358)
is the product's answer to the oldest split in web development — the
browser and the editor knowing different things.

## Addendum — 2026-08-12, the elevation arc opens (v1.357)

**The Browser becomes source-aware.** David's directive ("take it to
the next level — elevate web development") chose the loop every web
developer pays daily: what the browser knows about an element never
reaches the editor. Tranche 1 ships inspect-to-source — Pick element
(crosshair in the page, one-way-bridge poll, DOM tree selection) and
Open Source (page URL → file via file:// or the serving registry
ONLY, element → line via id or Nth-same-tag with comments/script
bodies neutralized line-true). The refusals carry the honesty:
remote pages and script-generated elements refuse instead of
guessing. Tranche 2 is style write-back: a declaration edited in the
DOM pane lands in the source stylesheet (selector-matched, sass
refuses honestly) — designed, not yet built.

## Addendum — 2026-08-12, the walks move into the shipped app again (v1.356)

**The three toolchain passes walked installed, all legs green.** The
day-shift walk of shipped 1.355.0 proved each pass where it ships,
process-level and headless (spawn evidence + orphan checks, no UI
automation needed): **deno** — `deno lsp` spawned from the user's PATH
deno on file-open, the injector's rewritten initialize frame was
ACCEPTED by the real server (the post-handshake
`deno/didRefreshDenoConfigurationTree` notifications carry the
workspace's own deno.json — a corrupted frame never reaches that
exchange), a .ts open bound ZERO tsserver (v1.350 suppression live)
and a .js open ALSO bound zero (the v1.354 single-authority fix's
first real-world proof); **rust** — rust-analyzer + its
proc-macro-srv spawned through the rustup toolchain path (the v1.351
probe chain resolving the real binary, not the proxy); **go** — gopls
spawned via ~/go/bin (ToolLocator's minimal-PATH resolution). All
three apps exited with ZERO orphaned servers. One observation became
ledger 83: the platform runs one LSP server per mime per project, so
a mixed .ts/.js deno workspace runs two `deno lsp` processes —
pre-existing for every multi-mime language, correctness-neutral,
recorded with a dedup-seam premise rather than fixed blind. The walk
idiom worth keeping: **for LSP surfaces, process census + handshake
side-effects are a complete headless walk** — spawn proves the
probe/authority chain, protocol notifications prove the frame
surgery, and the orphan check proves teardown, all without driving a
single pixel.

## Addendum — 2026-08-12, the arc review of the pass day (v1.354)

**The review found the day's own pattern, repeated.** v1.350 made
tsserver yield text/typescript to deno lsp and wrote "exactly one of
them returns non-null" — but the separately-registered JavaScript
provider (split out precisely so the Angular suppression couldn't
take .js down) never yielded, so a Deno workspace bound BOTH servers
on .js: the ledger-81 double-authority reborn one mime over, five
days after it was cured. The general form for the checklist: **when a
provider yields a mime, grep for its SIBLING registrations — the
suppression must cover every provider that shares the resource, and
the sibling that was split out for a good reason is exactly the one
the fix forgets.** Also found: the focused-test marker walks were
unbounded (a stray ~/deno.json — deno's own config discovery reads
ancestors — would hijack every project under $HOME; the walk now
stops at the repo's .git, marker-checked-first, shared with the LSP
checks), and PURITY resolved hasDeno before the ROSETTA-dialed kind
while GLOSS resolved kind-first (an override steered to GO still got
deno lint — the lanes now agree kind outranks a stray manifest).

## Addendum — 2026-08-12, the toolchain passes + the DevOps artifact walk (v1.346–v1.353)

**Four David-directed passes in one day, one recipe.** "Ideal for
Deno+TS" (v1.350), "premier for Rust" (v1.351), "go-to for Go"
(v1.352) each ran the same loop: recon the four surfaces (LSP
authority + honest degradation, PURITY/GLOSS AUTO lanes, Run Focused
Test, PREFLIGHT plan), bisect the real server/tool headlessly BEFORE
building, then lanes + catalog + Doctor + learning-space currency.
The per-toolchain facts worth keeping: deno lsp answers nothing
without initializationOptions.enable=true (frame-injected at the one
launch seam); rustup's rust-analyzer proxy exists-but-dies until the
component installs, so only a --version exit 0 proves the server and
the probe caches success only; gofmt -l exits ZERO with unformatted
files, so GLOSS CHECK's verdict reads the output. v1.349 closed the
Angular ledgers (rename single-authority, identifier ⌘B, resolver
truth) before the passes began.

**v1.353.0, the senior DevOps pass: build what the product
generates.** Every Dockerize Dockerfile was built against a real
Docker 29 daemon from the real generator bytes, and the walk's first
fan-out found the defect code review had blessed for ~350 releases:
the Go recipe's `go build -o /name ./...` refuses ANY module with a
second package ("cannot write multiple packages to non-directory") —
the toy single-package case was the only shape that ever built. Fixed
to build the root main package. Granted while there: the static-SPA
nginx conf (stock nginx 404s every client-route refresh; try_files
fallback live-proven with a 200 on a deep link), BuildKit cache
mounts for Rust (16s cold → 1s after a code edit, rebuilt binary
verified by running it), and base-image currency
(golang 1.26 / rust 1.95 / python 3.14 / php 8.5 / nginx 1.29, each
tag existence-checked AND built). The law this re-proves, now for
generators: **a Dockerfile that was never built is a claim, not a
product** — the same v1.241.0 lesson that hit the Angular starters.

## Addendum — 2026-08-11, the walks after the shift (v1.344–v1.345)

**The walk→fix loop closed inside one night.** The live IRC walk of
shipped 1.343.0 against Libera.Chat PROVED the v1.322.0 IrcLogTap
(window closed, log still growing with real network events) and found
its one gap: the reopened scrollback silently omitted the
closed-period messages. v1.344.0 fixed it before morning — one dim
marker line per restored transcript ("view was closed; the full
record is in ~/.nmox/irc-logs"), discriminated structurally (a live
session with NO bridge is a reopen; bridges survive tab switches,
only componentClosed clears them), written directly to the documents
so bookkeeping never bolds the tree or counts as unread. Live-proven
in the dev build against Libera; the marker visible in the reopened
transcript.

**The API Studio walk came back CLEAN** (shipped 1.344.0, live HN
API): send 200, history persisting across sessions, the Standards tab
grading the live endpoint honestly, and the v1.263.0 rename fix
holding on a fresh request. Two walks in one night — one finding
fixed same-night, one clean — is the cadence working as designed.

## Addendum — 2026-08-11, the Emmet family completes (v1.341–v1.343)

**v1.341.0 climb-up `^`** emptied the v1.329.0 grammar's
deliberately-out list — each out (CSS abbreviations, lorem, climb-up)
closed as its own release with its own laws. The implementation is a
`pendingClimbs` counter the `^` run sets and each enclosing level's
`>` branch consumes one of; climbing past the root or out of a
`(...)` group REFUSES where real Emmet silently clamps. The
group-swallow case (`(a>b^^)` rendering with the climbs silently
eaten) is why the top-level refusal exists — a mutation proof caught
that only after the case was added.

**v1.342.0, the arc review, ran probes-first**: six compositions no
single feature's tests tried together (climb×times, climb-in-group,
lorem×climb, extraction past a real tag, mid-chain `!important`, the
group wall under `*N`) printed OPEN, judged against the documented
laws, then pinned at their observed values as EmmetArcProbeTest. All
clean — the arc's first no-finding review, and the method is the
point: a CLEAN verdict earns trust by showing its probes.

**Shift ledger 2026-08-10/11 overnight: EIGHT releases**
(v1.335 floors+gauntlet · v1.336 CSS Emmet · v1.337 docs · v1.338 the
`+` combinator · v1.339 deterministic lorem · v1.340 docs · v1.341
climb-up · v1.342 review), every one live-proven before ship and
walked in the shipped app on the surfaces the dev proofs skipped.
Pipeline hygiene that came out of it: gates derive via PYTHON (sed
quoting produced a `.`-wildcard inside a `grep -Fq` literal — under
-F a dot is a dot), and the exact gate line is executed verbatim
against committed HEAD before every launch.

## Addendum — 2026-08-11, the overnight tail continues (v1.338–v1.340)

**The Emmet family closes its own outs.** v1.338.0 the `+` combinator
(`df+aic+jcc` → three declarations at the line's indent, ALL-OR-NOTHING
— one bad part refuses the whole chain, because a partial expansion is
a stylesheet mutation on a typo). v1.339.0 deterministic `lorem`
(canonical passage, default 12 words, capitalized and period-closed —
real Emmet randomizes, but output that changes between presses cannot
be pinned by a test or trusted in a diff; decorated lorem refuses
whole). The markup grammar's recorded outs are down to climb-up `^`.

**Method notes.**
- A mutation run is only a proof when the mutant VERIFIABLY applied:
  v1.338's second mutant was first applied with a perl pattern that
  silently didn't match, and the gate ran green against unmutated code.
  Grep-count the mutated pattern (1→0) before trusting any result.
- ProcessSupportTest's grandchild-reap assertion flakes on a LOADED box
  (dev-app walks + builds running beside the verify). Kill walk
  instances before `mvn verify`; a core flake on an editor-only diff is
  the tell.
- The windows DAP pair (JsDebugServerTest + RealChromeIntegrationTest)
  flaked main on a DOCS-ONLY diff (v1.337); `gh run rerun --failed`
  healed it and the resume-script (main-green → tag → assets) finished
  the release.

## Addendum — 2026-08-11, the overnight tail (v1.335–v1.337)

**v1.335.0 — the floors ratchet, and the update center crosses the
marathon.** The ui line floor rose 0.56 → 0.57 (everything else
sub-point — not ratchet room; rack Windows-bound). The gauntlet: a
stock 1.323.0 portable self-updated headlessly through the real update
center across exactly the twelve marathon releases — installed **in
place** (writable cluster, the v1.298.0 behavior), all eleven module
jars byte-verified at 1.334.0, clean reboot. The false alarm worth
keeping: the log TAIL reads "Updates not found. updates=0" — that is
the second refresh converging AFTER the successful install. Read the
whole log before calling a gauntlet red.

**v1.336.0 — Emmet speaks CSS**, the v1.329 grammar's own recorded out
closed. CssEmmet is a written-down exact-match subset (keyword table,
numeric family with longest-prefix and unit suffixes, colors, `!`)
because a fuzzy match that guesses wrong mutates the stylesheet; a
token after `:` never expands. Live-proven in the dev build on
text/css and .scss — with the v1.227 swatch layer painting the freshly
expanded `#f00`, two features composing on screen — and mutation-proven
×3 by name. The SHIPPED 1.336.0 walk covered the third surface
(.less): three-value box, `dib`, and the value-position refusal, all
clean.

**The gate-literal law's fifth strike, new failure mode.** The v1.336
docs gate died on `**CSS**` — regex metacharacters ("repetition-
operator operand invalid") — AFTER the merge and BEFORE the tag,
leaving a merged PR with no release; a hand-written resume script
(main-green → tag → assets) completed it. Rules now: docs gates grep
with **`-Fq`** (fixed strings), the pre-launch proof must run the EXACT
gate line (proving an escaped variant proves nothing), and a gate that
dies after "merged" is resumed from the failed stage, never re-run.

## Addendum — 2026-08-10/11, the six-release iteration (v1.329–v1.334)

David's ask, verbatim: six releases toward "the go-to product for web
developers, designers, and engineers." The slate: two flagship grants,
one lens walk, then the walk→review→docs quality tail.

**The grants.** v1.329 Emmet (⌥⌘E, HTML + Angular templates — a
written-down grammar subset where the refusals are features: bare words
expand only when they ARE elements, unparseable text is never touched).
v1.330 design tokens (var( completion with swatch icons, ⌘-click
usage→declaration, swatches through the indirection — extending the
v1.227 design package exactly where its own javadoc said it stopped).

**The walks paid, again.** v1.331's Classic Kit artifact walk came back
all-clean against 2026 toolchains — the second clean walk ever, and the
kit work-list (PWA→Standards→Classic) closed. v1.332 walked the two new
features in the SHIPPED app on the mime surfaces the dev proofs skipped
and found the auto-pair trap: typing {text} the way anyone does leaves
the caret before the auto-closed brace, and the chord refused. The
diagnostic tell was the STATUS BAR COLUMN (2:22 on a 22-char line) —
when a gesture refuses, check where the caret actually is before
blaming the gesture.

**The review paid, again — and its headline is a law regressing in
day-old code.** CssVarHyperlink paid a full getText per ⌘-mouse-move —
the exact class the v1.234 review fixed in its SIBLING, whose javadoc
carries the whole rationale. Fresh code next to a documented cure still
regressed it; gates that name laws (the new hyperlinkTextCached test)
are the only thing that scales. Also: the token cache hoarded a stale
entry PER SAVE (key carried the freshness stamp; now path-keyed with
the stamp in the value), completion accept bypassed the declared house
splice (CompletionEdits public on its second consumer — the KitFiles
precedent), and the var( auto-popup got a plausible-cause fix recorded
honestly as unverified.

**Method notes worth keeping.**
- The committed-content docs gate caught a bad literal on THREE
  consecutive derivations (casing, wrong-source phrase). Literals must
  be proven against `git show HEAD:` — never trusted from memory.
- `open_application` on macOS launches the DEFAULT-userdir instance —
  refocusing a --userdir walk instance needs a window click, never the
  app-level open.
- Focus theft mid-`type` aborts keystroke delivery cleanly (the harness
  says how many landed); re-check the document, don't re-type blind.

## Addendum — 2026-08-10, the Task Board and what walking it twice found (v1.320–v1.326)

Six releases. A new surface, its review, and its walk — in that order,
which is the order that keeps paying.

**The releases.** v1.320 the learner walk of space #89 (probed ports +
banner-truth announce); v1.321 the arc review that found the mirror of
its own law (*every seam fix needs two proofs — the seam diverges, and
the call site exists*); v1.322 a debt sprint (ledger 66 closed, floors
ratcheted); v1.323 the **Task Board** — a per-project kanban on ⌥⌘1
persisted as `.nmoxtasks.json`, the sixth studio file; v1.324 its walk in
the shipped app; v1.325 its arc review; v1.326 the walk of THAT.

**The review's find is the v1.212.0 class, and enumeration is what found
it.** Listing all twelve `board.<mutator>(` call sites showed eleven
inside `mutate()` — the one path that repaints, saves, and checks for a
foreign edit — and one bare. That one was Delete Column, so the column
left the model while the screen kept showing it and the file kept it;
and because no rebuild ran, the header menus still held pre-delete
indices, so a second click removed a *different* column. Fixed
structurally: a gate now fails the build on any board mutation not on a
`mutate(` line. **Enumerate the call sites of the thing that must always
happen; the exception is the bug.**

**The walk's find sat underneath all three fixes.** `Popups.selectOnTrigger`
is inert on a drag-enabled JList, so the card menu's Edit…/Delete… were
dead on any card the user had not already left-clicked. What made this
provable was choosing an assertion the helper alone can satisfy: a
right-click in EMPTY SPACE must CLEAR the selection. It didn't — so the
listener never ran, and no reading of Swing internals was needed. The
fix hooks `getPopupLocation`, which Swing calls inside the popup path
itself. **When a helper might not be running, test the side effect only
that helper produces.**

**Two process lessons, both about believing evidence.**
- *A known-good control term first.* v1.324's ⌘I came back empty for a
  task card — and empty for `Docker` too, through the same field. Two
  empties with one control means the harness, not the product; the reach
  moved to a query-level unit test instead of a fabricated fix.
- *A working-tree grep cannot prove a file shipped.* v1.325's changelog
  entry never landed: `reset --soft` + `commit` commits only STAGED
  content, and the entry was written after that release's wip commit.
  The docs-landed gate greps the working tree, which held the unstaged
  edit, so it passed. Gate on committed content (`git show HEAD:<file>`).

**Also recorded, not fixed:** repeated synthesized right-clicks at one
coordinate do not re-open a popup in this automation (a different column
header opens on the first try every time), so a menu that "won't open"
on the second attempt is the harness. This cost real time before a
control experiment settled it.

## Addendum — 2026-08-08/09, the walks move into the shipped app (v1.316–v1.318)

Three releases that changed WHERE verification happens: the persona
walks now run in the installed build, right after it ships, and each
one paid immediately.

- **v1.316.0** was the arc review over the day's own fresh code — and
  the probe-first method turned on itself found a real one: a nested
  `data: { path: '…' }` object whose key sat on its OWN line listed as
  a phantom route (the single-line form was safe only because the
  chain matches once per line). Fixed structurally with an
  inside-a-value-object guard rather than a special case. *Probe the
  code you wrote this morning with the inputs you didn't think of this
  morning.*

- **v1.317.0** walked the framework bet end to end in the INSTALLED
  1.316.0 — template → silent install of the proven 21.2 pins → all
  three switcher gestures → the routes outline with the v1.316.0 fix
  observed live in the release that shipped it. The find hid on the
  NEIGHBORING surface: the switcher opened the product's own template
  stylesheet and the Navigator said "No structure to show" — `CSS_SEL`
  demanded the brace END the line, so every single-line rule
  (`main { text-align: center; }`) had been invisible since the
  outline shipped in v1.4.3, ~300 releases. **Walking a feature in the
  shipped app catches what the dev build already blessed, and the find
  usually hides one surface over.**

- **v1.318.0** completed the serving leg in the shipped build: Run →
  `ng serve` in 0.8s → the ⇄ chip → the Browser auto-opening at
  `http://[::1]:4200/` (the v1.259.0 loopback rewrite visibly at work
  — ng binds `::1` only) → the app rendering through the h2c-flagged
  FX 26 WebView → the DevTools Angular pane reading the live tree
  (Angular 21.2.19, `<_App>`). Zero orphans after Stop.

  The wall it hit first became the grant: **`ng serve` hard-refuses
  node below 20.19/22.12 while `npm install` sails through** — npm
  does not enforce engines — so the refusal lands at first Run, in raw
  red CLI text, exactly where a newcomer stands. The CommandExecutor
  pump now translates the refusal shape Angular's CLI and Vite share
  (`requires … Node.js version`) once per run with the way out
  (nvm/brew, and Environment Doctor to see which node the IDE found).
  npm's `EBADENGINE` WARNING is deliberately not rescued: it stops
  nothing. Two rules pinned in the tests: verbatim captured lines, not
  paraphrases; and a pump-WIRING gate, because **a predicate with
  green tests and no call site is a payload without a gate** (the
  v1.216.0 class — deleting the pump block now fails a test by name).

## Addendum — 2026-08-08 day, the Angular files a developer actually moves between (v1.313–v1.314)

Two releases on the framework bet, and one process find that mattered
more than either.

- **v1.313.0** finished the component switcher. v1.219.0 had given
  component ↔ template; the other two members of the four-file set —
  the stylesheet and the spec — had no gesture at all. Resolution lives
  in the pure `NgSwitch` (both decorator spellings, `styleUrl` and
  `styleUrls`, first entry wins; the sibling convention in any
  extension `ng new --style` offers; a spec has no spec of its own),
  and every absence is a status line rather than a guess.

  **The live walk paid for itself.** "Open Component Class" was
  registered on `Editors/text/css/Popup` only, and css-prep resolves
  `.scss`/`.less` to their OWN mimes before our resolvers see them
  (the v1.230.0 finding, where the same gap had silently kept the
  colour swatches, the picker and the Prettier menu off real SCSS
  files). On a real `.scss` editor the menu item simply wasn't there.
  All three mimes are now registered and gate-pinned. *The recurrence
  says the css-prep mime rule deserves to be the first thing checked
  whenever anything is registered on `text/css`.*

  The mutation lesson repeated too, for the sixth time and with a
  sharper formulation: the first styles proof SURVIVED because the test
  used a `styleUrl` that ALSO matched the sibling convention, so
  breaking the pattern let the FALLBACK return the same file.
  **Fallbacks are the usual masker** — when a function has one, the
  divergent input is the one where fallback and primary disagree.

- **v1.314.0** did for `app.routes.ts` what v1.292.0 did for Express
  server files. Probed first, as the method now requires: a real routes
  file outlined as ZERO items. The extractor was right (one exported
  array, no functions, no classes) and useless, because the structure
  of that file IS its route table. Routes now list as `/`, `/heroes`,
  `/admin`, `/**` with their targets — eager component, lazy symbol, or
  redirect — children nested, click landing on the `path:` line.

  The narrowing rule is worth keeping: fire only where the file BOTH
  imports `@angular/router` AND annotates a `Routes` type. Either alone
  is too weak (half the components in a workspace import `RouterLink`;
  `path:` is an ordinary key) and the AND costs nothing, because
  `: Routes` cannot be written without the import. **When a heuristic
  needs narrowing, look for two signals that co-occur by construction
  rather than one signal made stricter.**

- **The find: conflict markers were sitting in two committed files.**
  The v1.307.0 process slip left a `<<<<<<<` / `=======` / `>>>>>>>`
  triple wrapping the top of `CHANGELOG.md` and inside
  `PlainTables.java`'s javadoc, and both rode v1.308 through v1.313 —
  six releases published a changelog whose first visible line was a
  merge artifact.

  Why nothing caught it is the lesson. Every docs gate in this project
  asserts that a document CONTAINS a substring, and **a substring
  survives a marker sitting above it**. Content assertions cannot see
  structural damage. `ConflictMarkerGateTest` now reads the shape
  instead, repo-wide, and it found the second instance the first time
  it ran — which is the entire argument for shape checks alongside
  content checks. (It builds its own forbidden patterns at runtime, so
  the gate never has to exempt itself; an exemption is how the next
  real marker would hide.)

  The process half: the slip happened because wip commits landed on
  `main` before the unit's branch existed. `git checkout -b` before the
  first commit of a unit is not bookkeeping — it is what keeps a
  half-resolved merge from reaching the default branch.

## Addendum — 2026-08-08 day, laws need retroactive sweeps (v1.309–v1.311)

Three releases that chain into one lesson: **a law only protects the
code written after it, unless someone goes back for the rest.**

- **v1.309.0** walked the Standards and PWA kits as the site-launch
  persona — the first walk since they shipped in v1.20/v1.21, ~290
  releases earlier. The method is worth keeping for pure-builder
  surfaces: instead of reading the generator, **generate a real site
  and validate the artifact**. That immediately showed the service
  worker precaching only 2 of the 5 icons the kit writes — the manifest
  references the maskable pair and index.html the apple-touch icon, so
  an installed PWA gone offline showed broken home-screen and splash
  art, defeating the kit's entire "install and work offline" promise.
  Precache is now keyed off the same `ICON_FILES` constant `write()`
  uses, so the two can't drift. The walk also found both kits cutting
  a long manifest `short_name` with a raw `substring(0, 12)` — a
  trailing space and a possible mid-surrogate cut (the v1.287.0
  code-point class) — now one shared `KitFiles.shortName`.

- **v1.310.0** carried the walk into Learning Spaces and found that the
  community-catalog drop-in (`~/.nmox/learn-catalog.d`) — the FIRST
  drop-in surface, v1.53.0, five surfaces and 240 releases before the
  path law was written in v1.293.0 — passed sample-file paths straight
  to `new File(dir, path)`. A catalog with `"path": "../../../.zshrc"`
  wrote its content over a file elsewhere on disk at space-creation
  time. `LearningSpace.resolveInside` now canonicalizes and refuses any
  path that escapes the space. **The standing lesson: when a law is
  introduced, sweep the surfaces that PREDATE it — they are exactly the
  ones nobody thinks to check.**

- **v1.311.0** turned that lesson on the previous night's own law. The
  v1.306/v1.307 html-render sweeps closed the `<html><img src>`
  paint-time-fetch class in tables and IRC, but the gate enumerated
  `new JTable`, so JLabel-based CELL RENDERERS were never checked.
  Three were live: API Studio's collections tree (names imported from
  Postman/HAR/OpenAPI), its send history (imported URLs), and the
  Navigator outline — which escaped the item name in one branch and set
  it RAW in the other, and outline names come from parsed source (since
  v1.292.0 even string literals out of it), so opening a cloned repo's
  file could trigger the fetch.

  **What made this a good unit rather than a blanket sweep:** DB
  Studio's tree and saved-query renderers use `<html>` DELIBERATELY for
  bold and colour and already escape every external value — disabling
  HTML there would show users raw markup. The rule is therefore
  *escape or disable depending on whether the renderer MEANS its
  markup*, and the correct renderers are recorded as verified-clean
  rather than "fixed".

## Addendum — 2026-08-08 night, doctor.d + the html-render security arc (v1.304–v1.307)

The night's tail closed the drop-in family and then reopened, and
finished, a security bug class that had been half-closed for a hundred
releases.

- **v1.304.0** docs truth (this file through v1.303).
- **v1.305.0** shipped the sixth and final named drop-in seam,
  **doctor.d**: `~/.nmox/doctor.d/*.json` probes join the Environment
  Doctor, riding the same 4-second launcher and honest `detailFor`
  wording as the built-ins, marked `· yours`. The drop-in family is now
  complete at six surfaces — learn-catalog.d (v1.53), templates.d
  (v1.293), presets.d (v1.294), api-library.d (v1.297), dockerize.d
  (v1.301), doctor.d (v1.305) — each sharing one lazy-read idiom, one
  path law, and the standing rule that a drop-in never earns the
  product's own trust. The Doctor probe is the strictest of the six
  because it EXECUTES on open: bare PATH-resolved tool names only,
  flag-shaped args only, one bad field disqualifies the whole file, and
  refusals render as visible `skipped —` rows.

- **v1.306.0 and v1.307.0 closed the html-render security class across
  its last two homes.** Swing's `JLabel` — and therefore every
  `DefaultTableCellRenderer` and list/tree cell renderer — RENDERS a
  value that starts with `<html>`, so an `<img src="http://…">` makes
  the IDE's own JVM fetch an attacker-chosen URL at paint time. This
  was fixed in v1.208.0, but only in Browser DevTools where it was
  first found. A review found it standing open everywhere else text
  from outside the IDE reaches a Swing label:
  - **v1.306.0** swept the studio TABLES (API response headers, DB
    result cells, docker names, probed tool output, port-scan process
    names, flight-recorder commands) behind a single
    `core.util.PlainTables` helper — the one place the Swing
    `"html.disable"` switch is spelled — with `PlainTableGateTest`
    failing the build on any new `new JTable` file that doesn't route
    through it.
  - **v1.307.0** closed the remotely-triggerable home: the IRC client's
    nick list, channel tree, and topic label all show text a hostile
    server chooses. The transcript was already a styled document
    (safe); the three JLabel-based surfaces were not.

  Two lessons worth keeping. **The ordering trap:** `html.disable` must
  be set at renderer CONSTRUCTION, before the first `setText` —
  `BasicHTML` installs the HTML view on the text change, so setting the
  property afterward cannot undo an already-built view. A test
  (`plainAfterRenderIsTooLate`) pins this so a refactor can't
  reintroduce the fetch. **The negative control:** each fix carries a
  test proving stock Swing really DOES render the markup, so the
  defense is proven against a live failure mode, not an assumption.

  Process slip, recorded so it isn't repeated: v1.307's wip commits
  landed on `main` before the unit's branch existed, so the ship gate's
  `git pull --ff-only` failed on the divergence even though the PR had
  merged cleanly — the fix was `git reset --hard origin/main` then a
  manual tag+release. **The branch-first law — `git checkout -b` before
  the FIRST commit of every unit — exists exactly to prevent this.**

## Addendum — 2026-08-07/08 night, the drop-in family completes (v1.300–v1.303)

The night shift finished what the evening started: the candidate list
above was worked, and the drop-in family now numbers FIVE surfaces
sharing one idiom and one path law — learn-catalog.d (v1.53),
templates.d (v1.293), presets.d (v1.294), api-library.d (v1.297), and
now **dockerize.d**.

- **v1.300.0** was the docs close of the evening arc (this file through
  v1.299). Its pipeline recorded an ops recipe worth keeping: a GitHub
  502 mid-merge left the PR OPEN and a retry answered "Merge already in
  progress" — the fix is to wait ~90 seconds and retry the SAME merge,
  not to force anything; it completed clean.
- **v1.301.0** shipped the fourth seam: `~/.nmox/dockerize.d/*.json`
  recipes join the Docker panel's Dockerize tab beside the detected
  generators — a team's blessed Dockerfile/compose set becomes a
  drop-in, with `{{image}}` substitution and the SAME path law as
  templates (one public `UserTemplates.pathProblem`, one recipe-wide
  refusal). The release also resolved the mutation-divergence class
  STRUCTURALLY after its fourth instance: a string-presence source-gate
  cannot see `if (false && …)` — the surviving mutant kept the asserted
  literal while dead. The answer is not a cleverer grep: **a guard
  belongs in testable code, not in a private UI method** —
  `DockerRecipes.resolveInside` is a public normalize+startsWith seam a
  behavioral test kills the mutant through. Corollary law, learned the
  expensive way in the same unit: **wip-commit after ANY new code added
  mid-unit**, because the mutation-restore `git checkout --` reverted
  an uncommitted helper and the compile error looked like a product bug.
- **v1.302.0** reviewed the whole five-surface family and found one
  real bug in day-old code: the Dockerize recipe combo held PARSED
  recipe objects, so editing the drop-in file and pressing Regenerate
  previewed the STALE parse — the drop-in promise (edit the file, see
  the change) broken at the last step. The law: **a combo or list
  holding parsed objects previews stale data after the backing file
  changes — store the identity, resolve against a fresh load at use
  time** (`DockerRecipes.findByName`), and say so when the identity no
  longer resolves. The other four surfaces were verified CLEAN against
  the same lens (they all re-list on open; the combo was the one
  surface that cached across the gesture).
- **v1.303.0** was the Environment Doctor's first persona walk
  (machine-setup), and it found the honesty bug hiding in the Status
  column since v1.25.0: a probe whose version command FAILED had its
  error text quoted as if it were a version, with a ✓ beside it —
  cwebp's usage banner as "Usage:", and a crashing corepack pnpm shim's
  stack-trace path as pnpm's "version". The one surface whose job is
  saying "this tool is broken on your machine" vouched for the broken
  tool. Nonzero probes now read "found — but its version command failed
  (exit N)", cwebp joined the `-version` dialect holdouts, and the
  timeout sentinel (exit −1) keeps a version the wedged tool already
  printed — pinned by the pre-existing wedged-pipe test, which caught
  the new rule over-reaching on its first run. The method note: the
  house tests defend documented behaviour in BOTH directions, including
  against the fix that comes next.

The remaining candidate from the v1.294 list — Doctor probes as a
drop-in — stood at v1.303, and v1.305 shipped it (below).

## Addendum — 2026-08-07, the extensibility arc (v1.291–v1.294)

The day carried the marathon past the persona walks and into structure,
on David's explicit mandate: *clean it up, organize it, give it
direction, help it grow, make it extensible, make it moldable.*

- **v1.291.0** docs truth for the night shift; **v1.292.0** the editor
  persona walk — the Navigator outlined an Express `server.js` as
  nothing because the extractor, correct about functions and classes,
  was blind to the dominant idiom: such a file's structure IS its route
  table. `app.get('/health', …)` now outlines as `GET /health` with
  click-to-line, and the extractor probe-first method (prove the engine
  headlessly BEFORE judging the surface) is the lesson worth keeping.
- **v1.293.0** closed tech-debt item #1 on its extensibility half:
  `~/.nmox/templates.d/*.json` drop-ins join the New Project wizard.
  The built-ins deliberately stay in code — their pins carry
  gate-enforced version ceilings. The substance is safety: the path law
  (an unsafe path disqualifies the WHOLE template), and no borrowed
  trust — a drop-in is data from anywhere, so customs keep the
  Workspace Trust prompt and the optional install asks first.
- **v1.294.0** the same idiom for rack presets: `~/.nmox/presets.d`
  joins the Presets menu, and the format IS the Save Patch format —
  capture a wiring once, have it everywhere.

**The direction this states.** The product now has THREE user-facing
drop-in surfaces (learn-catalog.d v1.53, templates.d v1.293, presets.d
v1.294) plus the frozen Device SPI (v1.55) for compiled extensions.
That is the moldability story: every catalog the product ships should
have a user-writable sibling directory, read lazily, malformed entries
skipped with a note, and NEVER granted the trust the product's own
artifacts earn. Candidate next seams, in value order: API Studio
collections (a .nmoxapi.json drop-in library), Dockerize recipes, and
Doctor probes. The counter-principle is equally standing: content whose
correctness is gate-enforced (template pins, device wiring) stays in
code where the gates can see it.

The windows lane earned its keep again: a multi-line literal in a
source-gate assertion died on the CRLF checkout (the v1.42.0 class) —
normalize `\r\n` → `\n` after every `Files.readString` a source-gate
asserts on.

**The arc's tail (v1.295–v1.299), same evening.** v1.295 stated the
direction above in this file; v1.296 reviewed the arc (two finds: the
Presets double-click stacked two popups — the off-EDT menu hop lets each
click post its own scan, so the button now disables until its menu is
up — and a verbatim `.nmoxrack.json` copy displayed as "Name.nmoxrack");
v1.297 shipped the third loop, the request library
(`~/.nmox/api-library.d`, and the format is `.http` DELIBERATELY — the
workspace file is keychain-coupled, the dialect is the sharing format,
so the secrets law holds at both ends with zero new code); v1.298
re-proved the update center headlessly across the whole stretch (stock
v1.288.0 → in-app → 1.297.0, updates=11, clean converge, eleven modules
Enabled on restart, cluster manifests byte-verified; observation: a
WRITABLE cluster installs in place rather than shadowing in the
userdir); v1.299 ratcheted seven JaCoCo floors — and taught a ratchet
law red-first: **a floor must clear the LOWEST honest lane, and the
windows lane is rack's binding measurement** (.76 there vs .78 on unix,
POSIX-gated tests skip), so rack held at .75. Measure against the
windows lane before ratcheting.

## Addendum — 2026-08-07, the night shift (v1.288–v1.290)

**Three more releases, and the shape of the night is one theme finishing
itself.** v1.288.0 walked the Workbench — the home base — and found its
RECENT FILES and PROJECTS rows were the organize sweep's last holdout:
you could open anything and forget nothing. The reason a learning space
sat in the daily list for the life of the install turned out to be
structural rather than cosmetic: the prune only sweeps *vanished* files,
and `~/.nmox/learn` directories never vanish. So each row grew a
right-click **Forget — the file/project stays on disk**, list-only,
with the AIMED project exempt because it re-adds itself to the list head
(a Forget there would be a lie).

v1.289.0 followed the cause upstream. New Learning Space… had had **no
inverse since v1.24.0**, which is why those directories accumulate at
all — making learning spaces the sweep's *last creator*, after API
requests (v1.263.0), saved queries (v1.266.0), components (v1.268.0),
networks and deployments (v1.269.0) and the Workbench rows themselves.
File ▸ Learning Spaces… lists them with Open and Discard, guarded the
way the Experiments manager guards its own: safe-default confirm, the
marker file as the contract so the method can never become a general
`rm -rf`, and a must-be-under-the-home check so a marker dropped
elsewhere on disk cannot authorize deleting that tree.

v1.290.0 is the arc review over v1.287–v1.289, and it found one real bug
**in code a few hours old**: v1.289's Discard stopped the devices when
you dropped the space the studio was aimed at, but left the aim pointing
at a directory that no longer existed — blank tree, orphan root, the
deleted path still on the status line. That is the COMMON path, not an
exotic one, because Discard sits beside Open. An aimed discard now
re-aims at `~/NMOX` (the v1.33.1 known-good home), strictly AFTER the
delete, quietly, and only when it was the aimed space.

Three lessons from the night, in order of how much they will cost the
next person:

- **The mutation-divergence lesson repeated, one release after it was
  written.** v1.290's second mutant survived its first test because the
  assertion checked that a guard *appears* in the source — and the
  sibling panic block still carries one, so an unguarded re-aim read as
  correct. Counting the guarded blocks kills it. Taken with v1.287.0's
  surrogate metric, this is now twice in two days: **"does the mutant
  actually diverge under this input?" belongs on the checklist, not in
  the lessons file.**

- **Hover behaviour cannot be verified by automation, which is what
  four rounds of ledger-76 instrumentation actually established.** A
  global AWTEventListener measured **three `MOUSE_MOVED` events for an
  entire session** — the synthetic cursor warp delivers enter/exit but
  essentially no motion, and Swing tooltips need both. Ledger 76 stands
  open with the registration site, the enter delivery and the manager's
  never-invoked overload all ruled in or out; the remaining work needs
  hands on a real mouse. The truncation the tooltip backs up is
  live-proven either way.

- **Two pipeline hazards were mine, not CI's.** The gate watcher parsed
  `gh pr checks` with default awk field splitting, but check names
  contain spaces (`build (macos-latest)`), so `$2` was never `pass` and
  two green runs reported CHECKS-TIMEOUT — the output is TAB-separated.
  And `brew upgrade --cask` failing with `ditto: No space left on
  device` was a full disk at 356 MB free, not a bad artifact; the
  marathon's own debris cleared 29 GB in one `brew cleanup --prune=all`.

## Addendum — 2026-08-06, the two-shift persona day (v1.278–v1.287)

**Ten releases in one day, and eight of them came from two persona walks.**
The morning walked the Task Rack (the product's signature surface, never
walked before); the evening walked Project Studio as a developer starting a
fresh Express API. The method note that matters: **three finds were made by
the click that verified the previous fix** — going back to live-prove a
shipped release is what produced the next one.

The Task Rack walk (v1.278–v1.283): a patchless project kept the previous
project's devices mounted, with Save Patch writing project A's rack into
project B's file (v1.278.0); the Workbench listed the project FOLDER as an
open file, once per open (v1.279.0); Presets and Load Patch destroyed
unsaved work with no confirm while undo was already cleared by design
(v1.280.0); Save Patch fired the user's save-on-change pipeline because the
IDE's own .nmox*.json read as source — new core.util.IdeWorkspaceFiles
states the rule as the naming convention (v1.281.0); and VERITAS's
"UNTRUSTED WORKSPACE — EXECUTION REFUSED" painted as "ED WORKSPACE —
EXECUTION REFUSED": single-line LCDs trimmed the FRONT, multi-line the
BACK, two halves of one widget disagreeing since v1.0 (v1.282.0). v1.283.0
then corrected v1.282.0's own claim: the tooltip half never fires — no
LcdDisplay tooltip has EVER fired (RackButton's works on the same hover,
the editable LCD's v1.0 tooltip never showed, a headless probe returns the
right string) — recorded as ledger 76 with the bisect, not patched by a
third guess.

The Project Studio walk (v1.284–v1.286): the wizard→install→Run→serve→
Browser happy path was CLEAN live, and every find was an organize gesture.
Renaming a script onto an existing name silently destroyed the RUNNING dev
script (the map-fold kept the last row; the old unit test PINNED the buggy
list) plus Save dropped a half-typed cell edit (v1.284.0); the file tree's
Cut/Copy/Delete had been advertised and PERMANENTLY DISABLED since the
v1.64.0 rewrite — CallbackSystemActions with no ExplorerUtils bindings, 220
releases of grey menu items, with a new root guard so the checkout cannot
delete itself (v1.285.0); and a JavaScript IDE offered no JavaScript file
in New File — WebProjectRecommendedTemplates' privileged list had named
four paths NO shipped module ever registered, so the float-to-top feature
pointed at ghosts, now registered for real and layer-gated (v1.286.0).

v1.287.0 is the night-arc review over all nine: two fixes (fit()'s
truncation chopped UTF-16 units and could strand a lone high surrogate —
the v1.149.0 cap class reintroduced by day-old code; the template content
files lived in two homes) and one hard-won test lesson: **the first
surrogate mutation test let the mutant survive because under a uniform
per-unit width metric a dangling surrogate can never be the loop's stopping
point — the chop styles converge. Pick inputs where the mutant's behavior
DIVERGES (a font-like metric where a lone surrogate is width 0), not
inputs that merely contain the hazard.** Verified CLEAN: removeDevice
disposes running devices (the v1.278 reset is safe), the ExplorerUtils
activation lifecycle, the v1.281 filter placement.

Also this day: GitHub Actions had a rough stretch — an action-download
outage, a 6-hour zombie release run, runner queue starvation, and dropped
tag webhooks. The recipe that worked: when a tag's Release run never
appears and no release object exists, delete + re-push the IDENTICAL tag
(same commit, nothing moves) and the run fires in seconds. The ledger-69
prefs sentinel flaked twice on fresh ubuntu runners (BackingStoreException
from the FINALLY flush after all assertions passed) and its cleanup flush
is now best-effort; the assertions are never excused.

## 2026-08-05: v1.276.0

Currency addendum 2026-08-05 (close of shift) at **v1.276.0** (the
persona day, twelve releases): the walks kept paying to the last
hour. v1.273.0 closed ledger 75 structurally — core.util.WrapLayout
exists because plain FlowLayout WRAPS at layout time but LIES one-row
in preferredLayoutSize (the exact lie that clips a second toolbar row
invisible), and the Infra property form now tracks its viewport width
so GridBag squeezes editors instead of growing an h-scrollbar; both
live-proven by resizing the shipped app. v1.274.0's Docker walk ran a
real postgres container through the whole corpus callosum (offer with
the PUBLISHED port pre-filled, Test OK, SELECT version() 5 ms) and
found ONE wrong noun — the connect status said "0 containers"
(dbstudio's internal word) beside a connection sourced FROM a Docker
container; DbEngine.containerNoun now speaks tables/collections/
databases, live-proven "— 0 tables". v1.275.0's day-tail review gave
the wire gesture's two hit zones one shared nearNub tolerance (the
press and drop sides are two ends of the SAME gesture; the literal is
pinned to a single occurrence). v1.276.0's Browser walk typed
document.title on Hacker News and got EvalError: the DevTools console
wrapped input in window.eval, which any CSP without 'unsafe-eval'
refuses — DEAD on exactly the pages worth inspecting, including the
Browser's own home page, while the sibling panes never noticed
because host-compiled executeScript payloads are NOT gated by
unsafe-eval. That distinction IS the fix (inline the expression
host-compiled; statementScript fallback for non-expressions), and the
law is worth keeping: *in a WebView, page CSP gates in-page
eval/Function but never host-injected executeScript compiles — never
route user input through window.eval.* Live-proven the same hour:
"result Hacker News" where the EvalError had been. Two process scars
also earned their keep: a verify verdict read through
grep "SUCCESS|FAILURE" exits 0 either way (count the two lines
separately), and a repo-scan gate must normalize path separators and
skip dot-directories on day one (windows-latest went red on the
popup gate's backslash starvation; caught by the main-green gate
before the tag).

## 2026-08-05: v1.271.0

Currency addendum 2026-08-05 (evening) at **v1.271.0** (the organize
sweep closes; the review and the walk both pay): five more releases.
v1.268.0 closed the organize sweep's SHARPEST instance — Block Studio
components COULD be renamed (F2, generic param editor) and that was
worse than no gesture: sibling Element references silently orphaned,
tag collisions allowed (double customElements.define throws);
BlockWorkspace.renameActive refuses invalid/taken with zero side
effects, follows references with a count, and treats the rename as a
patch boundary. The sweep law grew its rider: *an existing gesture a
generic editor provides "for free" is the most suspicious of all —
nobody designed its semantics.* v1.269.0 closed the fourth surface —
Contract Studio can forget (Remove Network… deletes the RpcSecrets
keychain entry off the EDT, LOCAL_ANVIL refuses before any dialog;
Forget deployment says the chain is untouched); the sweep now covers
every studio persisting named user artifacts (API/DB/Block/Contract).
v1.270.0 was the arc review's find: EVERY context menu in the product
acted on the SELECTED item, not the CLICKED one — setComponentPopupMenu
never moves the selection while every verb reads it; sharpest in API
Studio where a request Delete is confirm-less and keychain-wiping.
core.util.Popups.selectOnTrigger (press+release triggers, empty space
clears) wired at all four sites, PopupTargetGateTest makes the pairing
a build law — and the gate itself taught two scan lessons the same
day: skip dot-dirs (stale .claude worktrees read as offenders) and
NORMALIZE SEPARATORS (windows-latest went red because backslash paths
matched nothing and starved the subject floor — the v1.63.2 class, in
a day-old test about paths, caught by the main-green gate before the
tag). v1.271.0 was the Infra Designer's first persona walk: pressing
the wire connector dot PANNED the canvas — the nub straddles the node
edge and the press handler required inside-the-rect first — plus
silent wire refusals and a rule table that couldn't express a managed
database serving a droplet; all three fixed,
FlowCanvasWireGestureTest drives the real canvas listener headless,
and the shipped app then click-proved both directions (the nub-center
wire AND the verbatim status-line refusal). One process near-miss
worth its scar: a verify verdict read through
`grep "BUILD SUCCESS|BUILD FAILURE"` exits 0 EITHER WAY — count the
two lines separately, never match the alternation.

## 2026-08-05: v1.266.0

Currency addendum 2026-08-05 at **v1.266.0** (the persona cadence):
five more releases, four of them born from USING the product rather
than reading it. v1.262.0 closed ledger 63 by meeting the deferral's
own condition — live captures pinned HPM 2.0.9's
`[HPM] Proxy created: / -> http://localhost:3001` printing BEFORE the
server banner (hazard real for the CRA-era stack; HPM 4/wds 5 print
nothing), and the corpus yielded the rule the deferral said didn't
exist: no banner puts an arrow before its own URL, so firstLocalUrl
skips arrow-preceded URLs. v1.263.0 came from David's "try the API
studio with the Hacker News API": renaming a request threw on EVERY
keystroke since API Studio first shipped (v1.19.0, 240+ releases) —
reload()+restoreSelection() from inside the Name field's document
event re-entered bindRequest and mutated the notifying document, and
worst, the aborted bind left `loading` stuck so edits silently
stopped persisting; fixed with nodeChanged (repaint, no selection
event). **The law that found it: ask what gesture the tests never
perform — every prior gauntlet SENT requests, none ORGANIZED them.**
v1.264.0 was David's beginner pass: the Vanilla Web template's pinned
`-p 8080` killed a new user's FIRST Run on a busy port (unpinned;
http-server scans upward), EADDRINUSE now speaks human in
CommandExecutor's PUMP (one seam = every lane), and learning space
#89 "Your First Web Page" now LEADS a catalog that used to open with
Common Lisp. v1.265.0's arc review closed the v1.263.0 data-loss
CLASS: six un-finally'd `loading` raise sites (incl. applyWorkspace,
the re-aim path) became withLoading/try-finally with
LoadingGuardShapeTest making the shape a build law — raise only above
`try`, drop only inside `finally`. v1.266.0's DBA persona walk gave
saved queries their missing organize gestures (Manage… →
Rename/Delete, collision-refusing, safe-default; live-proven renamed
in the shipped app with the .nmoxdb.json byte-verified) and made the
console placeholder a real hint — the walk's first RUN had executed
the untouched `SELECT …;` as statement 1. Ledger 75 records the
narrow-pane toolbar clip. Standing method note: the persona passes
(junior, mid-level, IA, QA, contributor, designer, beginner, DBA, and
the HN-API session) are now the single richest source of shipped
fixes — each one found a defect invisible to review because there was
no wrong logic to read, only a wrong experience to have.

## 2026-08-04: the same-day tail, v1.258–v1.261

Same-day tail (v1.258–v1.261): v1.259.0 came out of the FX 26 Angular
gauntlet — `http://localhost:4321` (the URL ng serve prints) REFUSED
in the in-app Browser because the WebView loader dials only the first
resolved address and Angular 21's esbuild server binds ONLY [::1];
LoopbackUrls probes the stacks in the loader's own order and rewrites
only when the as-typed form would fail. v1.260.0 asked the v1.175.0
consumer-2 question and got NO twice: java.net.http.HttpClient has
the same first-address dial, AND fixing it unmasked the twin — the
HTTP/2 default's cleartext h2c upgrade, which esbuild never answers
(HTTP_1_1 answered in 54ms); LoopbackUrls moved to core.http, NEW
CleartextHttp pins http->1.1, both wired at all six localhost-capable
seams with by-name source gates. Law: **a refused connection can mask
a hang — re-probe after every layer you fix.** v1.261.0 closed the
baseline arc's last unproven claim: a stock v1.252.0 install (bundled
Java 21.0.11) updated in-app to 1.260.0 and booted clean on its old
runtime — the target-stays-21 law proven behaviorally, and the
update-center gauntlet now fully headless (`--modules --update-all` +
`-J-Dnetbeans.close=true`; without netbeans.close the CLI finishes
and the app sits in its GUI forever — a fake hang).

## 2026-08-04: v1.257.0

Currency addendum 2026-08-04 at **v1.257.0** (the baseline advance):
David said "advance to the future," and the bundled runtime is now
**JDK 25 LTS + OpenJFX 26.0.2** — proven in the shipped artifact, not
just a local jlink. It took four releases, and each failure was a
distinct fact worth keeping: v1.253.0 built ZERO assets because a
JDK's jmods/ directory is OPTIONAL since JDK 24 (JEP 493 linkable
run-time images); v1.254.0 ALSO built zero because **Temurin 25 ships
NEITHER jmods NOR a linkable image** — jlink refuses outright ("This
JDK does not contain packaged modules"), so that distribution simply
cannot build a bundled runtime; v1.255.0 moved the three jlink lanes
+ the windows-installer check to **Zulu 25** (all 70 jmods, verified
on a real download) while build-and-test deliberately stays on
Temurin to prove the product builds on the distro most users have.
Neither failed tag ever published a release, so `latest` never
pointed at nothing. **The law that must not move:
maven.compiler.target STAYS 21** — the update center ships module
NBMs, never a runtime, so class-69 bytecode would brick an in-app
update on an install still running bundled Java 21 (recorded at the
property in the root pom; shipped jars verified class 65). Corollary
from the same failure: when a jmods-less JDK is used, the platform
module list must come from `java --list-modules` — a hand-picked
subset measured 39 modules vs 76, silently dropping
java.compiler/jdk.jdi/jdk.attach. v1.256.0 was the live gauntlet's
own finding: the shipped app calls RESTRICTED METHODS on every boot
(JNA's System::loadLibrary from the classpath, the FX modules'
natives when the Browser opens) and JDK 25's JEP 472 warnings become
ERRORS in a future release — the base conf now grants
--enable-native-access=ALL-UNNAMED and the runtime-installing
scripts append the named javafx.graphics,javafx.web entries where
they exist. The timing law: **the conf ships only inside installers,
never through the update center, so conf-level hardening must ship
before the JDK forces it** — an install that never gets a fresh conf
can never be fixed retroactively. Two traps now structural: the
Windows .exe launcher GREPS the conf for keys instead of sourcing
it, so two default_options lines have no defined winner (extend the
one line, gate-pinned); and an unanchored sed rewrites the COMMENT
naming a flag as readily as the flag (anchor conf rewrites to the
default_options line — measured, both shells). v1.252.0, before the
baseline work, was the QA persona's find: VERITAS could not read
node:test's TAP output (P:0 F:0 on a real failing suite) — one
tallyFrom seam now parses "# pass/# fail" + "not ok N - name", with
"node" appended to the RUNNER knob per the index law. v1.257.0's
arc review then caught, in that day-old lane and across the family,
that Re-run failed joined RAW names into the runners' REGEX filters:
measured live, the raw name `applies discount (10%)` as a
--test-name-pattern SKIPPED the failing test of that exact name and
reported PASS — a false green from the truth button. Names are now
backslash-escaped per metacharacter (Pattern.quote's \Q\E is
Java-only; JS/RE2/Rust regex all speak backslash), deno's --filter
gained its /.../ regex form (bare --filter is a SUBSTRING match, so
a joined "a|b" could never match two names), pytest/cargo stay
verbatim by design. The review verified killTreeAndWait's
Process-vs-handle reap rewrite and the whole packaging chain CLEAN.

## 2026-08-03: v1.251.0

Currency addendum 2026-08-03 at **v1.251.0** (the day shift):
v1.248.0 took ledger 74 the honest way — OpenJFX 21.0.5 → 21.0.12 in
FULL lockstep (ui pom ×2, the windows workflow pin, bundle-jre.sh's
three platform sha256s), gauntleted live on the new WebKit (https
render, plain-http through the h2c-flagged loader, DevTools bridge
reading the DOM) and byte-verified in the brewed app
(javafx.web@21.0.12); the FX/JDK floors are now MEASURED from the
jmods' class versions — FX 24 = JDK 22, FX 25 = JDK 23, FX 26 =
JDK 24 — so every FX major past 21 is chained to a bundled-JDK
baseline decision. v1.249.0's day-arc review (v1.241–v1.248) found
the bundled FX runtime was the ONLY unattributed vendored component;
NOTICE now carries it and FxPinLockstepTest binds the FX version's
four homes into build-failing lockstep (mutation-proven); the
v1.246.0 wizard deletion verified complete, the org.openjfx ignore
survived, the v1.247.0 ceiling port is real. v1.250.0 delivered the
JDK 25 + FX 26 decision dossier, measured live on this box: jlink
green, the app boots with ZERO SEVERE on JDK 25 (the --add-opens set
holds), the Browser renders on FX 26's WebKit, and the v1.226.0 h2c
flag survives — docs/engineering/jdk25-fx26-dossier.md lists the
honest GO-remainder; the decision is David's. v1.251.0 ran the FIRST
CONTRIBUTOR persona: a fresh clone built the assembled app with the
documented command verbatim in 21 seconds, zero friction — the only
finds were CLAUDE.md's fossil JDK-17 Troubleshooting claims (v0.x
era), now corrected to the Java 21 baseline. Process laws from the
day: a branch touching .github/workflows needs the SSH insteadOf
bypass (the repo's local url rewrite defeats naive git@ pushes), and
after any Dependabot rebase verify mergedAt before trusting script
flow.

## 2026-08-03: v1.246.0

Currency addendum 2026-08-03 at **v1.246.0**: the queued
delete-vs-re-expose decision resolved as DELETE — the platform
`@TemplateRegistration` wizard (`WebProjectWizardIterator` + panels +
the React/Vue/Vanilla resource templates + WizardTemplateCeilingTest
+ the dependabot npm block + the root-pom JaCoCo excludes) is gone.
Rationale: the surface had been unreachable since the v1.11 chrome
pass, Project Studio's wizard is strictly richer (14 templates,
presets, npm install), and the v1.36.0 precedent (tools.build,
CodeIndexService) says superseded surfaces get deleted, not
preserved. v1.244.0's modernization made the deletion safe — the
last shipped state was proven, not broken. One wizard, one door.

## 2026-08-03: a process law

Process law added 2026-08-03 (learned the expensive way): **verify a
docs edit landed by reading the file back — never trust the script's
own "ok".** A scripted CHANGELOG insert during v1.248.0 failed its
anchor assertion inside a batched shell block. Bash does not stop at a
failing python heredoc, the traceback scrolled past under a `tail`,
and every later release anchored its insert on the entry that was
never written — so SIX shipped releases (v1.248–v1.253) carried no
CHANGELOG entry, while their code, gates and installers were all
correct. The releases never lied; the file did. Two rules follow:
a docs edit is not done until a `grep` proves it, and an assertion
inside a batched block must be the LAST thing in that block or run on
its own where its exit code is read.

## 2026-08-03: v1.245.0

Currency addendum 2026-08-03 at **v1.245.0** (the shift's last
word): two more releases after the close. **v1.243.0** — deps
housekeeping with the bump that would have lied refused: snakeyaml
2.6 + MariaDB 3.5.10 through the gate, and Dependabot's OpenJFX
21→26 pom-only bump REJECTED — ui's javafx deps are provided-scope
compile-time halves of the FX runtime the release workflow jlinks
from sha256-pinned 21.0.5 jmods, so a pom-only bump compiles the
Browser against an API it doesn't ship, skew no CI lane can see
(tests run with the maven dep, never the jlinked runtime);
dependabot.yml now ignores org.openjfx and ledger 74 owns the real
upgrade (both pins together + browser gauntlet). **v1.244.0** — the
THIRD generator home joined the proven line: the platform New
Project wizard still scaffolded Create React App (react-scripts 5,
dead upstream, unable to npm-install beside the React 19 pin
Dependabot kept fresh AROUND it) and its Vue template had marched to
vite ^8 because that home had no gate; react is now the proven Vite
set (the proof loop caught plugin-react 5 being ESM-only →
type:module), vue clamped, both npm-proven from the exact shipped
files on node 22.9, WizardTemplateCeilingTest holds the line. The
post-ship live check then found the platform template dialog itself
UNREACHABLE — both File ▸ New Project… and the Welcome tab open
Project Studio's wizard (the platform action was evicted in the
v1.11 chrome pass) — so the CRA breakage was invisible dead weight;
the fix is gated for whenever that door returns, and the
delete-vs-re-expose decision is queued for David. Method rule from
the tail: after any Dependabot rebase, verify mergedAt — `gh pr
merge` can fail "head out of date" while a checks poll reads STALE
pre-rebase runs, and script flow alone will lie about both.

## 2026-08-03: v1.242.0

Currency addendum 2026-08-03 at **v1.242.0** (the night shift's
close): three more releases. **v1.239.0** — File ▸ New Angular
Schematic…: `ng generate` as an IDE gesture (kit-action idiom,
HALO's exact schematic vocabulary, trust-gated + spawn-ledger
classified, traversal-guarded pure core), live-proven on ngdemo with
all four generated files byte-verified on disk. **v1.240.0** — the
night-tail review: the CoalescerTest sleep-based timing assumption
that flaked v1.239.0's macOS CI lane made deterministic
(await-the-dispatch — the merge it tripped over was CORRECT
coalescing), the schematic-vocabulary parity claim made structural
(source-reading gate, mutation-proven; and the mutation session
re-learned that `surefire:test` never recompiles a mutated source
and `-pl` without `-am` compiles against stale ~/.m2 — either one
makes a mutant lie). **v1.241.0** — the Angular truth release, the
night's sharpest find: the framework bet's OWN STARTERS were broken
and only installing them could show it. The ANGULAR template's ^22
pins could NEVER npm-install (Angular 22 requires TypeScript 6 —
all of it, 22.0 included — ERESOLVE against the template's own
~5.9), and the angular learning space shipped Angular-18 sketch
files with NO angular.json, so its own START (`ng serve`) had
nothing to read. Both now pin the live-proven ~21.2 + TS ~5.9 line
(the TS-5 ceiling binds), the space is a real minimal zoneless
workspace whose exact shipped files were npm-proven before ship,
both pin `@schematics/angular:component {type: component}` so ng
generate keeps emitting the `.component.*` naming the IDE's
template intelligence keys on (Angular 20+ scaffolds suffixless by
default — external suffixless repos are ledger 73), and
AngularSpacePinParityTest locks the two pin homes together. Facts
pinned so they never get re-derived: Angular's node engines are
19: >=22.0 / 20-21: ^20.19||^22.12||>=24 / 22: ^22.22.3||^24.15,
npm engines only WARN but the Angular CLI HARD-refuses (exit 3),
and the box's node 22.9 runs only Angular 19 natively (keg-only
brew node@22 = 22.23 exists for proofs). The v1.241.0 space was
then gauntleted in the shipped app: picker shows the new blurb,
scaffold lands the real workspace, and app.component.html opens
with Angular-template highlighting (@if keyword-colored,
interpolation and event bindings as expressions) — the v1.217.0
resolver claiming the space's files live. The night's law, twice
proven: *a starter that was never installed is a claim, not a
product — npm-prove every generator whose output is meant to run.*

## 2026-08-03: v1.238.0

Currency addendum 2026-08-03 at **v1.238.0** (the night shift's tail):
four more releases after the v1.234.0 review. **v1.235.0** closed the
ledger-29 remainder the affordable way — AimFollower gives six suite
windows (Welcome/Browser/IRC/Docker/Block/DB Studio) the aimed
project's node as ambient selection, so Test Project ^F6 and the Team
menu work wherever focus is (live-proven from the WELCOME tab: Test
Project (cmake-demo) ran ctest 1/1); apiclient/web3/infra stay
selection-less by the v1.46.0 architecture → ledger 72. **v1.236.0**
and **v1.237.0** applied one lens twice — *a version literal inside a
generator is invisible to every bot that keeps the rest of the repo
current*: Export CI's action pins were three majors stale (nine bumps
+ CiExportPinCurrencyTest riding Dependabot's freshness for shared
actions), Dockerize bases moved to node:24/rust:1.89/golang:1.25/
php:8.4/trixie, and the project templates moved to React 19/Express
5/Vue 3.5/eslint 10/vitest 3/Vite ^6 — with ALL SEVEN touched
templates live-proven by real npm install + build, which is exactly
how the two deliberate ceilings were found (TS stays 5.x: TS 7
dropped tsserverlibrary.js and the IDE's own intelligence needs 5;
Vite stays ^6: 7+ demands node >=22.12 and a starter must run on a
learner's node — vite 8's rolldown binding refused node 22.9 in the
proof itself). The night also re-proved the UPDATE CENTER across
seven releases of drift: a stock v1.230.0 portable updated itself
in-app to 1.237.0, all 11 modules digest-verified with originals in
update/backup, clean restart. Process laws collected: mvn output
piped through tail EATS the exit code (pipefail always); -rf resumes
assemble a STALE cluster from ~/.m2 (fresh clusters need the full
reactor); a nohup'd pipeline dies with the tool shell
(run_in_background only).

## 2026-08-03: v1.234.0

Currency addendum 2026-08-03 at **v1.234.0**: the CSS arc closed with
v1.232.0 (stylelint-lsp as the css family's second linter — trust- and
config-gated, ledger 71's recommended mitigation shipped) and the IDE
lanes opened for every stack in v1.233.0 (DOTNET/TACT/CMAKE lanes, the
glob-kinds recognition fix — "the lanes existed; the door didn't" —
the async OpenProjects barrier, and a completeness gate so a
default-null switch arm can never ship silently again). The v1.234.0
night review (two lenses over v1.226–v1.233, seven MEDs fixed) then
caught the recognition fix's own tail the same week it shipped:
~/.nimble (a DIRECTORY) made $HOME a project, CMakeLists.txt-per-subdir
fragmented ownership, and getChildren() paid a full listing per
ancestor walk. Method notes worth keeping: **a z-order comment is a
claim about a total order — decompile the anchors (warnings SHOW_OFF
420, selection SHOW_OFF 500) instead of hoping**; **a second door into
the spawn room (ProcessSupport.builder beside CommandExecutor.run)
needs its own ledger row or a gated site is invisible to the gate
audit**; and **a stale module cache after a jar swap fakes product
bugs — the corrupted dev install manufactured three of them before a
cachedir wipe told the truth** (the v1.233.0 session's detour).

## 2026-08-02: v1.231.0

Currency addendum 2026-08-02 at **v1.231.0**: the Junior CSS3 persona
— CSS Color 4 functions (oklch/oklab/lab/lch/hwb/color-mix) swatch
with real color-space math and pick back in authored form; the swatch
layer moved to TOP rack after the gauntlet showed the legacy parser's
warning background hiding modern colors. Ledger 71 records the
three-way external block on silencing those false warnings, with the
decompiled evidence. Recon lesson: the platform property DB is
current (completion knew container-type with spec docs) — probe
before assuming a whole surface is stale; the rot was only in the
value grammar.

## 2026-08-02: v1.230.0

Currency addendum 2026-08-02 at **v1.230.0**: designer pass part 4 —
Compile to CSS with recompile-on-save armed on the gesture (sass CLI,
Prettier-idiom trust-gated binary, partial refusal, error verbatim);
the scss → css → Browser-repaint loop live-proven with one ⌘S. The
gauntlet's find: **css-prep claims .scss/.less as text/scss and
text/less before our x- resolver**, so every x-scss/x-less surface
(v1.227 swatches, v1.229 picker, Prettier popup) had never reached a
real .scss file — only .sass. The failure pattern to keep: *a mime
registration is only as real as the resolver race it wins — verify
which mime a REAL file gets (the popup's action list names the owner)
before believing any per-mime feature shipped.*

## 2026-08-02: v1.229.0

Currency addendum 2026-08-02 at **v1.229.0**: designer pass part 3 —
the click-a-color picker (⌘-click a literal → chooser seeded with it →
in-authored-form replacement as one undo unit, stale-document refusal
with an honest status line; rides the same HyperlinkProviderExt idiom
as the v1.219.0 template goto). The release's gauntlet found a real
v1.227.0 bug: the swatch layer sat in the SYNTAX racks and the
CSL/TextMate coloring painted over it for every grammar-recognized
literal — `tomato` and `#hex` never showed a swatch, only
grammar-unknown names did; moved to SHOW_OFF_RACK, all forms paint.
The failure pattern to keep: *a highlight layer that loses an
attribute merge fails silently and partially — the feature "works" on
exactly the tokens the grammar doesn't know, which a quick look
mistakes for working.*

## 2026-08-02: v1.228.0

Currency addendum 2026-08-02 at **v1.228.0**: designer pass part 2 —
viewport presets (StackPane-centered WebView capped to CSS-pixel
device sizes; the media query fired live on the iPhone preset) and
save-to-reload (global FileChangeAdapter filtered to web extensions,
local-URL-only, 400 ms coalesced, attach/detach symmetric with the
tab). The persona's loop is closed: swatches where colors live,
contrast where elements are, breakpoints at real widths, save → see.

## 2026-08-02: v1.227.0

Currency addendum 2026-08-02 at **v1.227.0**: the Senior Web Designer
persona pass opens ("Look at the software through the eyes of a Senior
Web Designer, and grant their wishes"). The recon drive's verdict in
three minutes: CSS opens with highlighting and outline, but `#336699`
is hex soup — no swatch anywhere (the cluster's css-editor modules
ship but don't decorate our CSL panes). Part 1 grants: inline color
swatches (literals painted AS their color via a HighlightsLayer, the
JsOccurrencesHighlighter idiom; pure CssColors core with
comments-are-prose and identifier-boundary rules) and a WCAG contrast
verdict in the DevTools DOM pane (pure WcagContrast pinned on
reference values; transparent backgrounds honestly refuse). Both
live-proven. Part 2 candidates for the persona: responsive viewport
presets in the Browser, and save-to-reload for served static projects.

## 2026-08-01: v1.226.0

Currency addendum 2026-08-01 at **v1.226.0**: ledger 70 root-caused
and FIXED the same day it was filed. The JFX WebView sends the RFC
7540 §3.2 cleartext-upgrade probe on every plain-HTTP request, and
Angular's esbuild dev server accepts such a connection and never
answers. The method is the transferable part: **capture the exact
bytes, replay them headlessly** — a socket logger recorded the
WebView's real request, curl replayed it, and a UI-only "it just
hangs" became a one-header bisect (hangs with `Upgrade: h2c`, 200 in
5 ms without, static server fine either way). Fixed by setting
`com.sun.webkit.useHTTP2Loader=false` before any WebKit class loads.
`ng serve` now renders in the Browser with the DevTools Angular pane
reading its live tree — the framework bet's dev loop, in-app, end to
end. EIGHT releases on 2026-08-01.

## 2026-08-01: v1.225.0

Currency addendum 2026-08-01 at **v1.225.0**: the day closes with its
own review — v1.222–v1.224 lenses CLEAN (facade wiring now pinned by
RackTrustGateTest; one LOW accepted in writing) — and ledger 69 closed
the day it earned closing: clearForTest now flips WorkspaceTrust into
a scratch-node test mode, so a local `mvn verify` stops deleting the
developer's real trust grants (it bit five times today; the sentinel
regression pins it). Seven releases on 2026-08-01: v1.219 goto +
switcher, v1.220 review, v1.221 docs, v1.222 DevTools pane, v1.223
focused tests + the missed gate, v1.224 the sweep + ledger, v1.225
this close. The Angular roadmap's remaining item is the ng-serve ↔
JFX WebView hang investigation (ledger 70).

## 2026-08-01: v1.224.0

Currency addendum 2026-08-01 at **v1.224.0**: the spawn-site trust
sweep — the v1.223.0 lesson made structural the same day. Every
`CommandExecutor.run` caller is now enumerated in
`SpawnSiteTrustLedgerTest`, a build-failing ledger where each site is
classified GATED / GATED-BY-CALLER / BLESSED-with-reason; an
unclassified new caller fails the build. The sweep found THREE more
ungated sites: Contract Studio's forge build/test (the sharpest —
Foundry's ffi cheatcode makes a repo's tests arbitrary host commands;
fixed via the new `core.spi.TrustGate` facade + rack adapter, closing
the v1.46.0 "TrustGate deliberately not facaded" deferral the moment
it grew a soft-dependency consumer), Project Config's npm add/remove,
and the project-local ALS install. The method lesson: *per-incident
security fixes leak — two dedicated sweeps each fixed every site they
knew about and still missed four; only an enumerated, build-enforced
ledger closes the class.* Live proof: the forge trust prompt fired
naming the correct root through the facade chain, and a grant ran the
real forge build to completion.

## 2026-08-01: v1.223.0

Currency addendum 2026-08-01 at **v1.223.0**: Run Focused Test speaks
Angular (the CLI's own runner, file-focused — Karma's honest ceiling),
and working the surface found a SECURITY hole both prior sweeps
missed: the action spawned project runners (`npx jest`, `cargo test`,
`phpunit`, `mix test`) with no Workspace Trust gate — one context-menu
click on a cloned repo's spec executed its committed code. Gated now,
the debug-action idiom, source-pinned. The live proof then caught its
own second bug: Angular's `src/index.html` is a STATIC-kind manifest,
so the generic manifest walk stopped at `src/` and both mislocated the
trust root AND hid `angular.json` — the branch silently fell back to
jest. Two failure patterns reinforced in one release: *an action that
spawns is untested until its TRUST PROMPT has been seen live* (the
prompt named the wrong directory — that's how the bug announced
itself), and *a fixture that omits a manifest the real layout carries
tests a project that doesn't exist* (src/index.html now in the
fixture).

## 2026-08-01: v1.222.0

Currency addendum 2026-08-01 at **v1.222.0**: the DevTools Angular
pane — the framework bet gets what Vue and Svelte already had. Design
mirrors the Vue pane exactly (page-side walker with caps + Java-side
parser re-imposing them + honest empty states), with one Angular-shaped
insight: `ng-version` is stamped in dev AND prod while `window.ng`
exists only in dev, so "production build, no component tree" is
detectable as its own answer, never confused with "no Angular". The
gauntlet ran all three states against a real Angular 18.2 app in the
assembled cluster (dev tree + state + highlight; prod message; HN
no-Angular) and caught two things worth keeping: `__ngContext__` must
be filtered from the state bag (framework plumbing reads as a leak),
and **ledger 70** — `ng serve`'s esbuild dev server hangs the JFX
WebView (load never commits; the same bundle served statically is
fine). Method notes: the dev cluster can borrow the installed app's
FX-bundled jre via `--jdkhome` for Browser work, and the jar-swap +
wiped-cachedir loop is now a fully reliable fast iteration path.

## 2026-08-01: v1.220.0

Currency addendum 2026-08-01 at **v1.220.0**: the same-day arc review
(v1.217–v1.219), one find: the v1.219.0 switcher actions did their
file reads — component source plus a sibling-directory scan — in
`actionPerformed`, i.e. on the EDT, the v1.108.0 disk-on-EDT class in
day-old code; resolution moved to a named RP, source-gated. The
review's clean sweep is itself evidence the arc's laws held:
`LspLanguageIds` needed no fifth exception because the product's mime
vocabulary was already VS-Code-aligned, and `refusesCommand` survived
extraction intact. The review streak stands: every same-day arc review
since v1.135.0 has found at least one real defect the arc's own tests
missed, and it is almost always a HOUSE LAW violated in fresh code —
the laws are learned per-surface, not per-author.

## 2026-08-01: v1.219.0

Currency addendum 2026-08-01 at **v1.219.0**: the senior-Angular
persona pass ("grant their wishes"), granting the two navigation
gestures the arc had earned but not yet delivered. **⌘B Go to
Declaration in templates** required two cooperating pieces, both
proven necessary live: a mime-registered `HyperlinkProviderExt`
enabler (identifier-span answers, click delegated to the platform LSP
client's own provider, which owns the server connection) and an
`ng-goto-declaration` editor-kit action bound through mime-scoped
keybindings — because on CSL panes the platform's global
goto-declaration never consults the hyperlink-provider chain for the
mime, and a SAME-NAME mime action loses to the root registration. The
recipe worth keeping: *non-colliding action name + mime keybinding for
the chord; enabler feeds the hyperlink/hover chain; the action owns
the gesture.* **Component ↔ template switching** shipped as two popup
actions over a pure `NgSwitch` core (templateUrl-wins resolution,
sibling convention backstop, spec-excluded owner scan, honest
status-line misses). The session's method lesson, earned the expensive
way: **a stale platform cachedir masks NEW layer registrations from
hot-swapped module jars** — code edits to already-registered classes
take, so a correct new registration reads exactly like a wrong one;
wipe the cachedir before concluding anything about registration
shapes. Several hours of this session's recon were spent disproving
conclusions that were cache artifacts.

## 2026-08-01: v1.218.0

Currency addendum 2026-08-01 at **v1.218.0**: the consumer-2 proof —
"does ngserver actually attach and answer on the new mime?" — found
the Angular Language Service silently dead twice over. (1) The
platform LSP client sends the RAW MIME as didOpen's languageId unless
a LanguageIdResolver rides the server description's Lookup; servers
key on the VS Code identifier vocabulary, so ngserver never treated
our documents as templates. New `LspLanguageIds` at the `launch()`
choke point maps every mime (generic subtype rule + a four-entry
exception table) for all ~55 registered servers. (2) `launch()`'s
missing-tool guard tested `new File(pathDir, name)` with an ABSOLUTE
path as name — never resolves — so every absolute command was refused
quietly: **the v1.216.0 project-local `.bin/ngserver` fix could never
launch the server it correctly found**. That is the payload-vs-gate
failure pattern's third strike in three releases, now with its
sharpest formulation: *a fix verified by unit-testing the resolution
function is unverified until the resolved value survives every
downstream gate — live.* The proof that closed the release: ngserver
spawned from the project's own .bin in the shipped app, and a typo'd
`user.logedIn` drew the Angular compiler's own "Did you mean
'loggedIn'?" squiggle against the component class's type — cleared on
revert.

## 2026-08-01: v1.217.0

Currency addendum 2026-08-01 at **v1.217.0**: Angular template
awareness — `.component.html` resolves to its own text/x-ng-template
mime (a declarative MIME resolver at position 250; the live rounds
proved a @ServiceProvider resolver NEVER beats a declarative claim,
and the decompiled matcher AND-composes ext + name-substring), the
Angular team's five grammars vendored sha256-pinned with FOUR
registered as TextMate injections into text.html.basic (the first
injection use in the codebase; expression.ng stays include-only
because injecting it tokenized `<h1>` as a TS operator), @-block and
*-directive completion gated on angular.json, and the whole vertical
click-verified live. The release's real discovery is a NEW failure
pattern: **a TextMate grammar alone does not make a mime** — with no
DataObject loader and no EditorKit the editor opens the file with the
plain kit and every MimeLookup feature (coloring, completion,
actions) is dead at once, silently. Making the mime a CSL language is
what brings the loader + kit; applying the same fix to
text/x-http-request revealed **.http files had never highlighted
since v1.166.0** ("grammar-only by design" shipped without a live
coloring proof — the affordance-never-exercised pattern again, fifty
releases deep). Second lesson: a CSL kit's own toggle-comment SHADOWS
same-named Actions-folder registrations — configure CSL's
CommentHandler instead of fighting the shadow.

## 2026-08-01: v1.216.0

Currency pass 2026-08-01 at **v1.216.0**: the persona-lens arc
(v1.210–v1.215) and its review. Three persona lenses in a row found
bugs ~200 releases of senior review had not — a junior hit a shipping
TextMate grammar that crashed on their FIRST project (v1.210.0); a
mid-level dev found the IDE's own Run button passing an EMPTY LAMBDA
for output, silently disabling the whole serving chain (v1.212.0); an
information architect measured 24 of 49 ordinary search terms
returning NOTHING (v1.215.0: one term-based matcher across all eight
search surfaces + a controlled device vocabulary, 0 of 49 after).
Between them: Browser+IRC default-open for discovery (v1.211.0,
build-on-first-show so boot stays free), eslint as a second LSP on the
TS/JS mimes (v1.213.0 — the platform's lookupAll lets servers share a
mime, decompiled not assumed), and the Angular Language Service
(v1.214.0, David's positioning call: stop investing in React, be
excellent at Angular; ngserver needs mandatory probe locations and
TypeScript 5 — TS 7 dropped tsserverlibrary.js). **The arc review
(v1.216.0) found the persona sprints' own fixes had the arc's two
worst bugs**: the two new LSP providers honored the trust law for the
server binary while executing the workspace's own code as the payload
(ngserver require()s the repo's node_modules; eslint flat configs are
plain JS the server evaluates) — both now trust-gated; and the ⌘P
rebind was dead EVERYWHERE, killed three times over (wrong tree,
editor-consumed key, action disabled without an open project) — the
live gauntlet that the review demanded is what surfaced all three,
and the fix is now click-verified in the built app. Also: the Angular
install path was unwalkable (project-local install, global-only
resolve, Install button running npm in $HOME), the serving id
collided across two Runs of one project, the STATIC lane relearned
the v1.37.0 python -u lesson, and short CJK searches regressed by the
v1.215.0 word-boundary rule — all fixed, three mutation-proven,
ledger 63–67 records the deferrals. Failure patterns reinforced: *a
gate that covers the binary but not its payload is not a gate*, and
*an affordance documented but never exercised is untested* (the ⌘P
chord, the User Guide link, the Angular install — all v1.38.1's
lesson recurring).

## 2026-07-31: v1.208.0

Currency pass 2026-07-31 at **v1.208.0**, after the day that took the
IDE from "web studio" to "web studio you can live in": the muscle-memory
and API-Studio tranche (v1.194–v1.198), the **in-app browser** (v1.199.0,
FX-lit platform WebKit, ⌥⌘4), the coverage-and-comments arc David asked
for (v1.202–v1.203: behaviour tests across every module, floors ratcheted,
and docs/engineering/codebase-guide.md — the beginner's walk), a **full
IRC client** (v1.204–v1.205: freenode by default on ⌥⌘3, then SASL,
IRCv3 caps, tab completion, highlights, logging, /list, WHOIS, ignore, a
network editor; Escape is dead in a docked TopComponent so clearing is
Ctrl+U), **Browser DevTools** (v1.206.0 — JavaFX WebView has no inspector
and no remote-debug protocol, so we own the engine: Console/DOM/Network/
Storage/Vue panes over executeScript plus an injected bridge; a Vue
production build exposes no component tree and the pane says so),
**Svelte as a full vertical** (v1.207.0, plus the DevTools Svelte pane
that maps live DOM back to .svelte source via __svelte_meta — Svelte
compiles components away, so source mapping is the honest ceiling), the
**Apache-2.0 relicense** (v1.207.0, David's decision: the app now shares
the NetBeans Platform's license; permissive-to-permissive, deliberate,
NOT legally required — don't cargo-cult it as forced), the release-CDN
hardening (v1.207.1), and **the arc review** (v1.208.0) that found two
security bugs and one file-corruption bug in four-day-old code. All four
v1.208.0 fixes were then click-verified in the shipped app, two of them
behaviourally (an empty beacon log proving no fetch; a ticker that stops
when the tab closes). Standing counts at v1.208.0: 53 devices, 80
grammars, 88 learning spaces, six studios (Block, API, DB, Contract,
Infra + the Browser), 58 recognized manifests, Apache-2.0.

## 2026-07-27: v1.189.0

Currency pass 2026-07-27 (the night shift, v1.185–v1.189, five
releases): the same-day review law paid twice more, both times on
code written hours earlier by the same hands. v1.185.0 found the
Image Kit's disk scan running ON THE EDT in actionPerformed — the
v1.33.1/v1.115.0 class regrown in day-old code, which is exactly why
the review lens list must always include "who walks the disk, on
whose thread?" for any new action; the fix is source-gated by a test
that fails on the shipped shape by construction. v1.189.0 found the
fresh InsomniaCodec's environment merge claiming base-favoring in a
comment while the code favored resources[] order — proven
failing-first with a sub-env-first fixture; the method gained *a
comment that claims an ordering property is a test that hasn't been
written yet*. Between the reviews: Postman environment import
(v1.186.0) turned the v1.177.0 refusal into the feature with the
refusal message now pointing at the menu item — a refusal is a
promise to either keep saying why or ship the feature — and
secret-typed values never enter the committable .nmoxapi.json;
Insomnia v4 import (v1.188.0) made the migration family
curl/.http/OpenAPI/Postman-collections/Postman-environments/Insomnia/
HAR in, .http out; and the night gauntlet (v1.187.0) byte-proved both
new surfaces in the INSTALLED app, recording the brew-races-
homebrew-job trap (verify the cask VERSION, not the upgrade's exit
status, before gauntleting a just-shipped feature). The one honest
refusal left in the import family is OpenAPI YAML. It is
the current-reality companion to [tech-debt.md](tech-debt.md) (the itemized
ledger): where the project stands, what's genuinely not done, what's worth
doing next, and the working method that got it here. Unlike most of
docs/engineering/, this file is NOT historical — keep it true or delete it.*

## 2026-07-26: v1.184.0

Currency pass 2026-07-26 evening (the day shift, v1.176–v1.184, nine
releases): the migration story completed — API Studio now reads
Postman Collections v2.x (v1.177.0) and browser HAR captures
(v1.178.0) and writes .http files back out (v1.179.0), making the
import family curl/.http/OpenAPI/Postman/HAR in, .http out. The
secrets law was applied at every new border and then TIGHTENED by the
same-day review (v1.181.0): a HAR is a RECORDING, so a captured
non-Bearer/Basic Authorization now follows the Cookie rule
(drop-and-count) while the curl import deliberately keeps what the
user typed — the distinction is written at both code sites. The
review's second find was proven failing-first on shipped code: a body
line starting with ### split the .http round trip into two requests;
the fix is the auth idiom, omit-and-say, because the dialect has no
escape. The whole surface was then gauntleted live in the INSTALLED
app with a byte-level secret scan (v1.182.0, zero finds, three
planted secrets absent from both the exported file and
.nmoxapi.json). David's image-optimization feature shipped as the
Image Kit (v1.183.0): pure-Java JPEG press + downscale with the
user's own cwebp for WebP siblings, the kit laws applied to pixels
(never-clobber, under-10%-savings discarded as already-tight),
live-proven 17.8 MB → 347 KB before ship. Debt paid alongside: all
ten JaCoCo floors ratcheted to measured-minus-margin (v1.180.0), the
CHANGELOG link block regenerated for all 217 versions after
dead-ending at v1.129.0 (v1.176.0 — found because a docs pass LOOKED),
and two new tutorials (Explain-anything, Migrating-from-Postman,
Image Kit makes three) joined the index. Process laws added to the
pipeline memory: the ship-script deriver must replace the WHOLE
multi-line pr-create command and `bash -n` the result before launch
(bit once, then the check caught the second attempt), and a
Maven-Central 403 on a release lane is a rerun---failed flake, not a
code problem.

## 2026-07-26: v1.175.0

Currency pass 2026-07-26 (the AI-surface arc, v1.169–v1.175): the
import trio closed with OpenAPI 3 JSON (v1.170.0, one request per
operation, `{petId}`→`{{petId}}`, honest YAML/Swagger-2 refusals) and
the update-center gauntlet re-passed across nine releases of drift
(v1.160→v1.169 in-app). Then ORACLE grew its fourth and fifth faces on
a NEW frozen seam: `core.spi.OracleAsk` carries a text-only
`Disclosure` — no request/response/result types can cross it, so the
rack can never widen what a studio chose to send — and each disclosure
KIND earns its own one-time consent. v1.171.0 wired API Studio
responses through it (query values masked, credential headers
dropped-and-counted); v1.174.0 wired DB Studio failed statements
(literals deliberately NOT masked — the error is usually about a
literal — and the consent line says so). Both live-proven against the
real API in the shipped app. The arc's reviews caught the same bug
class TWICE in fresh code — *a stale artifact that was cosmetic for
years becomes a disclosure path the moment an Explain button is
attached to it* (v1.172.0: API Studio kept the previous project's
response armed across a re-aim; v1.175.0: DB Studio kept its error
tabs) — now a standing law: A RESULT BELONGS TO THE WORKSPACE THAT
PRODUCED IT, and the review lens that finds it is "does consumer N
survive the hazard consumer N-1 failed?". Two more process laws paid
for in blood: *tests that touch real-userRoot prefs own a private
`test.*` namespace, clean in @AfterEach, and assert UNCHANGED on keys
they don't own* (bit three times before v1.173.0 pinned it), and
*`mvn verify -pl module` cannot see cross-module @ServiceProvider
registrations — a soft-dependency claim is only proven by the full
reactor plus a grep of the pom* (v1.174.0 shipped a test whose premise
was wrong under exactly that blindness). Standing counts as of
v1.175.0: 53 devices, 78 grammars, 88 learning spaces, five studios,
eleven kit chains, 58 recognized manifests, and ORACLE reachable from
the rack, the editor, API Studio, and DB Studio.

## 2026-07-13: v1.62.0, from the old plan's method section

The overnight run also re-proved the gate's worth twice in one night: the
WAYPOINT ghost-steering race (an in-flight apply() after removeDevice —
fix idiom: disposed-flag first, cleanup last, guard the continuation) and
the CI export's backslash working-directory were both caught by lanes this
machine cannot reproduce, each then pinned deterministically.

Two pipeline laws earned overnight (2026-07-13): **anchor every CI wait
to the SHA or tag, never "latest run"** — the v1.60.0 tag was cut against
the previous merge's green because the new run didn't exist yet (the real
run failed on a test flake minutes later), and the release-workflow wait
hit the same trap the same night; and **the EDT-drain law applies at
writing time** — any test that calls an async-reload then dials/asserts
drains the EDT in between, even when green everywhere you ran it.

**Failure patterns to grep for in new code** — every bug class that actually
shipped, once: constructor-attached listeners on TopComponents (remove-half
without the re-add half); read-to-EOF before a timed waitFor; a corrupt file
loading as empty then autosaving emptiness over the original;
`invokeLater(this::self)` while a component is 0×0; full-refresh listeners
fanning out per event across default-open tabs; filesystem walks of `$HOME` on
any thread the user waits on (macOS TCC); unverified `pkill`; a keyboard
shortcut registered but never pressed (`Shortcuts/`-folder chords lose silently
to the Keymaps profile); a UI affordance documented but never exercised (the
empty Breakpoints window); a test that spawns a process into its `@TempDir`
must confirm the process dead — or point its cwd elsewhere — before cleanup
(Windows file locking); **undo capture left ON across a bulk load** — a
preset/patch replace kept the pre-load removals on the stack, so ⌘Z peeled the
just-loaded patch apart (v1.50.0, ledger 19; clear the history at the single
`fromJson` choke point every load routes through).

**Failure patterns learned overnight (v1.44–v1.50) — new, and load-bearing:**

- **Gate the merge on literal "pass" lines, not on the poll loop ending.** A
  `for … done; gh pr merge` chain merges on RED when the loop merely *stops
  polling*. This bit for real: **v1.45.0 was merged with the ubuntu lane
  failed**, because the pipeline treated "the poll loop ended" as "the checks
  passed." Between poll and merge, assert each check line contains "pass",
  `|| exit` otherwise. The release itself was saved by the *second* gate — the
  tag stays behind its own main-green check — but the merge should never have
  landed. Now in the `gated-ship-pipeline` memory.
- **Per-OS surefire filesystem order can poison class-init.** A test-scope API
  without its impl (`projectapi` without `projectapi-nb`) fails `<clinit>` once,
  and then every later `DataObject.getNodeDelegate` in that JVM dies of
  NoClassDefFoundError — whichever OS's directory-listing order hits the poison
  test first. Reproduce with `-Dsurefire.runOrder=reversealphabetical` before
  believing a "passes on my machine" green.
- **Mutation testing can `git checkout` and wipe uncommitted work.** Hit
  **twice** overnight: a mutation harness that resets the tree between runs
  silently discards anything not committed. Commit (or `git stash`) before any
  mutation run, and never launch one over an open unrelated edit.

## 2026-07-12: v1.50.0

*Rewritten 2026-07-12, at v1.50.0, as a fresh senior-eyes capstone by the
assistant that built v1.8→v1.50 with David; currency pass the same day at
v1.56.0 after the roadmap sprint shipped six more releases (update center,
ORACLE, community Learning Spaces, the SPI pre-work, the Device SPI, the
third senior review); currency pass 2026-07-13 at v1.62.0 after the
overnight web-toolchain run (v1.59–v1.62: the Gleam vertical, package-manager
truth, Biome lanes, the journey polish, ledger 45); extended the same night
at v1.63.2 (the workspaces vertical, the dynamic-knob restore fix, the
review pass over the overnight surface); currency pass 2026-07-19 at
v1.95.1 after the two day-run marathons (v1.86–v1.95: SPECTER and the
closed E2E loop, the console-jack and serving-gate truth work, ORACLE's
cable path built AND live-proven against the real API, the modern
lightweights, click-to-click patching). The prior capstone was written
at v1.36.0; seven releases (v1.44.0→v1.50.0) ran overnight and drained the
high-value debt queue, so this is a from-scratch pass, not a patch. Currency pass 2026-07-23 at
v1.126.0 after the security-and-robustness arc (v1.96–v1.124: a dedicated
review for EVERY module, the editor/tools RCE gates, keychain-only secrets
in the last holdout, bounded reads on every HTTP/process/file path, the
whole deferred ledger worked to empty) plus forge v2 (13/13 tutorials
illustrated) and the same-day review of that surface. Currency pass 2026-07-24 at
v1.144.0 after the Web3-kit day: the arc that began at v1.130.0 closed
and then kept going — the Contract Kit wizard (v1.139.0, nine chains by
v1.143.0 including Bitcoin-as-spending-conditions and Clarity on
Stacks, every template live-proven against its real toolchain BEFORE
ship), Move speaking both dialects (v1.142.0, the AptosFramework sniff
steering all five lanes), a debt-only sprint (v1.141.0: the kit
write-law extracted to one KitFiles home + the NEW KitCatalogParityTest
that fails the build when kit and learning-catalog crate pins drift —
the pin-rot lesson made structural), and the arc's own review
(v1.144.0: two same-day finds, both fixed). Extended the same
night at v1.151.0 after the AI arc and the Cardano close: **the AI
surface reached the editor** (v1.146–v1.150: Ask ORACLE on any
selection, multi-turn conversations for both the code and failure
flows, the consent-scoping and prompt-parity laws, the arc's own
review, Fast/Deep model choice — the editor face click-verified LIVE
in the shipped app), and the Contract Kit closed its tenth AND eleventh chains
(v1.151.0 Cardano/Aiken, refusal paths as declared tests; v1.153.0
TON via Tact — FunC honestly out on the GPL+archived grammar, the
refusal a bounced transaction asserted as such). Currency pass 2026-07-25 at v1.162.0
after the docs-and-detection day: the demo tranche (v1.156–v1.159:
README hero, docs/tour.html, the smart-contracts beginner's guide,
docs/tour.md rendering natively on GitHub), the About-screen logo
(v1.160.0, branded about.png the platform prefers via
Splash.loadContent(true)), and the kind-lattice close (v1.161.0:
aiken.toml/Clarinet.toml/tact.config.json as ProjectKinds — 58
recognized manifests, every lane wired, the CLARITY-outranks-NODE
precedence inversion mutation-proven; its same-day review, v1.162.0,
caught the one starved consumer — PreflightPlan fell to the empty
default for CLARITY-primary repos, losing the npm ship checks the
same repo had as NODE — the "precedence flip starves NODE-keyed
consumers" failure pattern). Standing counts then at
v1.162.0: 53 devices, 77 grammars, 88 learning spaces, five studios,
eleven kit chains, 58 recognized manifests — the three contract
languages the kit scaffolds (.clar/.ak/.tact) are editor citizens AND
their repos open as projects with real lanes. Currency pass 2026-07-26 (the overnight API-surface arc, v1.164–v1.168):
the same-day review law paid four more times. v1.164.0 held the new
preflight plans against their own oldest law (plansOnlyWhatExists) and
conditioned five file-assuming checks; v1.165.0 gave API Studio curl
both ways (Import curl… with the Authorization-header lift into the
keychain-backed Auth field — the secrets law applied at import time —
and Copy curl emitting the exact command Send would run); v1.166.0 made
.http/.rest files citizens (the REST Client dialect imports
near-losslessly because its {{variables}} ARE API Studio's syntax; the
vscode-restclient grammar vendored MIT as the 78th); v1.167.0 was the
live in-app gauntlet of that whole surface — every law check passed on
screen (masked keychain Bearer, no plaintext header row, byte-exact
clipboard) and its two finds (method-duped names, toolbar overflow
hiding Delete) shipped fixed the same night; v1.168.0's night-arc
review caught the XML-body refusal (startsWith("<") is not a file
reference — "< path" is) and moved the .http read off the EDT per the
v1.108.0 law. Standing counts as of v1.168.0: 53 devices, 78 grammars,
88 learning spaces, five studios, eleven kit chains, 58 recognized
manifests. Process lessons of the night, recorded in the pipeline
memory: the tree-frozen law includes the CHECKED-OUT BRANCH (a
mid-pipeline `git checkout -b` killed one ship at gh pr create), and
the pipeline's own step-1 verify caught two more real bugs before
anything left the machine (CRATE null starving CI export; a
months-latent test reading the developer's real ~/NMOX).
