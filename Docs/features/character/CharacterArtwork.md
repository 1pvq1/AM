# Companion artwork

AM has one character, the Companion. Detailed Illustration is the portrait style. Pixel Art uses the sprite renderer.

Home uses the bundled `am_bit.png` portrait. ThemeMatching and Virtual Chat use the `am_action_*.png` sprite sheets in the shared Compose drawables. The Idle sheet includes frames derived from `am_bit.png` and its closed-eye variant `am_bit_blink.png`.

Each sprite sheet uses four columns of 320 × 448 RGBA cells in row-major playback order. The common ground anchor is (146, 419). Airborne frames lift the pose relative to that anchor. The shared `PixelArtClips` catalog defines the duration of each cell. The bundled action manifest defines the playback stages and neutral anchors. Keep the canvas, eye line, and foot registration consistent when updating the artwork.

## 2D Illustration flipbooks

ThemeMatching’s Illustration option uses 85 still frames from the 23 inspected GIFs in `Private/Artwork/companion/detailed-illustration/2d/flat/motion-library-v001/Previews`. The bundled copies preserve the GIF frame holds, transparency, and 1024 × 1536 stage. The floor anchor is (512, 1432). Each sequence is stored as numbered PNGs in the shared Compose resources under `files/illustration-motion-v001`.

The source manifest maps preview names to action IDs. GIF playback timing can differ slightly from the authoring manifest because the GIF records holds in centiseconds. The runtime manifest uses the GIF holds and the first and last frame boundaries for non-idle stages. The new bindings are available in Virtual Chat through its existing style selection. The source pack is marked `review-required` for local development.

## Pose prompts

The built-in ImageGen editor used AM’s existing portrait as the reference. The common direction was to preserve the green hair and tufts, cream headband, dark dress, apron cross, brown shoes, and existing pixel-art palette. For each action sheet, the prompt requested four full-body poses in isolated transparent quadrants with consistent proportions and no lettering or scenery.

- **Idle** lifts the shoulders, neckline, and folded hands by one pixel-art step while keeping the hair, hips, and shoes registered. The existing closed-eye frame supplies the blink.
- **Walk** alternates planted and passing steps. A separate passing-pose edit raises the viewer-right knee while the viewer-left foot supports the character.
- **Run** shows pumping arms, split airborne strides, and tucked knees.
- **Wave** raises the hand from shoulder height and alternates the palm inward and outward while the feet stay planted.
- **Jump** shows anticipation, push-off, tucked apex, and a bent-knee landing.
- **Sleep** lowers into a seated doze, alternates a closed-eye inhale and exhale, and ends with a waking pose.

## Detailed Illustration rig

The [L1 and L2 motion catalog](LayeredMotion.md) records the current playback limits, preview-only actions and deferred transitions. The [motion v001 pack](../../../Private/Artwork/companion/detailed-illustration/2-5d/registered-layers/motion-v001/README.md) contains the registered grip, joint repairs, ribbon layers and motion proofs.

The `am_detailed_*.png` layers share a 512 × 1024 transparent stage. The ground anchor is (263, 993) and the neck pivot is (275, 215). The head contains the open eye whites and lash contours, with separate layers for the irises and closed lids. Rear hair sits behind the body, and fringe moves over the face. Compose applies pointer tracking and animation to the registered layers.

The source is FineArts `CHR-PIXEL-MAID-001`, `representations/2d/appearance/style-studies/authoring/panel-crops/v001/CHR-PIXEL-MAID-001--style-studies--detailed-illustration--v001.png`. Its SHA-256 is `5e768c4170c68591f1328e8c94a9b93bdee6976d46f434dea787ba48178956eb`. The adjacent `panels.json` records `review-required`. The derived assets are for local development. External distribution requires artwork clearance.

### Illustration edit prompts

The built-in ImageGen editor used the FineArts image and its transparent derivatives as references. The edits preserved the full-body framing, hair and clothing details, proportions, and colors.

- **Rest** removes the opaque background and keeps the thin hair strands and gaps around them, with both hands held together.
- **Wave** keeps the figure registered and raises the arm on the viewer’s right with an open palm beside the face and a separate cuff for articulation.
- **Face** moves aside the bangs to expose the forehead and temples and closes the eyes on the existing eye line.
- **Eye whites** removes the irises and pupils inside the open eyes while keeping the lash contours and natural shadows.
- **Wave underpaint** removes the lifted forearm and hand and fills the hair behind them. The trim, shoulder, and opposite hand guide registration.

The edits were aligned, masked, and packed into the shared canvas. The eyes, head, front and rear hair, torso, and waving arm pieces overlap at the joints so that small motion does not reveal open seams.

## Interactive SVG illustration

Choose **2.5D → Detailed Illustration (SVG)** in ThemeMatching or **Detailed Illustration (SVG)** in Virtual Chat. Both illustration renderers use the same gaze, blink, breathing, wave, reply nod, and zoom controls. ThemeMatching also exposes action selection, playback speed, and pause.

The [editable SVG rig](../../../AndroidMaiden/composeApp/src/commonMain/composeResources/files/detailed-avatar.svg) traces the raster layers into paths on the same 512 × 1024 canvas. Open it in a vector editor to edit shape and fill. Keep the named layer groups and canvas registration so Compose can move the parts with the existing pivots. The bundled format uses flat named groups, solid hexadecimal fills, SVG path commands, and optional path translations. The blink and wave groups are hidden in a static SVG viewer. The app shows them when the animation calls for them.

To regenerate the vector paths from the PNG rig, run [trace-detailed-avatar.py](../../../AndroidMaiden/scripts/trace-detailed-avatar.py) with Python, Pillow, and [VTracer 0.6.15](https://github.com/visioncortex/vtracer). A full trace loses the eight hand-drawn `neutral-*` paths. Preserve and restore those paths in the head and iris groups before rebuilding. The two renderers share a packed PNG for the timed expressions, partial lid backing, garment repairs, cuffs and tea grip. Re-export that atlas when updating these details.

### Articulated Wave

Theme Matching and Virtual Chat offer a left-hand wave, a right-hand wave, and a two-handed wave in both 2.5D styles. Hand names are anatomical. Taps alternate among available Wave variants and chat greetings use the action director’s weighted selection. The clasped pose starts and ends every variant. Each clip spends 300 ms lifting, 640 ms sweeping, and 300 ms lowering the arms.

The shared Wave underpaint retains the original skirt, hem, and shoes. Each arm has an upper sleeve, two cuff angles, and resting, turning, and open hand cutouts. The forearm files share an art-space elbow at (256, 360), and the hands share an art-space wrist at (256, 240). The renderer places these art pivots on the sampled joints under the torso’s transform. Both arms move together for the two-handed greeting.

The local [Wave v002 art pack](../../../Private/Artwork/companion/detailed-illustration/2-5d/registered-layers/wave-v002/README.md) holds the ImageGen source plates, editable OpenRaster master, pivot registrations, and three timed previews. Use `trace-detailed-avatar.py --wave-only` after exporting revised cutouts to preserve the registered neutral SVG groups.

### Expression history

The original nose-based fit widened eye spacing relative to the neutral rig. Both held and timed expressions use the corrected [per-eye registrations](../../../Private/Artwork/companion/detailed-illustration/2-5d/registered-layers/expressions-v001/EyeRegistration.md). Keep the 52.3 px center spacing and the painted differences in aperture height.

## Local authoring workspace

Private authoring materials are organized by style and then by medium under `Private/Artwork/companion/`. Use the [local artwork index](../../../Private/Artwork/README.md) for authoring packs and the [pipeline](../../../Private/Artwork/Skills/ART_PIPELINE_CORE.md) to choose the applicable strategy. AM builds use the bundled Compose resources.

### Modular Detailed Illustration pack

The [modular A-pose manifest](../../../Private/Artwork/companion/detailed-illustration/2-5d/registered-layers/modular-v001/issue/asset_manifest.json) describes 52 aligned RGBA layers on a 2048 × 2048 canvas. The stage center is x=1024 and the sole row is y=1888. Left and right are anatomical. The default composite is `preview_composite.png` beside the manifest.

Layer paths are relative to the manifest. Draw the default set in ascending `zIndex`. Each layer inherits its `parentModule` transform. Use the module pivots for skeletal transforms and the layer pivots for local effects, such as collar ribbon sway. Both point types use normalized top-left coordinates. Skin and cloth share upper-arm and forearm modules, and the five poses for each hand share its wrist pivot. Select one variant per slot. The three `Open` mouth layers belong to one variant and composite together.

Clip translated irises and highlights to their individual sclera shapes. Keep the headband root pinned if deforming the center fringe. The default torso outfit contains the stockings and shoes, and the independent frill overlaps the skirt. Props are in stage coordinates with grip sockets named for the participating hands. For motions that bring a hand in front of the face, promote that hand and its cuff in the pose's draw order. For held props, place gripping fingers over the handle or page edge as needed.

This pack uses the FineArts Detailed Illustration as the style source and the registered front turnaround as the pose source. The built-in ImageGen tool supplied four working plates. Their SHA-256 hashes are in the manifest. The art remains `review-required` and is stored outside the app's packaged resources.

- **Body plate** used a pose-locked front A-pose with a featureless head and a fitted, skin-tone leotard. It supplies painted body detail beneath the costume.
- **Head plate** isolated the front head and neck, removed hair, eyes, brows, lips, and clothing, and completed the forehead and temples with the illustration's skin palette.
- **Hand plate** used one 2 × 2 sheet with matching wrist direction, scale, and ink weight. It contains a cup grip, book support, skirt pinch, and bent fingers for a chin rest. The opposite hand variants mirror those painted poses and are placed at their own wrist registration.
- **Prop plate** pairs a standalone porcelain teacup with a moss-green open book spaced apart on transparent alpha. Both use the illustration's muted palette and soft cel shading.

Run `python3 scripts/verify-modular-avatar.py --proof-dir /tmp/pixel-maid-rig-proof` from AndroidMaiden with Pillow 10.0 or newer. The verifier checks the manifest, layer format, wrist and sleeve bindings, neutral reconstruction, and alpha coverage at 28 joint-angle samples. The optional proof directory contains edge comparisons, joint sweeps, and pose studies for visual review.

## Detailed Illustration motion studies

The [motion library](../../../Private/Artwork/companion/detailed-illustration/2d/flat/motion-library-v001/README.md) records the original 34 catalog actions and links to the available registered poses and GIF previews. It uses the original Detailed Illustration as the identity reference. The working master retains the established hair, costume, face, iris, and blink layers. Larger gestures use whole painted key poses to show the intended sleeve, finger, skirt, and hair overlaps. The five small expression overlays reuse the master head and draw under its fringe.

The original teacup and open book layers are in the modular pack. The motion manifest records how the poses use their prop states.

## Modeling turnaround

The [four-view turnaround](../../../Private/Artwork/companion/detailed-illustration/master/turnarounds/pixel-maid-turnaround-v001.png) uses the Detailed Illustration source above. It is a 2016 × 864 RGBA PNG in front, left profile, right profile, and back order. Transparent padding sets the canvas to exact 21:9. The four visible soles share row 824, measured from the top with zero-based indexing. The rear hair and apron tie were inferred from the front reference.


Revision v002 shows the rear edge of each hand with the palms toward the thighs and thumbs occluded. The two edited hands were fitted to the original wrists. The views retain the original scale and ground line. The [master index](../../../Private/Artwork/companion/detailed-illustration/master/README.md) links to the review variants and other turnaround studies.

### Rear-hand correction prompt

The built-in ImageGen editor used a paired crop of both wrists from the original back view.

```text
Precision illustration correction on the supplied paired wrist-and-hand crop from the back of a maid's neutral A-pose. Keep both crops, orientation, mirrored angles, sleeve, ivory cuffs, existing wrist attachments, overall hand lengths, line style, palette and the true transparent negative space. Redraw just the skin below each cuff, as an anatomically rear-facing selection. This camera is behind the wearer. Each palm faces inward toward her own thigh and is entirely occluded. The radial/thumb side is the far side, toward the front of the wearer. It does not protrude or show at all in these two rear views. The ulnar side, base of the little finger, and a narrow dorsal surface are what we see. Draw a slim relaxed taper, gently touching parallel fingers with an uninterrupted contour near the thumb, plain back-of-hand skin and small nail indications at the distal ends where visible. Match the original wrist widths and finger-down diagonals. Use a clean actual transparent alpha cutout, no colored fringe or background, no text or new pieces. Preserve the given two-panel framing and aspect ratio.
```

### ImageGen prompt

The built-in ImageGen tool used the FineArts Detailed Illustration as its character reference.

```text
Use case: stylized-concept. Deliver a professional orthographic modeling turnaround of the adult Pixel Maid in the reference image. The reference specifies character design only. Preserve her brown eyes, long dark-green hair and two swept tufts, ivory ruffled maid headband, black puff-sleeved dress, lace collar and black bow, ivory cuffs and full lace apron, dark tights and brown Mary Janes. Keep the same person, construction, palette, garment lengths, accessories, and proportions in every view. Infer a consistent back construction with the apron tied at the waist, and keep the long hair behind the arms so the pose reads.

Canvas: one 21:9 horizontal transparent RGBA PNG, ideally 2688 × 1152. Four equally spaced full-body views in exactly this left-to-right order: FRONT straight on, LEFT SIDE seen from her own left with nose pointing screen left, RIGHT SIDE seen from her own right with nose pointing screen right, BACK exactly 180 degrees with face completely hidden. Strict orthographic projection at the same scale and camera height, no three-quarter angles or foreshortening. Use one imaginary baseline for every sole and align crown, shoulders, hips, skirt hem and knees across views. Show all hair tips, hands and shoes with generous transparent clearance at the top, sides and between silhouettes.

Pose: identical neutral A-pose in every projection, squared level shoulders and hips, both arms straight and relaxed 30 degrees out from the torso in the frontal plane, palms facing inward toward her thighs, fingers relaxed and straight, legs straight and slightly apart with feet pointed forward. Profile projections must faithfully look like side views of that A-pose, with near and far limbs aligned in depth. Keep the neutral A-pose, including the visible gaps between forearms and body in both front and back.

Finish: clean linework, faithful flat material colors, even shadowless studio lighting with no cast shadow, no highlights that suggest directional lighting, crisp uncluttered edges. Genuine transparent exterior and transparent spaces between limbs and clothing. No checkerboard paint, background color, silhouette overlap, ground or shadow, captions, text, grid, rules, labels, or watermarks.
```
