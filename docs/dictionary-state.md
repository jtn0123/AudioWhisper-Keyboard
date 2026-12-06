# Device checks say which dictionary they ran with (E39)

2026-12-06. Branch `test/e39-dictionary-state`, from main b52cb87bf.

## Before

The app keeps the words it learned in `files/learned-words.txt`, and the words it was told to
keep as typed in `files/kept-as-typed.txt`. A backspace straight after an auto-correction undoes
it and keeps the typed word. Once that has happened to "teh", "teh" and a space type "teh "
instead of "the ", so a check that types it fails, or passes, for a reason that is not the
keyboard's.

`store-session.py` already installed the committed fixture (`scripts/render-benchmark/store-fixture/`),
but:

* it left the fixture installed afterwards, so the device's own words were gone;
* it never said which state a run had used;
* the checks that type the word opened it only under `typing-suite.py`. Run on their own, they
  used whatever the device held, and the key-graph runs moved the two files aside by hand
  ([phase3-key-graph](phase3-key-graph.md#what-is-owed)).

## Now

`store-session.py` holds one shared way to run from a known state, `dictionary_session(output, state)`:

* **`fixture`, the default.** With the app stopped, the session copies the device's two files to
  `files/dictionary-aside/` and checks the copy by hash. A file the device lacks is marked absent.
  It then installs the fixture and checks it. Afterwards, with the app stopped again, it puts the
  device's files back (removing one the device lacked), checks them against the copy, and only
  then deletes the copy.
* **`device`.** The session runs with whatever the device holds and changes nothing.
* **What it prints.** One line names the state and each file's hash, and `OUTPUT/dictionary.json`
  keeps the full hashes:

  ```
  dictionary state: fixture learned-words.txt 7848a5161495 kept-as-typed.txt e3b0c44298fc
  ```

  A `fixture` session also prints the device's own hashes as it puts them aside and back
  (`dictionary aside:`, `dictionary restored:`). A `device` session prints the hashes it left
  (`dictionary after:`). No file's contents are read, printed or saved.
* **Sessions inside sessions.** A session inside another, in the same process or a child, prints
  the enclosing state with `(enclosing session)` and changes nothing. One asking for the other
  state fails. So `typing-suite.py`'s session and a check's own never both swap the files.
* **An interrupted run.** The copy is made in `dictionary-aside.new` and renamed only once whole,
  so a copy left aside is always whole. The next session of either kind puts it back first and
  prints `dictionary recovered:`. A partial `.new` copy is dropped, since the files it was copied
  from are still in place. The copy lives on the device, so it replaces the old pending record on
  the host.

The app writes these files only after it learns or keeps a word, and the session stops it before
every copy and swap, so a pending write cannot land on the wrong files.

The checks whose results hang on learned words open a session themselves and take
`--dictionary fixture|device`: `suggestions.py`, `editor.py`, `nlp.py`, and `input-glide.py`,
since glide ranks its candidates with the learned words. `nlp-learning.py` opens a fixture session
as before, and `store-session.py OUTPUT [--dictionary fixture|device] -- COMMAND` wraps anything
else.

## Tests

`test_store_session.py`, 14 tests, runs the session against a fake device. The fake's `adb` runs
`run-as` scripts in a temporary app directory, and a `sha256sum` stands in for the device's. The
gate runs them through `test` (`:app:testStoreSession`). They check:

* a fixture run sees the fixture, and the device's files come back byte for byte;
* the app is stopped before the copy, before the fixture goes in, and before the put-back;
* a file the device lacked is removed again;
* a check that fails still gets the device's files back;
* a device run sees the device's files, changes nothing, and reports what it left;
* a session inside another reports the enclosing state and makes no device calls, and one asking
  for the other state fails;
* a copy left aside by an interrupted run is put back first, and a partial copy is dropped;
* a put-back or put-aside that never landed is caught: the put-back keeps its copy aside, and the
  put-aside stops before the fixture goes in;
* a copy that went during the run fails the session;
* nothing printed or saved holds a line of any file;
* from the command line, a command's own session sees the enclosing state.

Before committing, 14 deliberate faults in `store-session.py` were each caught by at least one
test. Three of them needed a test added first (the put-back and put-aside that never landed, and
the copy that went).

## Device

On `emulator-5558` (`aw_keyboard`, Android 16), with this branch's debug build installed by
`scripts/install-dev.sh`. Every tap went through agent-device (`AGENT_DEVICE`), and the probe's
field was compared by hash only.

**The device had already kept the word.** Its own kept-as-typed file was one line, the word
itself, counted with `grep -c -x` and not read. "teh" and a space gave "teh ", so the check run
on its own here would have failed on the device's state, not on the keyboard.

**Keeping the word with a backspace.** To start from a known point, the fixture was installed as
the device's own state. Then, with no session open, the word was typed and a space corrected it.
A backspace undid the correction, and the kept-as-typed file's hash went from `e3b0c44298fc`
(empty) to `2e341234cde7`, which is the baseline's own.

**The check twice.**

| Run | What it printed | Result |
|---|---|---|
| `suggestions.py OUT --dictionary device` | `dictionary state: device learned-words.txt 7848a5161495 kept-as-typed.txt 2e341234cde7`, and at the end `dictionary after: device learned-words.txt e9bd160e7925 kept-as-typed.txt 2e341234cde7` | Failed on Compose's autocorrect, as it should: the field held the word and a space, not corrected. The run learned from what it typed, and the device session reported that and left it. |
| `suggestions.py OUT` | `dictionary aside: learned-words.txt e9bd160e7925 kept-as-typed.txt 2e341234cde7`, `dictionary state: fixture learned-words.txt 7848a5161495 kept-as-typed.txt e3b0c44298fc`, `dictionary restored: learned-words.txt e9bd160e7925 kept-as-typed.txt 2e341234cde7` | Passed. Both renderers corrected the word to "the " and picked the candidate, and the device's own files came back by hash. |

**Nested.** `store-session.py OUT -- suggestions.py OUT2` put the files aside once. The check's
own session printed the same fixture state with `(enclosing session)`, the check passed, and the
device's files came back.

**Interrupted.** A fixture session whose command killed the session's own process left the
fixture in place and one copy aside. The next session, `--dictionary device` with no command,
printed `dictionary recovered: learned-words.txt e9bd160e7925 kept-as-typed.txt 2e341234cde7 (left
aside by an interrupted run)` and then ran from those files. No copy was left aside.

**Afterwards:**

* The private baseline was restored and verified. The dictionary files were back at the
  baseline's hashes (`0e4114d26e8e`, `2e341234cde7`), with no copy aside.
* All 372 secure, global and system settings compared equal by hash with the record taken before.
* Our keyboard was the default input method, the emulator was muted, and no crash was logged.
