"""Trace the registered PNG layers into the editable, bundled SVG rig.

Run with Pillow and vtracer==0.6.15 installed in the authoring environment.
"""

from argparse import ArgumentParser
from pathlib import Path
from tempfile import TemporaryDirectory
from xml.etree import ElementTree as ET

from PIL import Image
import vtracer


RESOURCES = Path(__file__).resolve().parents[1] / "composeApp/src/commonMain/composeResources"
LAYERS = (
    ("back-hair", "back_hair", False),
    ("body", "body", False),
    ("head", "head", False),
    ("irises", "irises", False),
    ("blink", "blink", True),
    ("fringe", "fringe", False),
)

WAVE_LAYERS = (("wave-v2-base", "wave_v2_base", True),) + tuple(
    (f"wave-v2-{side}-{part}", f"wave_v2_{side}_{part.replace('-', '_')}", True)
    for side in ("right", "left")
    for part in ("upper", "forearm-rest", "forearm-raised", "hand-rest", "hand-turn", "hand-open")
)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--wave-only", action="store_true", help="Reuse the registered neutral SVG groups.")
    options = parser.parse_args()
    output = RESOURCES / "files" / "detailed-avatar.svg"
    svg = ET.Element(
        "svg",
        xmlns="http://www.w3.org/2000/svg",
        viewBox="0 0 512 1024",
        width="512",
        height="1024",
    )
    ET.SubElement(svg, "title").text = "Companion SVG rig"
    if options.wave_only:
        # The renderer uses flat named groups. Copy the existing paths and attributes.
        source = ET.parse(output).getroot()
        existing = {group.get("id"): group for group in source if group.tag.endswith("}g")}
        for name, _, _ in LAYERS:
            group = existing[name]
            target = ET.SubElement(svg, "g", group.attrib)
            for path in group:
                ET.SubElement(target, "path", path.attrib)
    with TemporaryDirectory() as folder:
        png = Path(folder) / "layer.png"
        vector = Path(folder) / "layer.svg"
        for name, filename, alternate_pose in (WAVE_LAYERS if options.wave_only else LAYERS + WAVE_LAYERS):
            with Image.open(RESOURCES / "drawable" / f"am_detailed_{filename}.png") as bitmap:
                assert bitmap.mode == "RGBA" and bitmap.size == (512, 1024)
                bitmap.putalpha(bitmap.getchannel("A").point(lambda value: 255 if value >= 64 else 0))
                bitmap.save(png)
            vtracer.convert_image_to_svg_py(
                str(png), str(vector), hierarchical="stacked", mode="spline", filter_speckle=5,
                color_precision=5, layer_difference=18, corner_threshold=55,
                length_threshold=4.0, splice_threshold=40, path_precision=2,
            )
            group = ET.SubElement(svg, "g", id=name)
            if alternate_pose:
                group.set("display", "none")
            for path in ET.parse(vector).getroot():
                assert path.tag.endswith("}path")
                ET.SubElement(group, "path", path.attrib)

    output.parent.mkdir(parents=True, exist_ok=True)
    ET.indent(svg)
    ET.ElementTree(svg).write(output, encoding="utf-8", xml_declaration=True)


if __name__ == "__main__":
    main()
