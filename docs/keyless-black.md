# Why a keyboard without keys showed black

2026-12-05. Branch `fix/keyless-black`, on `fix/render-first-frame` (E75). It owes E76: a fresh
start often showed the keyboard's window dark before its keys came, on main too, and Gboard shows
no dark flash ([render-first-frame](render-first-frame.md#what-is-left)). The two suspects were the
background `Theme::apply` gives a scene with no keys, and the posted buffer's opacity against the
view's `TRANSLUCENT`. Neither is it. The dark is the base theme, painted by the window's backdrop
before the selected theme has reached the root, and kept until the root's next rebuild.

1. [How it was measured](#how-it-was-measured)
2. [What the dark is](#what-the-dark-is)
3. [The fix](#the-fix)
4. [Before and after](#before-and-after)
5. [Drawing at every attach, again](#drawing-at-every-attach-again)
6. [What is left](#what-is-left)

## How it was measured

On emulator-5558 (Android 16, muted), with debug builds and temporary logs that gave times, counts
and flags only, under log tags of their own, and are not committed. Besides E75's stamps they
logged the backdrop's surface and each of its paints (whether the root had answered, whether the
answer was the base theme), when `ThemeManager` indexed the themes and published one, and the
theme each root rebuild used, all as base or not base. Starts were recorded and sampled as in
[render-first-frame](render-first-frame.md#how-it-was-measured): "black" is a frame of the
keyboard's area at the base theme's brightness.

## What the dark is

`ThemeManager` starts with `ThemeInfo.DEFAULT`, the base theme, whose window colour is
rgba(33, 33, 33), and replaces it with the selected theme once it has loaded it, on a background
dispatcher. The root reads whatever is published at each rebuild. The window's backdrop,
`ImeBackdrop`, paints the WINDOW rule's colour from the root's last rebuild as soon as its surface
exists, and again at each rebuild.

On a fresh start, with E75 on 7d901d201 (8 starts, ms from the show request):

1. The root's first rebuild, at 513 to 659, comes before the selected theme is published. It
   used the base theme in all 8, and the backdrop painted it as soon as its surface existed, at
   553 to 775.
2. The selected theme was published at 554 to 876: 195 to 303 ms before the window showed, at
   804 to 1,064, in all 8.
3. The backdrop was painted again only at the root's next rebuild. That waits for the main
   thread's next frame callback, which on a fresh start comes 200 to 470 ms after the theme
   because the main thread is busy (the same wait as
   [E75's](render-first-frame.md#where-the-time-goes)). It came at 880 to 1,287, 29 to 223 ms
   after the window showed.
4. Until the keyboard's surface has a frame, the backdrop shows through. The sampler counted
   black in 7 of the 8, for 16 to 229 ms, each ending at the backdrop's repaint.

A cold start's theme is published about 3.7 s before the show request, so the root's first
rebuild already has it, and none of 4 showed black.

The two suspects:

* **`Theme::apply`** does not depend on keys. A scene without keys is drawn in whatever theme the
  root's last rebuild carried: base, until the rebuild after the theme. Drawn at every attach in
  E75's first build, such a scene was dark for that reason.
* **Opacity** is not the cause. The keyboard's frames are posted as RGBA_8888 into the
  `TRANSLUCENT` view and are drawn as such; only the settings presenter is opaque.

E75's early draw has the same cause: when the layouts reach the root before the selected theme,
the keys it draws at the attach are in the base theme until the next rebuild
([render-first-frame](render-first-frame.md#before-and-after)).

## The fix

`ImeRootView` checks the theme before each draw of the window. An `OnPreDrawListener` compares the
theme `ThemeManager` has published with the one the root last rebuilt with, and rebuilds at once
when they differ, rather than waiting for the frame callback. The root registers it in
`onAttachedToWindow`, which runs before its children attach, so it runs before the listeners in
which the backdrop and the keyboard's surface create their surfaces. They are then created in the
selected theme whenever it is published before the window's first draw, which on a fresh start is
most of the time.

The check costs one comparison per draw. A rebuild it makes is the one the frame callback would
have made, made sooner; the callback still runs its own afterwards, as it did before.

That leaves a theme published after the window's first draw, which nothing draws again until the
frame callback. It came in about 1 fresh start in 10 (7 of 71 over the runs below and E75's), and
5 of those 7 showed black. So the root also leaves the backdrop unpainted while `ThemeManager`
still holds the base theme in place of the selected one: the window stays clear, not dark, until
the theme comes. Only that placeholder is `ThemeInfo.DEFAULT` itself. A theme that fails to load
is published as a copy of it, with the failure attached, and the theme editor's preview is a copy
too, so both are painted as before.

## Before and after

Each pair installed main (7587aed67) and the change, built on E75's branch, in turn, alternating
which went first, both with the same temporary logs. The pre-draw check was measured alone first,
then with the backdrop left unpainted, which is the fix.

**The fix**, against main:

| | Main | The fix | Each pair |
|---|---|---|---|
| Fresh, 8 pairs: black | 5 of 8 starts, 16 to 56 ms | none | |
| Fresh: keys, median | 964 ms | 915 ms | median −56 ms, sooner in 6 |
| Fresh: shown without keys, median | 107 ms | 20 ms | |
| Cold, 4 pairs: keys, median | 281 ms | 288 ms | median +7.5 ms, sooner in 1 |
| Warm, 4 pairs: keys, median | 139 ms | 142 ms | median +2 ms, sooner in 2 |

No cold or warm start showed black on either side, and the check never rebuilt in one: the theme
is published long before. Of the fix's 8 fresh starts, 6 had the theme published before the
window's first draw. The check rebuilt in 5 of them, and in the sixth the frame callback's rebuild
had applied it already; the backdrop was created in the theme in all 6. In the other 2 the theme
came 7 ms after the backdrop's surface existed, and the window showed clear, not dark, until
the next rebuild painted it 15 and 3 ms after the window showed.

**The pre-draw check alone**, against main, 8 fresh pairs (one of the check's recordings was
unreadable, so 7), 4 cold and 4 warm:

| | Main | Check alone | Each pair |
|---|---|---|---|
| Fresh: black | 2 of 8 starts, 18 and 52 ms | 1 of 7, 85 ms | |
| Fresh: keys, median | 1,105 ms | 1,083 ms | median −29 ms, sooner in 4 |
| Cold: keys, median | 290 ms | 272 ms | median −30 ms, sooner in 4 |
| Warm: keys, median | 150 ms | 152 ms | median −6 ms, sooner in 2 |

Its one black start was the late theme: published 52 ms after the surfaces were created, it was
painted 98 ms after the window showed. That is the start the unpainted backdrop is for.

How often main shows black varies from run to run, because it follows when the theme lands
against the root's first rebuild: from 1 of 6 to 7 of 8 fresh starts in the runs for this and
E75. In all of them, 29 black starts on builds without the fix, the backdrop's last paint before
the window showed was the base theme.

The fresh starts' keys came sooner with the fix, over both runs a median of 40 ms in 15 pairs and
sooner in 10. Part of it is the check: its rebuild comes before the window's first draw, and if
the layouts have arrived by then it takes them, so E75's draw at the attach has keys. Without it
they wait for the frame callback. Run-to-run variance is of the same size, so this is not claimed
as a gain.

## Drawing at every attach, again

E75 draws at the attach only when the scene has keys, because a keyless scene drawn there showed
black. With the fix, a keyless scene drawn at the attach is themed whenever the theme came before
the window's first draw: the 4 such frames logged were. So the fix was measured again with and
without that condition, 8 fresh pairs:

| | With the condition | Without | Each pair |
|---|---|---|---|
| Fresh: keys, median | 1,055 ms | 1,052 ms | median +0.5 ms, sooner in 4 |
| Fresh: black | none | 2 of 8 starts, 67 and 142 ms | |

The keys come no sooner, since they come when the layouts do. And where the theme comes after
the window's first draw, the keyless frame drawn at the attach is in the base theme. It covers the
clear backdrop with the dark one, which is the black in both starts. One start with the condition
had a late theme too and showed no black. The condition stays.

## What is left

* **A late theme under keys.** If the layouts reach the root before the selected theme, and the
  theme comes after the window's first draw, E75's draw at the attach shows the keys in the base
  theme until the next rebuild. The backdrop rule does not cover the keyboard's own frames. Of
  196 early frames logged over these runs and E75's, 1 was keys in the base theme, on E75's
  build in a start whose theme came early, which the check now covers. None was on the fix.
* **When the theme comes.** The theme manager is made at the service's start (E72), and it
  published the selected theme 170 ms later at the median of 104 fresh starts, 106 to 257 ms for
  the middle 80%. Sooner, fewer starts would have it late.
