"""Trace the registered PNG layers into the editable, bundled SVG rig.

Run with Pillow and vtracer==0.6.12 installed in the authoring environment.
"""

from pathlib import Path
from tempfile import TemporaryDirectory
from xml.etree import ElementTree as ET

from PIL import Image
import vtracer


RESOURCES = Path(__file__).resolve().parents[1] / "composeApp/src/commonMain/composeResources"
LAYERS = (
    ("back-hair", "back_hair", False),
    ("body", "body", False),
    ("wave-body", "wave_body", True),
    ("head", "head", False),
    ("irises", "irises", False),
    ("blink", "blink", True),
    ("fringe", "fringe", False),
    ("wave-sleeve", "wave_sleeve", True),
    ("wave-hand", "wave_hand", True),
)


def main():
    svg = ET.Element(
        "svg",
        xmlns="http://www.w3.org/2000/svg",
        viewBox="0 0 512 1024",
        width="512",
        height="1024",
    )
    ET.SubElement(svg, "title").text = "Pixel Maid SVG rig"
    with TemporaryDirectory() as folder:
        png = Path(folder) / "layer.png"
        vector = Path(folder) / "layer.svg"
        for name, filename, alternate_pose in LAYERS:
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

    output = RESOURCES / "files" / "detailed-avatar.svg"
    output.parent.mkdir(parents=True, exist_ok=True)
    ET.indent(svg)
    ET.ElementTree(svg).write(output, encoding="utf-8", xml_declaration=True)


if __name__ == "__main__":
    main()
