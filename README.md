# ink

An Android app for [Boox](https://www.boox.com) e-ink tablets with a pen: an empty page that always starts blank. You write or draw on it, hand it to [Claude](https://www.anthropic.com/claude), and Claude answers on the page or turns it into something else. On the device the app is called Canvas.

<p>
<img src="docs/origin/3-the-cow.png" width="32%" alt="Pen drawing of Samuel, a long face with spiky hair">
<img src="docs/origin/4-the-children.png" width="32%" alt="Pen drawing of Kevin, and of Sleepi Joe in bed">
<img src="docs/origin/5-the-fear.png" width="32%" alt="Pen drawing of a test paper">
</p>

These drawings became the game *samuel*; its characters are made of the same pen strokes.

## What it does

- The page takes pen strokes with the tablet's fast ink. Opening the app from the launcher always gives a blank page. The last 20 sessions are kept on the device but never come back by themselves.
- An arrow at the top right hands the page to Claude as a picture. The answer appears on the page, as text or as drawn lines.
- Claude can be reached in three ways, and you pick which:
  - **adb**: [Claude Code](https://code.claude.com) on a PC, connected by cable. The only one that can change the app itself, so a page can ask for a new feature.
  - **termux**: Claude Code on the tablet, inside [Termux](https://github.com/termux/termux-app), signed in with your own account. No PC needed.
  - **api**: the app calls the Claude API directly with your own key.
- Text shared from any app lands on the page, and a page can be sent to any app as a picture.
- The page can become one of these:

| Name | What it is |
| --- | --- |
| **reading** | The Japanese book open in KOReader, sentence by sentence, with room to write. You write what a sentence means and Claude corrects it. Word meanings, furigana and dictionary entries come from the KOReader plugin Yomu. |
| **hiragana** | Handwriting practice: it shows "ka", you write か. It checks shape, number, order and direction of the strokes, strictly. *learn* goes through all 46 from memory; *test* has a time limit that adapts to you, and brings wrong ones back more often. |
| **samuel** | A ghost cow wants to eat Kevin and Sleepi Joe and fears only test papers. Any box you draw becomes one. |
| **bean** | A bean wants to get to the music on the other side of a gap. Every line you draw has weight: it falls, rolls, floats, sticks to others, and snaps under too much load. Draw violently and she gets violent too. |
| **mayhem** | The other way round: hold Bean back as long as you can, while she keeps getting stronger and disasters strike anywhere. Drawing the shape shown at the top right sets off what it pictures. |

Layout:

```text
canvas/src/ink/canvas/   the app, plain Java; each thing is one class and one line in Things.java
canvas/wire/             the only code that uses the Anthropic SDK, built on its own
canvas/assets/           stroke data, and what Claude is told when asked through the API
ink                      command line for the PC (and Termux): read pages, answer, build
build.sh, setup.sh       build without Gradle; everything it needs goes into .toolchain/
tools/                   Termux setup, stroke data builder, PC tests, book import for reading
docs/origin/             the drawings that samuel came from
CLAUDE.md                instructions for Claude Code, and the design notes
```

## Requirements

- A Boox tablet with a pen and Android 10 or newer. Tested on one device only, the Boox Go 7 (1264 x 1680, Android 13); other sizes are untested.
- To build: 64-bit Linux on x86, with Bash, Python 3.10 or later, curl, unzip, zip and `adb`. `setup.sh` also uses `apt-get download` and `dpkg`, so it needs Debian or Ubuntu. The first build takes about 3 GB of memory.
- For `ink watch` and `ink page`: the Python package Pillow.
- For Claude, one of: Claude Code on the PC, Claude Code in Termux (about 800 MB on the tablet), or a Claude API key.
- For *reading*: [KOReader](https://github.com/koreader/koreader) in `/sdcard/koreader` with Yomu and its dictionaries. Yomu is published as [reader-for-japanese](https://github.com/SaibotiX/reader-for-japanese), but this import uses a later version with the modules `context.lua` and `model.lua`, which are not in that repository. **With the published version `ink book` does not work.**

## Install

```sh
git clone https://github.com/SaibotiX/ink.git && cd ink
./setup.sh         # once: JDK, Android build tools, Onyx pen SDK, Anthropic SDK and LuaJIT, into .toolchain/
./ink build        # build and install on the connected tablet
```

Running `setup.sh` means accepting the [Android SDK licence](https://developer.android.com/studio/terms). The app is signed with a key made at the first build, `.toolchain/debug.jks`. Keep it: without it, the app has to be uninstalled before a new build installs.

Then connect one of the three:

- **adb**: start Claude Code in this folder and tell it to watch the page. `CLAUDE.md` tells it the rest.
- **termux**: run `./ink termux`, then in Termux on the tablet `sh /sdcard/canvas.sh`, and sign in when the browser opens. It installs a small Ubuntu in `~/canvas-ubuntu`. To remove it: `rm -rf ~/canvas-ubuntu $PREFIX/bin/canvas`.
- **api**: the app asks for the key at the first page, or run `./ink key`. Usage is billed to that key.

On the page, double tap and tap "claude: ..." until it names the one you want. It starts with `adb`.

## Usage

| On the page | |
| --- | --- |
| pen | draws |
| pen button | erases |
| two-finger tap | undo |
| swipe | next or previous page, or leave a thing |
| double tap | the list: what the page can become, send this page, blank page, which Claude |
| arrow, top right | hands the page to Claude; shows once something is on the page |

If a page does not get through, it is kept, the page says why, and the arrow tries again. What only the PC can do, the other two leave for it.

| On the PC | |
| --- | --- |
| `./ink watch` | get the page that was handed over, or wait for one |
| `./ink say "hello"` | write on the page |
| `./ink open bean` | turn the page into a thing; `blank` for paper |
| `./ink book` | bring the book open in KOReader to *reading*, from its current place |
| `./ink build` | build and install |

`./ink --help` lists the rest. To share text from KOReader: select it, then *Share Text*, then *Canvas*.

The physics and the handwriting check can be tried on the PC. Both print a report to read; they do not pass or fail:

```sh
export PATH=$PWD/.toolchain/jdk/bin:$PATH; S=canvas/src/ink/canvas
javac -d canvas/build/test $S/World.java $S/Disaster.java $S/Wish.java $S/Kana.java tools/WorldTest.java tools/KanaTest.java
java -cp canvas/build/test ink.canvas.WorldTest
java -cp canvas/build/test ink.canvas.KanaTest tools/models.txt tools/models.txt    # second file: handwriting to judge, same format
```

## Configuration

| Setting | Default | Purpose |
| --- | --- | --- |
| `INK_DEVICE` | the one device on USB | adb serial, when several devices are attached |
| `INK_TOOLCHAIN` | `.toolchain` | where `setup.sh` and `build.sh` keep the build tools |
| `ink book --model N` | `10` | how many of the next sentences Yomu's local model translates |
| `MODEL` in `canvas/wire/Wire.java` | `claude-opus-5-6` | Claude model for **api** |
| `canvas/assets/api.txt` | - | what Claude is told for **api**; adapt it as needed |

Privacy: with **api** and **termux**, the app sends only the pages you hand over. With **adb** the app sends nothing itself, but Claude Code does send what it reads. The API key is stored in the app's private folder. The app is built as debuggable, so anyone with adb access to the tablet can read the key.

## Third-party

Nothing here is included in the repository except the stroke data from KanjiVG. `setup.sh` downloads the SDKs together with their own dependencies, and the APK you build contains them.

| Name | Link | License |
| --- | --- | --- |
| Android SDK build tools and platform | https://developer.android.com/studio/terms | Proprietary (Android SDK License Agreement) |
| Anthropic Java SDK | https://github.com/anthropics/anthropic-sdk-java | Apache-2.0 |
| Claude, Claude Code | https://www.anthropic.com/claude | Proprietary (terms: https://www.anthropic.com/legal) |
| Eclipse Temurin (JDK 17) | https://github.com/adoptium/temurin17-binaries | GPL-2.0 with Classpath Exception |
| Hanzi Writer | https://github.com/chanind/hanzi-writer | MIT; only the idea for the stroke checks, no code |
| HiddenApiBypass | https://github.com/LSPosed/AndroidHiddenApiBypass | Apache-2.0 |
| KanjiVG | https://kanjivg.tagaini.net | CC-BY-SA-3.0; attribution: copyright Ulrich Apel. `canvas/assets/hiragana.json` and `tools/models.txt` are derived from it (curves turned into points, some forms added) and stay under CC-BY-SA-3.0. |
| KOReader | https://github.com/koreader/koreader | AGPL-3.0 |
| LuaJIT | https://luajit.org | MIT |
| Onyx pen SDK (`onyxsdk-pen`, `onyxsdk-device`) | https://github.com/onyx-intl/OnyxAndroidDemo | No license found for the SDK libraries; the linked demo is Apache-2.0 |
| Pillow | https://github.com/python-pillow/Pillow | MIT-CMU |
| PRoot | https://github.com/termux/proot | GPL-2.0 |
| Termux | https://github.com/termux/termux-app | GPL-3.0-only |
| Ubuntu Base | https://cdimage.ubuntu.com/ubuntu-base/releases/ | Various, per package |

## AI-generated

Every line of code in this repository, except the third-party components listed above, was generated by AI. The drawings and the handwriting were made by hand.

## Disclaimer

This project is not maintained. Issues, pull requests and questions will not be answered, and no updates are planned.
It is provided as is, without warranty of any kind. You use it entirely at your own risk and are solely responsible for how you use it, including compliance with all laws, terms of service and licenses that apply to you. SaibotiX accepts no liability for any damage, loss or legal consequence arising from its use.
Names of third-party projects, products and services are used only to identify them. This project is not affiliated with or endorsed by any of them.

## License

MIT, see [LICENSE](LICENSE). Third-party components keep their own licenses as listed above.
