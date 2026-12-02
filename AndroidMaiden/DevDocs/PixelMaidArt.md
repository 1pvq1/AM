# Pixel Maid artwork

Home uses the bundled `am_bit.png` portrait. ThemeMatching and Virtual Chat use the `am_action_*.png` sprite sheets in the shared Compose drawables. The Idle sheet includes frames derived from `am_bit.png` and its closed-eye variant `am_bit_blink.png`.

Each sprite sheet uses four columns of 320 × 448 RGBA cells in row-major playback order. The common ground anchor is (146, 419). Airborne frames lift the pose relative to that anchor. The shared `PixelArtClips` catalog defines the duration of each cell. The bundled action manifest defines the playback stages and neutral anchors. Keep the canvas, eye line, and foot registration consistent when updating the artwork.

## Pose prompts

The built-in ImageGen editor used AM’s existing portrait as the reference. The common direction was to preserve the green hair and tufts, cream headband, dark dress, apron cross, brown shoes, and existing pixel-art palette. For each action sheet, the prompt requested four full-body poses in isolated transparent quadrants with consistent proportions and no lettering or scenery.

- **Idle** lifts the shoulders, neckline, and folded hands by one pixel-art step while keeping the hair, hips, and shoes registered. The existing closed-eye frame supplies the blink.
- **Walk** alternates planted and passing steps. A separate passing-pose edit raises the viewer-right knee while the viewer-left foot supports the character.
- **Run** shows pumping arms, split airborne strides, and tucked knees.
- **Wave** raises the hand from shoulder height and alternates the palm inward and outward while the feet stay planted.
- **Jump** shows anticipation, push-off, tucked apex, and a bent-knee landing.
- **Sleep** lowers into a seated doze, alternates a closed-eye inhale and exhale, and ends with a waking pose.

## Detailed Illustration rig

The `am_detailed_*.png` layers in the shared Compose drawables use a common 512 × 1024 transparent canvas. The ground anchor is (263, 993), the neck pivot is (275, 215), and the two Wave pivots are the elbow (357, 342) and wrist (383, 238). The rest and Wave bodies share the same skirt and legs. The head contains the open eye whites and lash contours, with separate layers for the irises and closed lids. The rear hair is behind the body, while the fringe moves over the face. Compose applies pointer tracking and animation to the registered layers.

The source is FineArts `CHR-PIXEL-MAID-001`, `appearance/style-studies/authoring/panel-crops/v001/CHR-PIXEL-MAID-001--style-studies--detailed-illustration--v001.png`. Its SHA-256 is `5e768c4170c68591f1328e8c94a9b93bdee6976d46f434dea787ba48178956eb`. The adjacent `panels.json` records `review-required`. The derived assets are for local development. External distribution requires artwork clearance.

### Illustration edit prompts

The built-in ImageGen editor used the FineArts image and its transparent derivatives as references. The edits preserved the full-body framing, hair and clothing details, proportions, and colors.

- **Rest** removes the opaque background and keeps the thin hair strands and gaps around them, with both hands held together.
- **Wave** keeps the figure registered and raises the arm on the viewer’s right with an open palm beside the face and a separate cuff for articulation.
- **Face** moves aside the bangs to expose the forehead and temples and closes the eyes on the existing eye line.
- **Eye whites** removes the irises and pupils inside the open eyes while keeping the lash contours and natural shadows.
- **Wave underpaint** removes the lifted forearm and hand and fills the hair behind them. The trim, shoulder, and opposite hand guide registration.

The edits were aligned, masked, and packed into the shared canvas. The eyes, head, front and rear hair, torso, and waving arm pieces overlap at the joints so that small motion does not reveal open seams.

## Interactive SVG illustration

Choose **2.5D → SVG Illustration** in ThemeMatching or **SVG Illustration** in Virtual Chat. The two illustration styles use the same gaze, blink, breathing, wave, reply nod, and zoom controls. ThemeMatching also exposes action selection, playback speed, and pause.

The [editable SVG rig](../composeApp/src/commonMain/composeResources/files/detailed-avatar.svg) traces the nine raster layers into paths on the same 512 × 1024 canvas. Open it in a vector editor to edit shape and fill. Keep the named layer groups and canvas registration so Compose can move the parts with the existing pivots. The bundled format uses flat named groups, solid hexadecimal fills, SVG path commands, and optional path translations. The blink and wave groups are hidden in a static SVG viewer. The app shows them when the animation calls for them.

To regenerate the vector paths from the PNG rig, run [trace-detailed-avatar.py](../scripts/trace-detailed-avatar.py) with Python, Pillow, and [VTracer 0.6.12](https://github.com/visioncortex/vtracer). Rebuild AM to see edits to the bundled SVG.

## Modeling turnaround

The [four-view turnaround](artwork/pixel-maid-turnaround-v001.png) uses the Detailed Illustration source above. It is a 2016 × 864 RGBA PNG in front, left profile, right profile, and back order. Transparent padding sets the canvas to exact 21:9. The four visible soles share row 824, measured from the top with zero-based indexing. The rear hair and apron tie were inferred from the front reference.


Revision v002 shows the rear edge of each hand with the palms toward the thighs and thumbs occluded. The two edited hands were fitted to the original wrists. The views retain the original scale and ground line. [Transparent turnaround](artwork/pixel-maid-turnaround-v002.png) · [Neutral-gray turnaround](artwork/pixel-maid-turnaround-neutral-gray-v002.png) · [Rear view](artwork/pixel-maid-back-v002.png)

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
