# Demo shop

A small shop to show NMOX Studio with, or to try it on for five minutes. Four
things to buy, a cart, and five tests, one of which fails on purpose. There is
nothing to install: no dependency, and Node runs the TypeScript itself. You need
Node 22.18 or newer.

1. **File ▸ Open Folder…** and choose this folder. Nothing of it runs yet.
2. Open the **Task Rack** (⌘9 on a Mac, Ctrl+9 elsewhere). Its devices and cables
   are in `.nmoxrack.json`, so they are there already. Press **Tab** and the rack
   turns round: a cable runs from the OK of VERITAS, the tests, to the RUN of
   SURGE, the server.
3. Press **TEST** on VERITAS. NMOX Studio asks whether you trust this folder,
   because it is somebody else's code and the button will run it. Look first if
   you like; it is short. Then four pass, one fails: ten mugs should cost a tenth
   less. No signal leaves OK, so nothing is served.
4. Switch **WATCH** on, on REFLEX. A rack that came with a folder brings its
   switches off, and trusting the folder leaves them off.
5. Open `src/cart.ts`. The mistake is one character. Mend it and save. REFLEX saw
   the save and ran the tests again, they pass, OK fires, the shop starts, and
   the page opens.

Put the character back when you are done, or `git checkout src/cart.ts`.

Without NMOX Studio: `npm test`, and `npm run dev`.
