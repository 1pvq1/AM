# Character action TODOs

Each item tracks one action and renderer. After authoring and verifying a clip,
add its validated binding, remove the corresponding planned target from the
bundled catalog, and check off the item. Raster and SVG share the 2.5D binding.

## 2D Pixel Art

- [ ] `Idle_Activity.ShiftWeight.Left` — Draw left-foot support poses and a return to center.
- [ ] `Idle_Activity.ShiftWeight.Right` — Draw right-foot support poses and a return to center.
- [ ] `Etiquette.Bow.HalfBow_15deg` — Draw a shallow forward bend and a recovery pose.
- [ ] `Reaction.Tap.Shy` — Draw side-glancing eyes and a brief head dip.
- [ ] `Idle_Activity.DrinkTea.SingleHandElegant` — Draw a cup pickup, sip, and lower sequence.
- [ ] `Idle_Activity.DrinkTea.DoubleHandWarm` — Draw the supported cup, two-handed hold, and blowing expression.
- [ ] `Idle_Activity.DrinkTea.InspectTeaCup` — Draw lifted cup poses and a downward glance.
- [ ] `Idle_Activity.ReadBook.StandingSingleHandTurnPage` — Draw a book hold and page-turn sequence with planted feet.
- [ ] `Idle_Activity.ReadBook.FocusedLeanIn` — Draw a leaned reading pose with the book in view.
- [ ] `Idle_Activity.ReadBook.CloseBookAndSigh` — Draw the book closing, the upward glance, and the exhale.
- [ ] `Idle_Activity.Ponder.HandOnChinTilt` — Draw hand-to-chin entry, hold, and release poses.
- [ ] `Idle_Activity.Ponder.FingerOnLipsCurious` — Draw the raised finger and upward eye poses.
- [ ] `Idle_Activity.Ponder.LookAwayDaydream` — Draw the distant glance, blink, and return.
- [ ] `Idle_Activity.Tidy.Hair` — Draw the hand and lock moving together across the shoulder.
- [ ] `Idle_Activity.Tidy.Apron` — Draw an apron-smoothing sequence with both hands.
- [ ] `Etiquette.Bow.FormalDeepBow45Deg` — Draw a deep bow with consistent foot registration.
- [ ] `Etiquette.Curtsy.RoyalSkirtHold` — Draw a grounded curtsy and garment hold from upright through recovery.
- [ ] `Etiquette.Curtsy.PlayfulOneFoot` — Draw the step back, quick dip, and spring upright.
- [ ] `Etiquette.Clasp.Apologetic` — Draw the clasped hands and lowered expression.
- [ ] `Reaction.HeadPat.Enjoy` — Draw soft closed eyes and the lean into the touch.
- [ ] `Reaction.HeadPat.ShyDodge` — Draw the duck, the averted gaze, and the recovery.
- [ ] `Reaction.CheekPoke.Puff` — Draw a cheek puff and side glance.
- [ ] `Reaction.ShoulderTap.Startle` — Draw a shoulder lift and a responsive head turn.
- [ ] `Expressions.Smile.Gentle` — Draw an expression set with a subtle smile and softened eyes.
- [ ] `Expressions.Curiosity.HeadTilt` — Draw the eyebrow lift and tilted head frames.
- [ ] `Expressions.Sleepy.Droop` — Draw intermediate eyelid poses for a slow blink.
- [ ] `Expressions.Pout.Soft` — Draw a soft pout and a subtle downward glance.
- [ ] `Expressions.Sparkle.Eyes` — Draw matching highlight frames for both eyes.

## 2D Illustration

- [ ] `Locomotion.Walk.Standard` — Review and export the painted sequence on the registered stage.
- [ ] `Locomotion.Run.Standard` — Review and export the painted sequence on the registered stage.
- [ ] `Idle_Activity.DrinkTea.SingleHandElegant` — Review and export the painted sequence on the registered stage.
- [ ] `Idle_Activity.DrinkTea.DoubleHandWarm` — Review and export the painted sequence on the registered stage.
- [ ] `Idle_Activity.DrinkTea.InspectTeaCup` — Review and export the painted sequence on the registered stage.
- [ ] `Idle_Activity.ReadBook.StandingSingleHandTurnPage` — Review and export the painted sequence on the registered stage.
- [ ] `Idle_Activity.ReadBook.FocusedLeanIn` — Review and export the painted sequence on the registered stage.
- [ ] `Idle_Activity.ReadBook.CloseBookAndSigh` — Review and export the painted sequence on the registered stage.
- [ ] `Expressions.Smile.Gentle` — Review and export the painted sequence on the registered stage.
- [ ] `Expressions.Curiosity.HeadTilt` — Review and export the painted sequence on the registered stage.
- [ ] `Expressions.Sparkle.Eyes` — Review and export the painted sequence on the registered stage.

## 2.5D

See the [initial motion catalog](LayeredMotion.md) for timings, body and face controls, preview scope and the L3 boundary. The original five actions remain available in Virtual Chat. Locomotion and spatial displacement are frozen. Deep bow, both curtsies and seated sleep are marked `Deferred_2D_Transition`.

### Verified in Theme Matching

- [x] `Idle_Activity.DrinkTea.InspectTeaCup` — Inspect the tea
- [x] `Idle_Activity.Ponder.LookAwayDaydream` — Daydream
- [x] `Reaction.HeadPat.Enjoy` — Enjoy a head pat
- [x] `Expressions.Smile.Gentle` — Gentle smile
- [x] `Expressions.Curiosity.HeadTilt` — Curious tilt
- [x] `Expressions.Sleepy.Droop` — Sleepy eyes
- [x] `Expressions.Pout.Soft` — Soft pout
- [x] `Expressions.Sparkle.Eyes` — Eye sparkle
- [x] `Expressions.Surprise.Soft` — Soft surprise

### Remaining local studies

- [ ] `Idle_Activity.ShiftWeight.Left` — Rig hip and knee motion over the planted left foot.
- [ ] `Idle_Activity.ShiftWeight.Right` — Rig hip and knee motion over the planted right foot.
- [ ] `Etiquette.Bow.HalfBow_15deg` — Articulate the waist, shoulders, and head through a shallow bow.
- [ ] `Idle_Activity.DrinkTea.SingleHandElegant` — Add a cup layer attached to the hand and articulate the elbow and wrist.
- [ ] `Idle_Activity.DrinkTea.DoubleHandWarm` — Rig two hands around a shared cup and add a blowing mouth pose.
- [ ] `Idle_Activity.ReadBook.StandingSingleHandTurnPage` — Add book and page layers with independent hand and page pivots.
- [ ] `Idle_Activity.ReadBook.FocusedLeanIn` — Rig the head and upper torso over the held book.
- [ ] `Idle_Activity.ReadBook.CloseBookAndSigh` — Add book-cover, hand, and shoulder movement with an exhale expression.
- [ ] `Idle_Activity.Ponder.HandOnChinTilt` — Articulate the forearm and hand against the chin and rig the head tilt.
- [ ] `Idle_Activity.Ponder.FingerOnLipsCurious` — Rig the finger pose and coordinate the eye and head layers.
- [ ] `Idle_Activity.Tidy.Hair` — Separate the loose lock and articulate the reaching hand.
- [ ] `Idle_Activity.Tidy.Apron` — Separate the apron and hands for contact through the smoothing gesture.
- [ ] `Etiquette.Clasp.Apologetic` — Rig both forearms to meet at the clasp and layer the downward glance.
- [ ] `Reaction.HeadPat.ShyDodge` — Register a head hit zone and articulate the neck, gaze, and hair.
- [ ] `Reaction.CheekPoke.Puff` — Register cheek hit zones and add a cheek expression layer.
- [ ] `Reaction.ShoulderTap.Startle` — Register shoulder hit zones and rig a distinct shoulder and head response.
