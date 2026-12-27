# Detailed Illustration motion library · v001

## Action Catalog

Theme Matching uses the registered PNG and SVG rig. The existing shared actions are Idle, Shy and the three Waves. New performances are local preview bindings. The [bundled catalog](../../../AndroidMaiden/composeApp/src/commonMain/composeResources/files/character-actions.v2.json) owns timing and availability.

**Pose key** — N is the registered neutral pose, standing with hands clasped and empty prop slots. E/L/X means `enter -> loop -> exit`, in milliseconds. The preview repeats the complete sequence. **Any** means Original or any of the six held expressions. A timed face temporarily leads its own feature group and releases it to the selected expression. Left and right refer to the Companion.

| id | tier | lifecycle | entryPose | exitPose | compatibleExpressions | propSlots | riggingNotes |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Idle.Breathe.Neutral | L1 | loop 2440 | N | N | Any | — | Chest rise ≤2.8 px, sway ≤0.22°, anchored shoes. Blink, pointer, hair, ribbon and skirt run under other actions. |
| Reaction.Tap.Shy | L1 | E/L/X 180/440/280 | N | N | Any | — | Avert by 0.42, lower 3.2 px, roll −2.4°. |
| Expressions.Smile.Gentle | L1 | E/L/X 320/1240/400 | N | N | Any → Gentle Smile | — | Ease the painted cheeks, lids and smile together. Roll ≤1.6°. |
| Expressions.Curiosity.HeadTilt | L1 | E/L/X 420/1120/460 | N | N | Any → Curiosity | — | Raised brow leads a tilt up to 4°. |
| Expressions.Sleepy.Droop | L1 | E/L/X 560/1560/620 | N | N | Any → Sleepy | — | Dip ≤5 px. One slow complete closure at the middle of the hold. |
| Expressions.Pout.Soft | L1 | E/L/X 300/960/380 | N | N | Any → Pout | — | Pressed lips, look down, counter-roll ≤2°. |
| Expressions.Sparkle.Eyes | L1 | E/L/X 260/980/380 | N | N | Any → Sparkle | — | Two light accents inside measured eye apertures. No eye scaling. |
| Expressions.Surprise.Soft | L1 | E/L/X 200/720/400 | N | N | Any → Surprise | — | Painted open mouth, short recoil ≤2 px. |
| Idle_Activity.Ponder.LookAwayDaydream | L1 | E/L/X 640/2040/680 | N | N | Any | — | Eyes lead a side glance, drift and refocus. Gaze bounded to ±1. |
| Reaction.HeadPat.Enjoy | L2 | E/L/X 380/1040/500 | N | N | Any | — | Lean into the touch, roll ≤4°, close lids on Original. |
| Etiquette.Wave.Standard | L2 | E/L/X 300/640/300 | N | N | Any | left hand | Left palm, shoulder ≤5°, sweep ≤15°. |
| Etiquette.Wave.RightHand | L2 | E/L/X 300/640/300 | N | N | Any | right hand | Right palm, shoulder ≤5°, sweep ≤15°. |
| Etiquette.Wave.BothHands | L2 | E/L/X 300/640/300 | N | N | Any | both hands | Mirrored beats, sweep ≤12°. |
| Idle_Activity.DrinkTea.InspectTeaCup | L2 | E/L/X 980/2200/1000 | N | N | Any | both hands + cup | Seat the grip low, lift together, glance down, settle and release low. Level rim. |

### Boundary

Locomotion and spatial displacement are **frozen**. Their existing 2.5D backlog entries stay outside the active library. The following L3 entries are **Deferred_2D_Transition**. They have no 2.5D binding. N denotes the boundary for a future painted transition. The large turn and flip are boundary examples only.

| id | tier | lifecycle | entryPose | exitPose | compatibleExpressions | propSlots | riggingNotes |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Etiquette.Bow.FormalDeepBow45Deg | L3 | E/L/X | N | N | painted | — | Deep foreshortening at waist and neckline |
| Etiquette.Curtsy.RoyalSkirtHold | L3 | E/L/X | N | N | painted | both hands | Wide skirt silhouette and occluded legs |
| Etiquette.Curtsy.PlayfulOneFoot | L3 | E/L/X | N | N | painted | skirt | Changing foot support |
| Idle_Activity.Sleep.Seated | L3 | E/L/X | N | N | painted | seat | Seated silhouette and hidden skirt folds |
| Etiquette.Turn.Profile | L3 | E/L/X | N | N | painted | — | Extreme head and torso rotation |
| Reaction.Flip.DeepPerspective | L3 | E/L/X | N | N | painted | — | Reverse-side geometry |

## Asset design and decomposition

Use the 512 × 1024 top-left stage, floor (263, 993), neck (275, 215), positive x right and y down. The [measured eye openings](../../../Private/Artwork/companion/detailed-illustration/2-5d/registered-layers/expressions-v001/EyeRegistration.md) have centers (242.75, 157.25) and (294.75, 151.5), 52.3 px apart. The inner corners are 27.8 px apart. Keep master plates, layer masks, source hashes, pivots and QA in the [private pack](../../../Private/Artwork/companion/detailed-illustration/2-5d/registered-layers/motion-v001/README.md). Source and derived art remain `review-required` for local use.

| Back to front | Applies to | Binding and occlusion |
| --- | --- | --- |
| Rear hair | All | Follow the head with damped lag. Keep hidden roots behind the inpainted neck and shoulders. |
| Body and outfit | All | Lock shoes. Use the Wave v002 apron and hair repair behind moving arms. Backfill collar ribbon tails and keep the knot pinned. Keep skirt movement clear of stockings. |
| Upper sleeves and fixed trim | Wave, tea | Rotate around anatomical shoulders. Keep the torso frill in front of the moving puff sleeve. |
| Head, local skin patch, eyes and mouth, fringe | All | Use the registered expression plates and the Original eye aperture mask. A held face keeps its eyelids. Apply the head transform once. Keep highlight accents inside the lashes. |
| Wrist backing, hands and prop | Wave, tea | For Wave, select clasped, turning or open hands by lift. For tea, use one parent for both contact marks and the cup. Keep the rear grip below the rim and front fingers over the vessel. Reserve both hands until release. |
| Forearm and cuff | Wave, tea | Cover the wrist ends with the rigid cuff. Use a circular overlap of 15–20% of the local width at the shoulder, elbow and wrist. Only the dark sleeve folds absorb reach changes. |

Review AI drawings as source plates. Match the locked neutral for palette, skin highlights, contour thickness, thumb count and cuff details. Remove matte noise and complete hidden surfaces before binding. Keep one set of registered source pixels through each beat. Avoid independent frame generation and stretching a hand to close a gap. Check light and dark composites, critical joint arcs and entry/exit at both zooms before promoting a binding.

## Application and runtime

### Scheduling

1. The director obtains a preview view of the registry only in Theme Matching. Each `previewOnly` binding stays out of the normal catalog, chat menu, agent tool offers and ambient selection. Both Detailed Illustration renderers use `LAYERED`, so a style change preserves the current clock. The flat styles have their own bindings.
2. The director supplies breathing, sway and lagged secondary signals. A body selection owns any required hands. Timed face patches sit above the selected face and fade out to it. Gaze still drives head parallax. Original also tracks pupils and blinks. A held expression retains its painted eyes. The neutral eye aperture clips iris motion and sparkle light.
3. Selecting a preview repeats the complete E/L/X sequence. A tap during a hold requests Shy when available. Other taps avoid the previous Wave. A manual action temporarily takes priority over the preview and then returns to the chosen loop. Agent and ambient choices keep their weighted selection, anti-repeat and per-ID cooldowns. The three chat Waves retain 3,500 ms cooldowns. Manual previews can be repeated immediately.
4. Stop clears pending and repeating selections. A switch freezes the sampled phase and eases travel to zero. Use 140–360 ms for preview recovery and 1,000 ms for tea so the cup comes down before either wrist detaches. A subsequent selection replaces the queued target. Pause and hide suspend motion. Switching while paused queues the release until playback resumes with a new frame timestamp. Preview speed changes affect future motion.
5. `CharacterRenderState` and `BoundAction.sampleLayeredMotion` are independent of Compose. A native adapter can map normalized gaze, lid closure, nod, lean and prop controls to its registered parameters. Clamp to the model's declared bounds and convert y once when needed. Keep `resolveCharacterRenderer` gated on a loaded model binding and an available native renderer. The macOS implementation uses the Compose rig. It does not ship a Cubism model or SDK.

### Calibration

- Drive the neck and chest together. Limit the accumulated roll to ±5°, vertical head offset to −5…7 px, horizontal eye travel to ±2.35 px and vertical travel to ±1.2 px. Retain the original iris spacing and keep the fringe above all facial patches. The traced SVG needs its hand-finished smile, nose, pupils and catchlights kept when retracing.
- [Blink](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/features/character/DetailedBlink.kt) uses skin underpaint to cover the original upper lash, one moving lash per eye and the painted closed pose at 91% closure. The sleepy pose starts from its own lower lid aperture.
- Body and skirt meet at row 550. Their horizontal offsets agree at the join. Shear falls to zero at row 758. Everything below stays stationary. The backing extends 1.1 display pixels under both joins to cover partially transparent clip edges at fractional zoom. Rear hair, ribbon and skirt have separate phase lags, sampled analytically to avoid frame-rate-dependent simulation.
- The torso and shoulder underpaint precede the two upper sleeves. The fixed shoulder trim occludes their upper edges. Forearms pass in front of the hair. Cuff buttons keep their source proportions. Folds slide underneath at 0.88–1.20 axial scale. The wrist turns through the clasp, oblique and open poses. Delay the open palm until 74% lift to keep the turning fingertips inside the camera.
- The cup root is (270, 298). Its two local wrist anchors on the registered stage are (212, 334) and (328, 334). Reserve the first and last 40% of the respective transitions for turning and contact. The vessel appears between the closing palms at the lower apron position. Use a single hand silhouette per side and a shared 74 px lift with up to 4 px of settling. Shoulder splay is limited to 28°. The visible tea remains level. No off-screen table or pickup animation is implied.
- Use the same 512 × 512 packed PNG for painted details in both styles. Its stage rectangles are in [DetailedMotion.kt](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/features/character/DetailedMotion.kt). The SVG body, head, iris, fringe, upper sleeves and Wave palms keep their registered vector paths. All runtime files are bundled.

## Recheck on macOS

Run the JVM suites from `AndroidMaiden/` with JDK 21. `LayeredMotionTest` renders the entry, peak, exit and selected in-between poses to `composeApp/build/reports/layered-motion/`. The tests exercise both renderers, planted feet, camera clearance, a held expression during handoff, interruption, pause, speed, stop and recovery. The optional film run samples at 40 ms intervals with an additional sample at action boundaries.

```sh
./gradlew --offline --console=plain :shared:jvmTest :composeApp:jvmTest
AM_MOTION_PROOF=1 ./gradlew --offline --console=plain :composeApp:jvmTest --tests '*LayeredMotionTest'
```

Open **Skills → Theme Matching → 2.5D → Playable**. Under **Idle activities** try **Inspect the tea** with Original and Gentle Smile. Switch to **Etiquette → Wave** during the lift, pause mid-sweep, change the speed, then choose **Core motion → Idle**. Inspect full body and waist up in both styles. The tight avatar crop is for faces. It intentionally excludes lateral hands and the lower torso.
