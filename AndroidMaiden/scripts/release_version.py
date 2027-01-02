"""Synchronize AndroidMaiden stable versions without changing historical release notes."""
import argparse
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
GRADLE = "composeApp/build.gradle.kts"
IOS = "iosApp/Configuration/Config.xcconfig"
ABOUT = "composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/settings/AboutSettings.kt"
VERSION = r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"


def fields(version, code):
    major, minor, patch = version.split(".")
    desktop = f"{max(1, int(major))}.{minor}.{patch}"
    return [
        (GRADLE, f'val releaseName = "{version}"'),
        (GRADLE, f'versionCode = {code}\n'),
        (GRADLE, f'packageVersion = "{desktop}"'),
        (IOS, f'MARKETING_VERSION={version}\n'),
        (IOS, f'CURRENT_PROJECT_VERSION={code}\n'),
        (ABOUT, f'staticCompositionLocalOf {{ "{version}" }}'),
        ("../README.md", f'[v{version} Android APK](https://github.com/1pvq1/AM/releases/tag/{version})'),
    ]


def synchronize(root=ROOT, target=None):
    gradle = (root / GRADLE).read_text()
    versions = re.findall(r'^val releaseName = "(' + VERSION + r')"$', gradle, re.M)
    codes = re.findall(r'^ +versionCode = ([0-9]+)$', gradle, re.M)
    if len(versions) != 1 or len(codes) != 1:
        raise ValueError("Expected one stable releaseName and versionCode")
    current = (versions[0], int(codes[0]))
    target = target or current
    if not re.fullmatch(VERSION, target[0]) or not 1 <= target[1] <= 2100000000:
        raise ValueError("Use X.Y.Z and a valid Android version code")
    if target != current and (target[1] <= current[1] or
                              tuple(map(int, target[0].split("."))) <= tuple(map(int, current[0].split(".")))):
        raise ValueError("Increase both version and build number")
    edits = {}
    for (name, before), (_, after) in zip(fields(*current), fields(*target)):
        path = root / name
        text = edits.get(path) or path.read_text()
        if text.count(before) != 1:
            raise ValueError(f"Check version in {path}: expected {before.strip()}")
        edits[path] = text.replace(before, after)
    if target != current:
        for path, text in edits.items():
            path.write_text(text)
    return target


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--set", nargs=2, metavar=("VERSION", "CODE"))
    args = parser.parse_args(argv)
    try:
        version, code = synchronize(target=(args.set[0], int(args.set[1])) if args.set else None)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    print(f"AndroidMaiden {version} ({code})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
