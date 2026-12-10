"""Verify the modular illustration pack and optionally render its rig checks with Pillow."""

import argparse
import json
import math
from collections import Counter
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw

CANVAS = 2048
TEST_SIZE = 704
SIDES = ("L", "R")
ANGLES = (0, 45, 90, 135)
HANDS = ("Relaxed", "HoldCup", "HoldBook", "PinchSkirt", "ChinRest")
MOUTHS = ("NeutralSmile", "SoftOpen_Blow", "HappyArch", "Pout",
          "Open_UpperLip", "Open_Interior", "Open_Tongue")
EYES = ("Sclera", "Iris", "Highlight", "Lash_Upper", "Lash_Lower")


def expected_paths():
    names = {
        "01_Hair_Back", "01_Ribbon_Back", "02_Torso_Base",
        "03_Outfit_Default_Torso", "03_Outfit_Default_CollarRibbon",
        "03_Outfit_Default_SkirtFrill", "04_Head_Base", "04_Face_Blush",
        "05_Hair_Front_Center", "05_Hair_Front_SideL", "05_Hair_Front_SideR",
        "06_Prop_PorcelainTeacup", "06_Prop_OpenBook",
    }
    for side in SIDES:
        names.update((f"02_Arm_{side}_Upper", f"02_Arm_{side}_Fore",
                      f"03_Outfit_Default_Sleeve_{side}_Upper",
                      f"03_Outfit_Default_Sleeve_{side}_Fore",
                      f"04_Eyebrow_{side}", f"05_Hair_Side_{side}"))
        names.update(f"02_Hand_{side}_Variants/Hand_{pose}" for pose in HANDS)
        names.update(f"04_Eye_{side}/Eye_{part}" for part in EYES)
    names.update(f"04_Mouth_Variants/Mouth_{pose}" for pose in MOUTHS)
    return {name + ".png" for name in names}


def pixel(point, scale=TEST_SIZE):
    return tuple(value * scale for value in point)


def point_is_normalized(point):
    return len(point) == 2 and all(0 <= value <= 1 for value in point)


def read_pack(pack):
    manifest = json.loads((pack / "asset_manifest.json").read_text())
    layers = manifest["layers"]
    modules = manifest["modules"]
    assert set(layers) == expected_paths() and len(layers) == 52
    assert {p.relative_to(pack).as_posix() for p in pack.rglob("*.png")} == {
        *layers, "preview_composite.png"
    }
    assert sorted(row["zIndex"] for row in layers.values()) == list(range(52))
    ordered = sorted(layers, key=lambda path: layers[path]["zIndex"])
    assert [path[:2] for path in ordered] == sorted(path[:2] for path in ordered)
    variants = Counter()
    preview = Image.new("RGBA", (CANVAS, CANVAS))
    proofs = {}
    for path in ordered:
        row = layers[path]
        assert row["parentModule"] in modules and point_is_normalized(row["pivotPoint"]), path
        assert row["physicsGroup"] in {"Hair", "Ribbon", "EyeHighlight", "None"}, path
        if row["defaultVisible"] and "variantGroup" in row:
            variants[row["variantGroup"]] += 1
        with Image.open(pack / path) as image:
            assert image.mode == "RGBA" and image.size == preview.size, path
            alpha = image.getchannel("A")
            low, high = alpha.getextrema()
            assert low == 0 and high > 0 and alpha.getbbox(), path
            if row["defaultVisible"]:
                preview.alpha_composite(image)
            proofs[path] = image.resize((TEST_SIZE, TEST_SIZE), Image.Resampling.LANCZOS)

    assert variants == {"Hand_L": 1, "Hand_R": 1, "Mouth": 1}
    assert preview.getbbox()[3] == manifest["canvas"]["groundY"] + 1
    with Image.open(pack / "preview_composite.png") as exported:
        assert ImageChops.difference(preview, exported).getbbox(alpha_only=False) is None

    for side in SIDES:
        for short, name in (("Upper", "UpperArm"), ("Fore", "ForeArm")):
            sleeve = layers[f"03_Outfit_Default_Sleeve_{side}_{short}.png"]
            body = layers[f"02_Arm_{side}_{short}.png"]
            assert sleeve["parentModule"] == body["parentModule"] == f"{name}_{side}"
            assert sleeve["pivotPoint"] == body["pivotPoint"] == modules[f"{name}_{side}"]["pivotPoint"]
        for variant in HANDS:
            hand = layers[f"02_Hand_{side}_Variants/Hand_{variant}.png"]
            assert hand["parentModule"] == f"Hand_{side}"
            assert hand["pivotPoint"] == modules[f"Hand_{side}"]["pivotPoint"]
    for name, count in (("PorcelainTeacup", 1), ("OpenBook", 2)):
        sockets = layers[f"06_Prop_{name}.png"]["gripSockets"]
        assert len(sockets) == count and all(point_is_normalized(p) for p in sockets.values())
    return manifest, ordered, proofs, preview


def shifted(image, x, y):
    result = Image.new("RGBA", image.size)
    result.paste(image, (round(x), round(y)))
    return result


def rotate(image, pivot, degrees):
    return image.rotate(-degrees, center=pivot, resample=Image.Resampling.BICUBIC)


def rotate_point(point, pivot, degrees):
    x, y = point[0] - pivot[0], point[1] - pivot[1]
    angle = math.radians(degrees)
    return (pivot[0] + math.cos(angle)*x - math.sin(angle)*y,
            pivot[1] + math.sin(angle)*x + math.cos(angle)*y)


def joint_proof(manifest, images):
    # Test the actual alpha of the rotating child alongside the stationary parent.
    pairs = {"Neck": ("02_Torso_Base.png", "04_Head_Base.png")}
    for side in SIDES:
        pairs[f"Shoulder_{side}"] = ("02_Torso_Base.png", f"02_Arm_{side}_Upper.png")
        pairs[f"Elbow_{side}"] = (f"03_Outfit_Default_Sleeve_{side}_Upper.png",
                                  f"03_Outfit_Default_Sleeve_{side}_Fore.png")
        pairs[f"Wrist_{side}"] = (f"03_Outfit_Default_Sleeve_{side}_Fore.png",
                                  f"02_Hand_{side}_Variants/Hand_Relaxed.png")
    board = Image.new("RGB", (530, 94*len(pairs)), "#808080")
    labels = ImageDraw.Draw(board)
    misses = []
    for row, (name, pair) in enumerate(pairs.items()):
        joint = manifest["joints"][name]
        assert 0.15 <= joint["overlapPx"] / joint["baseWidthPx"] <= 0.20, name
        x, y = point = pixel(joint["point"])
        radius = joint["overlapPx"] * TEST_SIZE / CANVAS / 2
        samples = [(round(x), round(y))]
        samples.extend(
            (round(x + radius * math.cos(i * math.pi / 4)),
             round(y + radius * math.sin(i * math.pi / 4)))
            for i in range(8)
        )
        labels.text((6, 94*row+36), name, fill="white")
        for col, degrees in enumerate(ANGLES):
            local = rotate(images[pair[1]], point, degrees if name.endswith("_L") else -degrees)
            parent = images[pair[0]]
            composite = Image.alpha_composite(parent, local)
            if any(
                min(parent.getpixel(p)[3], local.getpixel(p)[3]) < 175
                or composite.getpixel(p)[3] < 235
                for p in samples
            ):
                misses.append(f"{name} at {degrees} degrees")
            tile = composite.crop((round(x)-38, round(y)-38, round(x)+38, round(y)+38))
            pos = (99+107*col, 94*row+16)
            board.paste(tile, pos, tile)
            labels.text((pos[0], pos[1]-12), f"{degrees} deg", fill="white")
    assert not misses, f"Insufficient joint overlap: {', '.join(misses)}"
    return board


def point_sub(a, b):
    return a[0]-b[0], a[1]-b[1]


def angle(v):
    return math.degrees(math.atan2(v[1], v[0]))


def stage_point(x, y):
    return x*TEST_SIZE/CANVAS, y*TEST_SIZE/CANVAS


def solve_arm(shoulder, elbow, wrist, target, side):
    """Return additive upper and forearm angles for the actor's front-facing limb."""
    upper_rest = point_sub(elbow, shoulder)
    lower_rest = point_sub(wrist, elbow)
    a, b = math.hypot(*upper_rest), math.hypot(*lower_rest)
    delta = point_sub(target, shoulder)
    distance = min(a+b-.01, max(abs(a-b)+.01, math.hypot(*delta)))
    cosine = (distance*distance-a*a-b*b)/(2*a*b)
    bend = math.acos(cosine) * (-1 if side == "R" else 1)
    heading = math.radians(angle(delta))-math.atan2(b*math.sin(bend), a+b*math.cos(bend))
    upper = math.degrees(heading)-angle(upper_rest)
    fore = math.degrees(heading+bend)-angle(lower_rest)-upper
    return upper, fore


def pose_image(manifest, order, images, hands=None, prop=None, face=None, gaze=False):
    hands = hands or {}
    layers, modules = manifest["layers"], manifest["modules"]
    angle_set = {}
    for side, (variant, contact, hand_angle) in hands.items():
        if variant == "Relaxed":
            continue
        shoulder, elbow, wrist = (
            pixel(modules[f"{module}_{side}"]["pivotPoint"])
            for module in ("UpperArm", "ForeArm", "Hand")
        )
        hand_layer = layers[f"02_Hand_{side}_Variants/Hand_{variant}.png"]
        grip = rotate_point(pixel(hand_layer["gripPoint"]), wrist, hand_angle)
        destination = point_sub(contact, point_sub(grip, wrist))
        upper, fore = solve_arm(shoulder, elbow, wrist, destination, side)
        angle_set[side] = (shoulder, elbow, wrist, upper, fore, hand_angle)
    result = Image.new("RGBA", (TEST_SIZE, TEST_SIZE))
    foreground = []
    for name in order:
        row = layers[name]
        slot = row.get("variantGroup")
        if slot == "Mouth" and face:
            enabled = row["variant"] == face
        elif slot in ("Hand_L", "Hand_R"):
            enabled = row["variant"] == hands.get(slot[-1], ("Relaxed",))[0]
        else:
            enabled = row["defaultVisible"] or name == prop
        if not enabled:
            continue
        image = images[name]
        module = row["parentModule"]
        body_part, _, side = module.partition("_")
        if side in angle_set and body_part in ("UpperArm", "ForeArm", "Hand"):
            shoulder, elbow, wrist, upper, fore, hand_angle = angle_set[side]
            if body_part == "Hand":
                image = rotate(image, wrist, hand_angle-upper-fore)
            if body_part != "UpperArm":
                image = rotate(image, elbow, fore)
            image = rotate(image, shoulder, upper)
        if gaze and name.endswith(("Eye_Iris.png", "Eye_Highlight.png")):
            image = shifted(image, 3, -1)
            sclera = images[name.rsplit("/", 1)[0] + "/Eye_Sclera.png"].getchannel("A")
            image.putalpha(ImageChops.multiply(image.getchannel("A"), sclera))
        if gaze and name.startswith("05_Hair_"):
            image = shifted(image, 4, 2)
        # The reaching hand passes in front of the prop or face in these pose studies.
        if body_part == "Hand" and (prop or hands.get(side, ("",))[0] == "ChinRest"):
            foreground.append(image)
        else:
            result.alpha_composite(image)
    for image in foreground:
        result.alpha_composite(image)
    return result


def pose_proof(manifest, order, images, preview):
    teacup, book = (f"06_Prop_{name}.png" for name in ("PorcelainTeacup", "OpenBook"))
    layers = manifest["layers"]
    cup_socket = layers[teacup]["gripSockets"]
    book_sockets = layers[book]["gripSockets"]
    poses = [
        ("Neutral", preview.resize((TEST_SIZE, TEST_SIZE))),
        ("Tea", pose_image(manifest, order, images,
            {"L": ("HoldCup", pixel(cup_socket["L"]), -126)}, teacup, "SoftOpen_Blow")),
        ("Book", pose_image(manifest, order, images,
            {side: ("HoldBook", pixel(book_sockets[side]), 105 if side == "R" else -105)
             for side in SIDES}, book)),
        ("Curtsy grip", pose_image(manifest, order, images,
            {"L": ("PinchSkirt", stage_point(1280, 1080), 38),
             "R": ("PinchSkirt", stage_point(768, 1080), -38)})),
        ("Chin rest", pose_image(manifest, order, images,
            {"L": ("ChinRest", stage_point(1058, 462), -145)})),
        ("Gaze + hair", pose_image(manifest, order, images, gaze=True)),
    ]
    board = Image.new("RGB", (220*len(poses), 408), "#808080")
    labels = ImageDraw.Draw(board)
    for col, (name, pose) in enumerate(poses):
        tile = pose.crop((154, 25, 550, 660)).resize((217, 352), Image.Resampling.LANCZOS)
        board.paste(tile, (col*220, 33), tile)
        labels.text((col*220+12, 12), name, fill="white")
    return board


def edge_proof(preview):
    tile = preview.crop((580, 90, 1468, 1918))
    tile.thumbnail((225, 463), Image.Resampling.LANCZOS)
    board = Image.new("RGB", (tile.width*3, tile.height))
    for i, text in enumerate(("#f4f0ea", "#808080", "#202126")):
        panel = Image.new("RGB", tile.size, text)
        panel.paste(tile, (0, 0), tile)
        board.paste(panel, (i*tile.width, 0))
    return board


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    repo_root = Path(__file__).resolve().parents[2]
    default_pack = (
        repo_root / "Private/Artwork/companion/detailed-illustration"
        / "2-5d/registered-layers/modular-v001/issue"
    )
    parser.add_argument("pack", type=Path, nargs="?", default=default_pack,
                        help="Directory containing the modular manifest and layers")
    parser.add_argument("--proof-dir", type=Path, help="Optional destination for review images")
    args = parser.parse_args()
    if not (args.pack / "asset_manifest.json").is_file():
        parser.error(f"No modular asset_manifest.json in {args.pack}. Pass the pack directory as an argument.")
    manifest, order, images, preview = read_pack(args.pack)
    joints = joint_proof(manifest, images)
    if args.proof_dir:
        args.proof_dir.mkdir(parents=True, exist_ok=True)
        joints.save(args.proof_dir / "joints.png")
        pose_proof(manifest, order, images, preview).save(args.proof_dir / "poses.png")
        edge_proof(preview).save(args.proof_dir / "edges.png")
    print(f"Verified {len(order)} layers, manifest composite, and 28 joint angle samples.")


if __name__ == "__main__":
    main()
