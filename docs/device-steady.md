# Device checks that fail only on the keyboard's faults

2026-12-06. Branch `owed/device-robust`, on bc9237486. E30, E35 and E40 recorded device steps
that failed because of agent-device or a loaded host, not the keyboard. Each needed a person to
read the error, reopen the session or retry, then run the step again. The device scripts now reach
agent-device and adb through one helper, `scripts/render-benchmark/device_steady.py`. The helper
rides out those failures and lets every other failure through as it came.

1. [What failed](#what-failed)
2. [What the helper does](#what-the-helper-does)
3. [Where it is used](#where-it-is-used)
4. [Host tests](#host-tests)
5. [Breaks](#breaks)
6. [On the device](#on-the-device)
7. [The parse error, reproduced](#the-parse-error-reproduced)
8. [The helper's output, recorded](#the-helpers-output-recorded)
9. [What it does not cover](#what-it-does-not-cover)

## What failed

| Row | Failure | Seen at a load average of |
|---|---|---:|
| E30 | agent-device's `Android automation helper output could not be parsed` stopped a CPU trial, twice | 43 |
| E30 | A UiAutomation connection that agent-device's snapshot helper left open kept the probe's accessibility service from binding, until the session was closed and opened again | unrecorded |
| E35 | Android's *System UI isn't responding* dialog blocked a long press, and `alert dismiss` chose *Close app*, restarting System UI | 30 |
| E40 | `am force-stop` timed out at 30 s, and at 150 s | 30 to 78, and 110 |

The host has 18 cores, so these loads are 1.7 to 6.1 jobs a core.

## What the helper does

agent-device 0.21.41 states each of these failures in its own words, which the helper matches
exactly:

* **The parse error.** `Android automation helper output could not be parsed`, or the snapshot
  helper's same message. agent-device raises it when its on-device helper, run once, ends with
  `am instrument` exiting 0 but no result it can read, as when the helper's process dies
  mid-command ([reproduced](#the-parse-error-reproduced)). A helper that exits with an error says
  *failed before returning parseable output* instead, which the helper does not match.
* **A system dialog.** `Android system dialog is blocking <command>: Application Not Responding:
  com.android.systemui`. Only System UI's dialog is waited out. The keyboard not responding is the
  keyboard's fault, and its dialog is left for the check to fail on. The dialog of the app the
  session opened never reaches the helper: agent-device closes and relaunches that app itself.

System UI's dialog is waited out, as its *Wait* button would wait, and nothing is pressed.
Android takes an ANR dialog down by itself once its app answers again. The helper reads
`dumpsys window` about once a second until the dialog has gone, for as long as the command's own
timeout, stretched by the load (60 s when the command has none). Pressing is not possible:

* agent-device refuses every touch while a system dialog has focus, including
  `find id android:id/aerr_wait click`, which would choose Wait ([on the device](#on-the-device)).
* Its `alert dismiss` chooses *Close app*, which restarts System UI.
* None of its commands chooses *Wait*, which is in neither its accept nor its dismiss labels.

If the dialog outlasts the wait, or `ANDROID_SERIAL` is not set, the failure is returned as it
came and nothing is closed.

Each failure is retried at most once, and only when the retry is safe:

* A command that only reads, or that ends the session (`snapshot`, `screenshot`, `get`, `is`,
  `appstate`, `close`), runs once more, after System UI's dialog has gone.
* A command that changes the screen runs once more only if agent-device's summary says it was
  *Not dispatched.* If the command may have reached the device, running it again could type a key
  twice, so the failure is returned as it came. agent-device says *may have reached the device*
  of every command a system dialog refused, so such a command is waited out but not run again.

It also handles three things outside agent-device's errors:

* **force-stop.** An `am force-stop` that times out runs once more, since a second stop is the
  same stop. Any other adb timeout is raised at once.
* **Timeouts.** Every timeout the helper is given, and the waits in `a11y_device.py` and
  `settings_ui_device.py`, are stretched by the 1-minute load average per core. The stretch is
  never below 1 and never above 8. At E40's 110 on this host a 30 s force-stop gets 183 s.
* **A held UiAutomation connection.** `a11y_device.py`'s `services()` waits for the accessibility
  service to bind. If the wait fails and `dumpsys accessibility` lists a *Ui Automation*
  connection, it closes the agent-device session and waits once more. The script's next launch
  goes through agent-device's `open`, which opens the session again. Without that connection, an
  unbound service is still a failure.

`cpu-trials.py` adds one more layer. A trial that agent-device stopped in a way the helper could not
safely retry runs once more, in a new folder `<trial>-again`. An existing folder of that name is
refused. A trial stopped by anything else, the keyboard included, is not run again. Neither is a
trial that failed after the helper had already recovered.

Each retry, each failure not retried, each dialog waited out and each trial run again is written to
`device-events.jsonl` in the run's output folder, and to standard error, as an event name such as
`retry:helper_output_unparsed`, `no-retry:system_ui_anr`, `wait:system_ui_anr`,
`retry:force_stop_timeout`, `retry:ui_automation_held` or `retry:trial`. A command's arguments and
output are never written: a `fill` carries the text typed. A parse error's event also holds
`helper_shape`, the helper's output in counts and names
([recorded](#the-helpers-output-recorded)).

## Where it is used

Run as a program, the helper takes the place of agent-device. It reads the real command from
`AGENT_DEVICE`, which must be the `device_open` command and not the helper itself. It passes the
arguments through with `--debug` added ([recorded](#the-helpers-output-recorded)), and the output
and exit code as agent-device prints them without it. Loaded with `runpy`, it gives `agent()`,
`adb()`, `stretch()` and `record()`.

| Script | How |
|---|---|
| `agent-ui.py` | `run()`, and through it every launch and touch `a11y_device.py` sends while `AGENT_DEVICE` is set |
| `a11y_device.py` | the run's report, the stretched waits, the held-UiAutomation retry |
| `run.sh` | an agent-device command given to it is set as `AGENT_DEVICE`, and the helper runs in its place |
| `cpu-trials.py` | the trial run again |
| `settings_ui_device.py` | its agent-device calls, its adb calls and its waits; every settings device runner loads it |
| `store-session.py`, `theme-timing.py` | their adb calls |
| `rebuild-timing.py` | its adb calls and its presses; `switch-cost.py` and `switch-trace.py` use both |
| `reader-ui.py`, `dirty-vs-full.py`, `reshow.py`, `view-root-device.py`, `input-glide.py` | the helper's path as the agent-device command |

`dictation-ui.py`, `gestures.py`, `panels.py`, `panel-visuals.py`, `visuals.py`, `nlp.py`,
`chrome.py` and `clipboard-gif.py` take the agent-device command as an argument. Pass them the
helper's path, with `AGENT_DEVICE` set to the `device_open` command.

## Host tests

`scripts/render-benchmark/test_device_steady.py` has 45 tests. They run agent-device's failures
as synthetic error text, `dumpsys window` as synthetic window lists, and the host's load as a
patched `os.getloadavg`, so no device or agent-device is needed. `:app:testDeviceSteady` runs them
under `test`. `test_agent_transport.py`'s 4 tests of `agent-ui.py`, which no task ran before, now
run under `test` too, as `:app:testAgentTransport`.

| Class | Tests | Asserts |
|---|---:|---|
| `Retries` | 7 | a read that could not be parsed, and a press *Not dispatched.*, run once more; a press that may have reached the device, or whose dispatch is not stated, does not; a second failure is returned; every other failure and every success comes back as it came |
| `SystemUiNotResponding` | 6 | a refused command runs again once System UI's dialog has gone from `dumpsys window`; one that may have reached the device is waited out but not run again; a dialog that outlasts the timeout is polled once a second for all of it and nothing else is sent; another app's dialog does not hold the retry; without `ANDROID_SERIAL` nothing is waited for; the keyboard's own dialog is not answered |
| `Load` | 5 | a host at one job a core or less keeps each timeout; above that, timeouts stretch by the load a core, up to 8 times; no timeout stays none; agent-device gets the stretched timeout |
| `Adb` | 5 | a force-stop that timed out runs once more, in either form; twice, it raises; any other timeout raises at once; adb gets the stretched timeout and the caller's arguments |
| `Report` | 2 | the report holds event names and none of the command; `report()` points this process and its children at the run's folder |
| `HelperShape` | 5 | a killed helper's event holds its two keys, its lines and its length, and no value; a crashed one's adds `longMsg`'s key, and no value or argument reaches the report; the snapshot helper's parsed instrumentation gives its plain-word names only; a caller's `--json` is left as it is and its error gives the shape; a parse error with no details records `null` |
| `DebugTakenOff` | 8 | `--debug` goes before a bare `--`; a failure with details and a log tail reaches the caller as without `--debug`, and so does a log tail with no details; a failure with no body keeps its one summary; the log tail's *Not dispatched.* is not read as the command's dispatch; a body quoting braces is kept; a success loses only the diagnostics lines; a caller's own `--debug` output is left as it is |
| `Command` | 2 | run as agent-device, it passes output and exit code through; `AGENT_DEVICE` naming the helper is refused |
| `UiAutomationHeld` | 2 | a held connection is closed and the bind waited for again; without one, the unbound service fails |
| `TrialRunAgain` | 3 | a trial agent-device stopped runs again in a new folder; one the keyboard failed does not, nor one that failed after agent-device had recovered |

## Breaks

Each break was made by hand in the staged helper or a script it changed, the tests were run, and
`git checkout --` restored the file. All 14 were caught. The tree matched the index afterwards.

| Break | Fault | Failures | Errors |
|---|---|---:|---:|
| `parse-text` | the parse error's wording not matched | 4 | 1 |
| `always-retry` | a screen-changing command retried whatever its dispatch | 0 | 3 |
| `no-outlast` | System UI's dialog not waited out | 3 | 2 |
| `close-app` | `alert dismiss` sent in place of reading `dumpsys window` | 3 | 0 |
| `any-anr` | any app's refusal taken for System UI's | 0 | 1 |
| `any-dialog` | any app's dialog waited for | 0 | 1 |
| `timeout-ignored` | the wait not as long as the stretched timeout | 1 | 0 |
| `serial-ignored` | a device assumed when `ANDROID_SERIAL` is not set | 0 | 1 |
| `no-stretch` | timeouts not stretched | 4 | 0 |
| `no-cap` | the stretch not capped | 1 | 0 |
| `any-timeout` | any adb timeout retried | 0 | 1 |
| `args-in-report` | the command's arguments written to the report | 3 | 0 |
| `no-close` | the held UiAutomation connection not closed | 1 | 0 |
| `rerun-any` | a trial run again on any failure | 2 | 0 |

## On the device

emulator-5556 (`aw_keyboard_ssd`), 2026-12-06, agent-device 0.21.41, at host load averages of 26 to
43. The render probe stood in for System UI: it was frozen with `kill -STOP` through `run-as`,
and pressed until Android showed its ANR dialog. The helper's System UI window was pointed at the
probe for these checks only. agent-device's session
was open on another app, since it answers its own app's dialog itself.

* **Wait cannot be pressed.** With the dialog up, `find id android:id/aerr_wait click` was refused
  as a press is, by the same *Android system dialog is blocking* guard. That guard refuses every
  touch while a system dialog has focus, on any device that is not leased or remote. The helper
  first chose Wait this way; it now waits the dialog out instead.
* **The dialog clears itself.** It showed after one press, and went 1.2 s after the probe was
  resumed. The probe kept its process id: nothing had closed it.
* **The helper waits it out.** A press the dialog refused went through `agent()`, and the probe
  was resumed 8 s later. The helper saw the dialog go and returned after 10.7 s, with
  `wait:system_ui_anr` and `no-retry:system_ui_anr` in its report: agent-device had said the press
  may have reached the device, so it was not pressed again. The probe kept its process id.
* **The held UiAutomation connection.** Every `snapshot` left a *Ui Automation* connection in
  `dumpsys accessibility` until the session closed. With one held, `services()` still bound the
  probe's accessibility service in 0.3 s, so the close-and-wait-again path was not needed. Its
  host tests are what cover it.
* **The parse error** did not happen. Its retry is covered by its host tests, and the error
  was reproduced later ([the parse error, reproduced](#the-parse-error-reproduced)).

**One real run through the helper.** `cpu-trials.py --rust-only --trials 1` ran on emulator-5556
at 11:14, on this branch's debug build, at host load averages of 24 to 40. `run.sh` put the helper
in place of agent-device, so every touch and read went through it.

* The first try stopped before typing: *The probe did not answer the edit trace request*. The
  probe on the emulator dated from 2026-11-22, and its edit trace arrived on 2026-12-06 in
  89f1ab3e3. The helper rode out nothing, as none of its errors was agent-device's, and
  `cpu-trials.py` did not run the trial again, since the failure was not agent-device's either.
  An emulator's probe must be rebuilt with `scripts/render-benchmark/build.sh` and installed with
  `scripts/install-dev.sh --probe` after `ProbeActivity.java` changes.
* With today's probe the trial passed: the Rust renderer typed the expected text, with 912 frames
  drawn. agent-device failed no command, so the helper retried nothing and wrote no
  `device-events.jsonl`. The load makes its timings meaningless, and none are given.

## The parse error, reproduced

emulator-5556, 2026-12-06, agent-device 0.21.41 through the bound command with `--debug --json`,
at a host load average of about 18. The command was an 8 s `longpress` on the probe's empty field.
3 s in, `am force-stop` of agent-device's helper package killed its process, standing in for
whatever ended the helper on 2026-11-22. The raw output stayed in files. Only lengths, line kinds,
agent-device's own messages and booleans were printed. The script was a scratch one and is not
kept.

agent-device sends a gesture to its helper's persistent session when one is alive. Otherwise it
runs the helper once, as `am instrument -w -e mode gesture`. The parse error belongs to that
second path: agent-device raises it when `am instrument` exits 0 but no `INSTRUMENTATION_RESULT`
carries the helper's protocol.

| The helper killed | agent-device's error | What the helper printed |
|---|---|---|
| Run once, with no session alive | `Android automation helper output could not be parsed`, 3.1 s in | 73 characters on stdout in 2 lines: `INSTRUMENTATION_RESULT: shortMsg=` with a 16-character value, Android's `Process crashed.`, then `INSTRUMENTATION_CODE: 0`. Nothing on stderr |
| In the persistent session | `Android automation helper session returned wrong protocol`, 2.9 s in | No instrumentation output; agent-device then stopped the session |

So the message means the helper's process died before it answered. Android ends a dead process's
instrumentation with result code 0 and *Process crashed.*, `am instrument` exits 0, and
agent-device finds no result to read. What ended the helper on 2026-11-22 is not shown: the
low-memory killer, or anything else that kills the process, prints the same. In AOSP, an
instrumentation that crashes reports its exception as `shortMsg` and adds a `longMsg` line, so the
next failure's shape would tell a crash from a kill. It was not a second command of the same
session: the daemon runs one request a session at a time, and a `snapshot` sent 3 s into a
gesture ran after it, and both passed.

**The finger stays down.** After the one-shot kill, the next three gestures failed at once with
`injectInputEvent returned false`. `a11y_device.py`'s `Device.probe()`, which force-stops the
probe and starts it again, cleared it, and three 8 s long presses then passed. The killed gesture
may have reached the device, so the helper does not run it again; the next gesture is the
script's. These scripts do not restart the probe before it:

| Script | Its next gesture |
|---|---|
| `rebuild-timing.py`, and `switch-cost.py` and `switch-trace.py` through it | The next run's first tap. They need the probe's field focused and never restart it |
| `run.sh`, and `gestures.py` run on its own | The next run's first gesture. They take the probe as they find it; `cpu-trials.py` and `input-glide.py` restart it before running them |
| `panels.py`'s `edit()` | A scroll, in the same run: a failed tap on *Reorder actions* is taken for the item being out of view, up to 5 times |
| `clipboard-gif.py`'s `open_clipboard()` | A tap on the overflow menu, in the same run, for the same reason |
| The settings runners, through `settings_ui_device.py` | The next run's first gesture. They drive the keyboard's settings, not the probe, and force-stop the keyboard's package as they set up; whether that clears the finger was not tried |

Every other script ends its run at the failed gesture and calls `Device.probe()` before the next
run's first gesture, and `cpu-trials.py` calls it before it runs a stopped trial again. Nothing
was built for the stuck finger.

## The helper's output, recorded

2026-12-06. agent-device prints a failure's details, the helper's standard output and error among
them, only with `--debug` or in `--json`'s error; its diagnostics log does not hold them. So the
helper adds `--debug` to every agent-device call that has neither, before a bare `--`, and takes
off again what `--debug` adds to standard error: a `[agent-device][diag]` line for each step, and
after a failure's body its details, as indented JSON, and its log tail. A caller's own `--debug`
or `--json` is left as it is; `--json`'s error carries the details without `--debug`.

On a parse error, the event in `device-events.jsonl` holds `helper_shape`:

| Field | Holds |
|---|---|
| `stdout`, `stderr` | each stream's line count, its length in characters, and its `keys`: each `INSTRUMENTATION_*` line's name, with the key of a `key=value` line, such as `INSTRUMENTATION_RESULT:shortMsg` |
| `instrumentation` | for the snapshot helper, whose details hold no standard output: the plain-word names in agent-device's parsed instrumentation |

It holds no value and none of the command's arguments, and is `null` when agent-device gave no
details. A killed helper's keys are `INSTRUMENTATION_CODE` and `INSTRUMENTATION_RESULT:shortMsg`.
In AOSP a crash adds `INSTRUMENTATION_RESULT:longMsg`, so the next parse error's report tells a
crash from a kill.

With the `device_open` command, whose daemon is remote, `--debug` adds to standard error alone.
Under `--debug` agent-device copies a local daemon's log into standard output, so `AGENT_DEVICE`
must stay the `device_open` command, as it already must.

**On the device.** emulator-5556, 2026-12-06, at host load averages of about 24 to 28. Ten
`appstate` calls each way gave the same standard output, with a median of 0.30 s with `--debug`
and without. Then through `agent()`:

| Case | Result |
|---|---|
| A `press` | Standard output and error the same as a plain run's |
| A `press` of a ref that does not exist | The same 3 lines of standard error as a plain run's, but for the request's log path |
| `type` of 3 characters into the empty field | 3 units arrived: `--debug` was not typed |
| An 8 s one-shot `longpress`, the helper force-stopped 3 s in | 3 lines of standard error, the parse error's summary first and last, and none of `--debug`'s lines. The event `no-retry:helper_output_unparsed`, with `stdout` 2 lines, 73 characters, keys `INSTRUMENTATION_CODE` and `INSTRUMENTATION_RESULT:shortMsg`, and `stderr` empty |

The probe was restarted after the kill. Only counts, booleans, event names and the shape were
printed, and the scratch script is not kept.

**Breaks.** Each was made in the staged helper, the 45 tests were run, and `git checkout --`
restored the file. All 14 were caught, and the tree matched the index afterwards. The first version
of the helper had the `details-in-the-tail` fault, and its test caught it.

| Break | Fault | Failures | Errors |
|---|---|---:|---:|
| `no-debug` | `--debug` not added | 5 | 0 |
| `debug-after-double-dash` | `--debug` put after a bare `--`, where it is the command's own argument | 1 | 0 |
| `json-debugged` | `--debug` added to a caller's `--json` | 1 | 0 |
| `no-strip` | `--debug`'s lines left in standard error | 5 | 1 |
| `callers-debug-stripped` | a caller's own `--debug` output taken off | 1 | 0 |
| `diag-kept` | the diagnostics lines left | 6 | 3 |
| `summary-always-closes` | a closing summary added to a failure with no body | 1 | 0 |
| `details-in-the-tail` | a `{` and `}` in the log tail taken for the details | 3 | 1 |
| `tail-kept` | the log tail left when there are no details | 1 | 0 |
| `values-in-report` | whole `INSTRUMENTATION_*` lines, values included, in the report | 2 | 0 |
| `instrumentation-values` | the parsed instrumentation's values in the report | 1 | 0 |
| `any-instrumentation-key` | a parsed instrumentation name that is not a plain word in the report | 1 | 0 |
| `no-shape` | no shape in a `no-retry` event | 2 | 0 |
| `shape-on-retry-dropped` | no shape in a `retry` event | 2 | 5 |

## What it does not cover

* **What ended the helper on 2026-11-22** (E30). The parse error is
  [reproduced](#the-parse-error-reproduced), but what killed the helper then was not seen. The
  next one's event will hold the helper's output shape
  ([recorded](#the-helpers-output-recorded)). A trial it stops is now run again, but a script that
  is not `cpu-trials.py` still fails on a screen-changing command that may have been dispatched,
  and on its next gesture while the dead helper's finger is down
  ([the scripts](#the-parse-error-reproduced)).
* **A screen-changing command System UI's dialog refused.** agent-device says each may have
  reached the device, so the helper waits the dialog out and returns the failure. `cpu-trials.py`
  runs the trial again; any other script fails, and the next run starts clean.
* **A load threshold.** No script refuses to start on a loaded host (E40). Stretched timeouts let
  the steps finish, but timings measured on such a host are slower: E28 and E70 already require a
  quiet host for the CPU gate.
* **The device hub.** `device_screenshot` failing with *The device hub could not complete the
  request* (E40) is the T3 tool's, not a script's. T3 shows that message for any error status from
  the hub and drops the hub's own text. In expo-device-hub 0.26.1, a screenshot fails in three
  ways. `adb devices` can take over 2 s or not list the device as `device`. The device's stream
  can have stopped, and its restart can fail, which also refuses every start for the next 5 s. Or
  `adb exec-out screencap -p` can fail or take over 8 s. On 2026-12-06 on emulator-5556, at host
  load averages of 20 to 29, 30 `adb devices` calls took 13 to 23 ms and 8 screencaps took 0.23 to
  0.33 s. Both are far inside their limits. Which of the three failed in E40 is not shown; the
  hub's error text would tell.
* **A tap held long by the load.** In E40's rebuild timings at about 80, a tap on the language key
  landed as a long press and opened Android's keyboard picker. It was dispatched, so it is not
  retried, and the picker is not an ANR dialog.
  The tap becomes a long press when the keyboard handles its UP more than the long-press delay
  (300 ms by default) after the DOWN. agent-device stamps a press's DOWN and UP as it sends them:
  on 2026-12-06 on emulator-5556, at load averages of 26 to 30, ten presses had 14 to 38 ms
  between them in the input dispatcher's recent events. So those events, read right after such a
  tap, would show whether agent-device sent the UP over 300 ms late or the keyboard handled a
  timely UP late. It was not reproduced.
