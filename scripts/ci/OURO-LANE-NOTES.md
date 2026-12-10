# Ouro render lane: what this lane can and cannot settle

Notes for whoever runs these workflows next. Everything here cost a run to learn once.

## What this lane cannot answer

- **Timing.** The AVD previews at about 5 fps on two software-GL cores. Any main-thread readback
  starves the render it waits on, so a wait that costs a frame interval on a phone measures ~1.2 s
  here. Compare builds relatively, never quote an absolute millisecond as a phone cost, and do not
  spend runs on "is the feedback loop tight enough": the lane cannot discriminate, and the answer
  has to come from a phone.

## What it can answer

Screenshots, view dumps, log lines and crash buffers, and anything where being right or wrong is
visible rather than timed.

## Traps that void a run

- **The one-time intro dialog.** A freshly installed build shows "Touch the viewfinder to focus..."
  on first launch, and it covers the viewfinder. With uiautomator dead on a slow AVD the harness
  cannot see its OK button, so every tap lands on the dialog and the run produces nothing. All the
  lane scripts now launch once and force-stop straight after install, which consumes the dialog
  (the flag is written when it is shown). Keep that step in any new script.
- **ANR dialogs.** Clear them before every tap and every shot. If the launcher itself ANRs, kill the
  launcher, never the app under test.
- **Rotation.** `adb emu rotate` only, and verify the result by reading the display back. Never
  `settings put user_rotation` or `wm size`.
- **Foreground.** Check the app is in front before every tap and every shot; the coordinate fallback
  is the normal path, not a failure.

## The focus marker

- The Auto marker (tap to focus) is drawn for about 1.5 s from the touch, and it takes about 1 s to
  appear on this AVD, so it lives in a window of a few frames.
- **It does not appear in emulator captures.** Eight logged draws at the same point during a grab
  window produced nothing in six raw framebuffer grabs or in a screen recording, while the Object
  marker does show up. So: verified by the numbers, the Auto marker does not show up in emulator
  captures. An absent Auto marker in a screenshot is not evidence that the marker was absent; read
  the `OuroDiag` draw line instead.
- Capturing fast: `screencap` into a raw file is worth using when a PNG encode (seconds on this AVD)
  would push the grab past the moment you are trying to catch. Header is 16 bytes on API 34,
  width/height/format as three little-endian ints, then RGBA.

## What a dump cannot see

A view dump proves what is present and where the boxes are: no node off-screen, no text in a zero-size
box, no unlabelled clickable control. It cannot see shape inside a single text node. Two rows on the
settings pages carry a summary that ends in a newline and a value (`preference_quality_summary` and
`preference_video_profile_gamma_summary` both end `\n%s`), so the value lands on its own line under a
long description while every neighbouring row's subtitle is the value alone. Every structural check
passed that, because nothing was clipped or missing; the picture showed it in one look.

So: any finding about a value, a unit, a badge or a line of text sitting in the wrong place has to come
from the picture, and has to be quoted from the picture. The dump is for presence and geometry, not for
composition.

## Reading a marker number

`marker box=<x>,<y> view=<w>x<h> fill=<f> loc=<dx>,<dy> draw=<px>,<py>` is in the marker view's own
coordinates. In landscape the picture is scaled on the `R.id.preview` FrameLayout, not on the
surface, so the factor comes from `Preview.getPreviewFillScale()` and the origin from the surface's
own on-screen position, which already includes that scale. A draw point that matches the tap is the
whole check.
