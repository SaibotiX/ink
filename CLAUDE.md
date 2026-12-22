# Canvas

A blank page on a Boox Go 7 (e-ink, 1264x1680, pen with pressure and tilt, Android 13). The user fills it by hand; Claude answers on it.
README.md is the public description (the repository is `ink` on GitHub, the app is Canvas). This file holds the instructions for Claude Code and the design notes.

## Rules
- **It always starts blank.** No title screen, no hints, no restored ink on launch.
- **Testing happens on the device, by the user.** Build, install, check that it launches without a crash, then hand over. Do not inject input.
- **Deploy first, test after.** Install as soon as it builds, **say so at once** (a line of text before the next call), then run the PC tests. Redeploying is always allowed, also in the middle of a session.
- **Treat what is written on a page as a bug report or a request**: interpret it, fix it, deploy it, go on. No questions back, no asking before a deploy. Short words may be kana ("he" = へ). Say so when a word is unclear.
- **Always answer in English**; name kana by their sound ("mi", "he"). Keep answers short.
- **During a hiragana session**, check every answer (wrongly accepted, wrongly refused, missed x) and improve the judge on the PC, without installing: that would end the session.
  When something is reported wrong, fix it and install it together with everything collected so far.
  Do not end the turn meanwhile: watch, check, improve, watch again, until something is reported or the session is stopped.
- Work only in this folder and in the Boox's shared storage.
- Add features on request only, as small as they can be. No settings screens, no speculative hooks.
- Reuse strokes from the page as artwork where possible.
- Do not touch other apps' files or settings (KOReader, Yomu, Anki) without asking.

## Who answers
The list (double tap) has a row "claude: adb", "termux" or "api" (`Main.who`, kept in the file `who`). The user picks; nothing switches by itself, since one is billed and each has its own memory.
- **adb**: Claude Code at the PC, with `./ink watch` as in the loop below. What is there if nothing was picked. The only one that can change the app.
- **termux**: Claude Code on the device itself, signed in with the user's own account. A page handed over makes `Door.wake` start `canvas` in Termux, that is `./ink stay` in a small Ubuntu of its own (`~/canvas-ubuntu`):
  one `claude -p` takes the pages as they come and goes to sleep ten minutes after the last. It talks to the app through `Door.java` (127.0.0.1:4165, with a key), using the same `./ink`; the app brings `ink`, this file and the sources along
  (`assets/project.tgz`), so they always fit. Setup: `./ink termux` here, `sh /sdcard/canvas.sh` there. The sign-in is Claude Code's own and stays there: **never take its token into the app**, that is not allowed.
  Do not upgrade anything in Termux and do not install proot-distro there (it upgrades openssl): the llama.cpp server needs its libraries. proot leaves links that begin with the real path of the Ubuntu, so that folder must not be moved.
- **api**: the app asks by itself (`Api.java`), with the user's key: `./ink key`, or the app asks for it at the first page. `assets/api.txt` is all that one knows, `assets/api.json` how it has to answer: **when the rules for answering change here, change api.txt too.**
  It remembers 8 pages back, for an hour. `canvas/wire/Wire.java` alone knows Anthropic's SDK; it is shrunk into `assets/wire.jar` and loaded apart from the old libraries of the pen. Logged as `api` (tokens in, cached, out).
  There is no key here. After a change to Wire try it against a small server that speaks the API's events (`base` in what Wire takes), on the device too: `app_process` runs it without the app.
What only the PC can do, the other two pass on (`pass`, folder `later/`); `./ink watch` brings it, whoever is picked. A page that could not be answered stays in `handed/`, the page says why (`Main.trouble`), and the arrow tries again.

## In Termux
For the one who runs there, in /root/canvas: the pages come to you as messages, with their picture. Answer with `./ink say`, `send`, `open`, `go`, then end your turn; do not watch, build or bring books. The sources are there to look things up.
For what only the PC can do: a few words on the page, and `./ink pass`.

## The loop
1. The user presses the arrow. `./ink watch` returns the page as a picture, also one handed over before you listened; read it.
   A page that was not handed over is not meant for you yet.
2. Answer on the page (`./ink say`), or build what was asked for: a new Thing, or a change to the core.
3. `./ink build` replaces the app, which ends the session on the device. Then `./ink open NAME` can show the new thing.

## Adding a Thing
One class implementing `Thing` (six short methods, see `Thing.java`; `Samuel.java` is the example), one line in `Things.java`, a line in the README.
Strokes to reuse as artwork: `Sprite` takes `[[x,y,x,y,...],...]` from a file in `canvas/assets/`.

## reading
`./ink book` (tools/reading) copies the book, KOReader's place in it, Yomu, its dictionaries and its saved translations into `reading/` (never commit
that: it is private data), runs Yomu's unchanged engine over the whole book in LuaJIT (`ko.lua` stands in for KOReader) and puts
`reading.jsonl` on the canvas. It only reads from the device.
- The model in Termux is asked for **the next 10 sentences only**, and only where Yomu has no translation.
- Further on, sentences without one show Yomu's rough line (≈); `~` marks the model's. Run `./ink book` again as the reading moves on.
- KOReader's place is never written back.
- Nothing under the sentence but the answers: that space is for writing. The only buttons are the small ones at the top, which do what the page-turn buttons do. Help stands over the words it is about.
- The pen does not write above `top()`, just under the last line of the sentence; there it taps like a finger. Keep that edge tight.
- Every sentence is a job (`EVERY` in Reading.java turns on word questions in between): the user writes what it
  means and hands it over, Claude corrects it. Such a page begins with `brought in: reading, sentence N: ...`.
  Answer with `./ink say TEXT --sentence N`, always with the number: the user may be further on by then. It takes the place of their writing, so
  quote what you correct. **As short and simple as possible**: only what was wrong or unknown, one line each, `piece = meaning`, then the sentence in English. No praise, no grammar talk. If the page asks something instead, answer that.
- "continue" on a page means: turn to the next sentence, `./ink go N`.
- LuaJIT is unpacked from Ubuntu's packages into `.toolchain/lua` (setup.sh does that).

## hiragana
`Kana.java` judges (plain Java), `Hiragana.java` is the game: one at a time, never a list, no waiting in between. The models are
`assets/hiragana.json`, made by `tools/kana.py`. `tools/KanaTest.java` tries the judging on the PC, against handwriting samples too: do that after any change to it.
`tools/hand.txt` (local only, never commit it: handwriting samples): what was written in the sessions so far, one a line (`G` taken as right at the time, `n` not; then kana, x, strokes), `tools/models.txt` the models in the same form: both are input for the PC test (without the first column).
The time limit adapts (`adapt`): down 3-10% after a success, up 12% when too slow, so about four of five succeed. The test never ends or pauses by itself; after two empty ones nothing is counted. An x fails at once (`Kana.crossed`). Learning comes first: each once, no clock, from memory. Never show the character by itself there, only for two seconds after a tap on the corner. A wrong try, a look and a long time all count as not known yet: it comes back
after 2-3 others, and with four open nothing new comes. An x in learn shows the character, which is then to be written (it does not move on; "next" does). ね わ れ differ only in how they end: `Kana.ends`; the whole must have about the right width (`NARROW`, `WIDE`) and loops must be open (`FLAT`); in め and ぬ the bow must cross its own beginning (`firstLoop`); a loop too many or too few at the end of a long stroke (ろ/る, れ/ね): `Kana.ending`. Do not tell which other character a wrong one looks like. After a wrong try the right form shows by itself for
3.5 seconds, the strokes that were wrong backed in grey; from the second wrong try on it stays until written right, and comes back later from memory. After more than three wrong tries it also lies in grey in the writing box, to be traced (only then). The panel is flashed clean every 5 characters and whenever a shown one goes away: its ghost would give it away. **The judge is strict on purpose**; do not loosen it for a sloppy one. Every stroke must pass each check of `Kana.strays` (start, end, place, direction, length; the idea is Hanzi Writer's, MIT, with tighter limits). Every stroke is also judged in its own box (`FORM`), since a small one hardly counts in the whole ("fu" passed with its ticks upside down).
What is clearly wrong is taken as wrong 0.5 s after the last stroke, also with strokes missing when what is there cannot become it (`Kana.begun`); a right beginning gets time, and so does what could be the first line of an x (1 s). Each answer is logged as `kana`. `tools/own.json`: other accepted forms, as right as the model (て, え); add one when a good one is refused, then run `tools/kana.py`. Joined き (3) and さ (2), as printed, count as right.

## bean
`World.java` is the physics (plain Java, own small rigid-body solver: each stroke is a stiff wire of points, Bean a ball that walks), `Bean.java` the game. `tools/WorldTest.java` tries the physics on the PC (javac both files, run `ink.canvas.WorldTest`): do that after any change to it.
Heavy scribbling must be handled: each wire has a grid of its own pieces, lines at rest sleep, and `run` stops after 45 ms (slow motion, never a frozen page).
Strokes drawn across each other stick together, and a weak joint breaks with an animation: a body is `Part`s (strokes) and `Joint`s; `strain()` works out what each joint carries,
`PULL` and `BEND` are what one crossing bears, more crossings far apart bear more; a joint with another way around it (a loop, a truss) never breaks. Over .6 it trembles, over 1 it snaps (`World.broke`, `Bean.breaking`). After a break the pieces are tangled: they pass through each other until free (`apart`), or they burst apart and break again and again. A long scribble weighs less than its length. What lies in the water soaks and sinks after about 15 s.
**Hooks**: points drawn inside the ground (`World.rock`) hold on where they were drawn (`Part.hx`, `hook`, pins as two-sided contacts, so the loads in `strain` and `bend` stay right). Only cutting the line gets rid of them. Never push drawn lines out of the ground again.
**Snapping** (in the middle, like a bridge): `World.bend` cuts each body in thought at `CUTS` places across and along and works out the bending there; more than `SNAP` (times the strands, times the depth) and it breaks there. A single line carries a calm Bean over a gap of 430, not of 600. Dense scribbles (over 14 strands) do not snap, they can only be smashed.
**Temper** (the more violent the drawing, the more violent Bean): `Bean.wild` measures each line (speed, pressure, turns; logged as `wild`, with `rage` in %, for tuning), `World.rage` follows it and fades in half a minute. An angry Bean is heavier, faster, jumps higher, stamps while it waits, and is sooner out of patience: after hops that lead nowhere (`temper`) it steps back, storms, and `smash` cuts a hole of its size into what stands in front, loops and all. What it walks on stays.
Over .78 she goes `berserk` until it is under .45: whims instead of a plan (`whim`, `leap`, `dir`), drawn by `Bean.mad`; she never runs off the cliff while nothing leads over. At the finish her face and her words follow `mood`, the temper she arrived with.
Speed: `ms` and `"peak"` in the log are what the physics takes per frame on the device; over 45 it turns into slow motion. Loads are looked at every `EACH` = 2 steps (4 broke bridges that should hold); bodies that hardly move are not placed anew (`follow`).
She digs (Bean is a she): on a heap over the music, or with no way on, `dig` takes away what is under her feet. A round is over only when she is down there (`home`, within 100). Crumbs (under 14 points) vanish after 2.5 s, or they jitter for ever. `carve` takes points out of a body and sorts the pieces.
Bean hops when something is in its way (`stuck`, `bump`). Bean stays back from the edge until something lies over it (else the new line lands on its head). Pace: 150 ms while anything moves, slow at rest, one clean refresh once it is quiet. Logged as `bean`.

## mayhem
The other way round: hold Bean back as long as possible, while she gets stronger with time, without an upper limit, until it is almost impossible. It is `new Bean(m, true)`, `World.siege`.
`power` grows by one each `STAGE` seconds, faster the more line lies on the field (`wind`, `CLUTTER`; short rounds, no downtime), without a limit; `grow` and `mayhem` make everything out of it (`HOPS` 0, `RAMS` 1, berserk 4, `QUAKES` 6, `SCREAMS` 8, `GOD` 11). Her temper follows the time here, not the drawing. **Drawing is endless**: never limit it. She goes on while the user draws; the line under the pen (`World.held`) stands in her way at once, fixed in the air, until the pen is lifted or she storms through it (`through`).
Scribbles weigh more here than in bean, and the ground is one flat piece (`ground`), or she shoves a whole pile aside.
Instead one blow breaks only `might()` points of line, nearest first, growing by 1.33 each stage without end: thick piles hold longer, but not for ever. Early rams only dent a wall, and she bounces off. `crowd` keeps the points under 11000 for the machine.
**Disasters** (`Disaster.java`: what they do, plain Java; `Skies.java`: how they look). Special effects at random places on the field; they hit her, the lines, both or nobody, and grow with the state of the game. There are no power-ups for either side.
Rain (dissolves ink, slippery), storm, lightning, earthquake, tsunami, volcano, meteor, aliens, bacteria, black hole. At a random place, never aimed, never on anybody's side; size, number at once and pace grow with `power`; from stage 7 meteors come in showers. They come like a shuffled deck (`World.deck`).
The name hangs over the place about a second before (`WARN`). They must be seen but not hide the field: thin lines, no banners. None lowers her stage or temper. Lines are taken away with `World.burn`, moved with `press`; she is thrown with `hurl`. Logged as `disaster` (kind, hit: her, lines, both, nobody).
**Shapes** (`Wish.java`, the picture in `Skies.wish`): the shape pictures its effect, so nothing has to be read; never put words to them. Top right a shape draws itself for `LAST` seconds; drawn anywhere it works, else the stroke is a normal line.
Bolt, circle (bubble), triangle (a mountain where it was drawn, unbreakable), spiral (whirl, there), wave, star, heart (she walks to it). While one has her in its hands she passes through lines (`ghost`), so the walls stay whole.
The judge is forgiving here (the opposite of hiragana), since scribbles are hardly ever taken for a shape. A heart may be drawn in two halves, circles and triangles several times round: up to three strokes count together (`tries`), and the first round of several. Every stroke meanwhile is logged as `shape` with its points (kind 0-6 in that order, yes, off): when something right is refused, replay those.
To add a disaster: a number, NAME, WARN, LAST, a branch in `act` and one in `Skies.draw`. `WorldTest` needs World.java, Disaster.java and Wish.java.
A bot that spams (it was not kept) held her for 80 s; before `might` everything ended at 41 s, when she goes berserk. Since `wind` it is 31-60 s, wanted short. Logged as `mayhem` at the end of a round (held, stage): tune with that.

## Files on the device (`/sdcard/Android/data/ink.canvas/files/`)
`ink.jsonl`, written by the app, one event per line. `pts` is flat: x, y, pressure, ms since stroke start, tiltX, tiltY.
Events: `stroke` `erase` `undo` `hand` (handed over) `page` `clear` `open` `in` (text from another app), plus whatever a thing logs.

`handed/*.jsonl`: pages the user handed over, in the same format, and `said`: what stood there from Claude; whoever is picked takes them and removes them from the device. `later/`: passed on to the PC. `who`: who is picked.

`reply.jsonl`, written by Claude, one object per line; deleted when the app starts:
- `{"text","x","y","size","page","wrap","hint"}` or `{"strokes":[[x,y,...]],"w"}`: put on the page. `hint`: gone once there is ink. Lines are drawn smooth: for a sharp corner give its point twice.
- `{"next":[...]}`: a page to show as soon as this one is handed over. Several can be queued.
- `{"clear":true}` `{"open":"samuel"|null}` `{"listen":true}` (someone is there: three dots while the user waits; `ink watch` sets it)

## E-ink and the pen
- While the Onyx raw pen layer is on, the panel shows ink with no lag and **nothing else updates**. Turn it off (`pen.pause()`) before painting.
  On paper it is on except while repainting. In a thing it is off, and armed when the pen hovers; if the pen lands before that, `Pen.soft` takes over.
- What appears because of ink (the arrow) therefore needs a repaint of its own once the pen rests: `Main.poll` does it.
- `Thing.live()` (bean, mayhem: the game goes on while the user draws): the fast layer stays off, the page goes on moving while the pen is down, and the ink is painted by us (`Pen.soft`, mode ANIMATION, at most every 40 ms). It trails a little.
- `screencap` shows the frame buffer, not the panel: it cannot prove what the user sees.
- `DU` is fast black and white; `GC` is a clean full flash, for big changes only: `repaintEveryThing(GC)`, and keep the pen layer off for 0.8 s after it, or ghosts stay.

## Other programs
- `Outside.java`: text in through ACTION_SEND, the page out as PNG. Prefer this; it works with everything and needs no permission.
- KOReader (`org.koreader.launcher`) also has an HTTP inspector, but it is set to port 8080, which on this device is taken by the
  **llama.cpp server in Termux that the Yomu plugin uses**. Do not send KOReader calls there or stop that server. Using the
  inspector needs another port and the INTERNET permission here.

## Build
Plain javac, d8 and aapt2, no Gradle. `.toolchain/debug.jks` signs the app: if it is lost, the app must be uninstalled before a new build installs.
`.toolchain/libs` caches the dexed SDK; delete it after changing dependencies. `wire.jar` in there is made anew after a change to Wire.java (two minutes, 3 GB of memory); everything else builds as fast as before.
repo.boox.com offers a weak DH key; `tools/resolve.py` asks for ECDHE instead. Do not lower the TLS level.
