"""Prepare a signed APK locally or publish the exact verified commit to GitHub."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

from release_version import ROOT, synchronize

REPO = "1pvq1/AM"
PACKAGE = "com.example.androidmaiden"
# The certificate on the published 0.3.4 APK. Only change with a reviewed key migration.
CERT = "0863eb614de614690109179569da1fc8da8ae5954257012c3fad81ec16136525"
ABIS = {"arm64-v8a": 183, "x86_64": 62}
OUTPUT = ROOT / "composeApp/build/outputs/apk/release"


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def read(*args):
    return subprocess.check_output(args, cwd=ROOT, text=True).strip()


def run(*args):
    subprocess.run(args, cwd=ROOT, check=True)


def revision():
    require(not read("git", "status", "--porcelain"), "Commit or set aside pending changes first")
    return read("git", "rev-parse", "HEAD")


def digest(path):
    sha = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            sha.update(block)
    return sha.hexdigest()


def verify(apk, version, code):
    result = read("apksigner", "verify", "--verbose", "--print-certs", apk)
    require("Number of signers: 1" in result and
            f"Signer #1 certificate SHA-256 digest: {CERT}" in result and
            all(re.search(f"Verified using v{v} scheme .*: true", result) for v in (2, 3)),
            "Unexpected certificate or missing v2/v3 signature")
    run("zipalign", "-c", "-P", "16", "4", apk)
    manifest = read("aapt", "dump", "badging", apk)
    require(f"package: name='{PACKAGE}' versionCode='{code}' versionName='{version}'" in manifest
            and "application-debuggable" not in manifest, "Wrong package, version or debug flag")
    found = set()
    with zipfile.ZipFile(apk) as archive:
        for name in archive.namelist():
            require(not name.lower().endswith((".litertlm", ".gguf", ".jks", ".keystore")),
                    f"Unexpected release content: {name}")
            if name.startswith("lib/") and name.endswith(".so"):
                _, abi, library = name.split("/")
                with archive.open(name) as stream:
                    header = stream.read(20)
                require(header[:5] == b"\x7fELF\x02" and
                        int.from_bytes(header[18:20], "little") == ABIS.get(abi), f"Invalid ABI: {name}")
                if library == "liblitertlm_jni.so":
                    found.add(abi)
    require(found == set(ABIS), "Missing LiteRT-LM JNI library")
    print("Verified release", version, code, CERT, sorted(found))


def prepare(folder, version, code, commit):
    require(not folder.exists(), f"Move the existing release directory aside first: {folder}")
    key = Path(os.environ["AM_KEYSTORE"]).expanduser().resolve()
    alias = os.environ["AM_KEY_ALIAS"]
    require(key.is_file() and ROOT.parent not in key.parents, "Use a keystore outside the repository")
    build_env = {k: v for k, v in os.environ.items() if not k.startswith("AM_")}
    subprocess.run(["bash", "scripts/release-build.sh"], cwd=ROOT, env=build_env, check=True)
    metadata = json.loads((OUTPUT / "output-metadata.json").read_text())
    item, = metadata["elements"]
    require(metadata["variantName"] == "release" and item["versionCode"] == code
            and item["versionName"] == version, "Stale release output")
    folder.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=folder.parent) as tmp:
        apk = Path(tmp) / f"AndroidMaiden-{version}.apk"
        options = []
        for flag, var in [("--ks-pass", "AM_STORE_PASS"), ("--key-pass", "AM_KEY_PASS")]:
            if var in os.environ:
                options.extend([flag, "env:" + var])
        run("apksigner", "sign", "--ks", key, "--ks-key-alias", alias, *options,
            "--v4-signing-enabled", "false", "--out", apk, OUTPUT / item["outputFile"])
        verify(apk, version, code)
        checksum = digest(apk)
        apk.with_suffix(".apk.sha256").write_text(f"{checksum}  {apk.name}\n")
        require(revision() == commit, "Checkout changed during build")
        (apk.parent / "commit").write_text(commit + "\n")
        apk.parent.rename(folder)
        print(folder, checksum)


def verify_package(folder, version, code):
    apk = folder / f"AndroidMaiden-{version}.apk"
    verify(apk, version, code)
    sidecar = apk.with_suffix(".apk.sha256")
    require(sidecar.read_text() == f"{digest(apk)}  {apk.name}\n", "Checksum mismatch")
    return apk, sidecar


def publish(folder, version, code, commit):
    require((folder / "commit").read_text().strip() == commit, "Rebuild for this commit")
    apk, sidecar = verify_package(folder, version, code)
    notes = ROOT.parent / "Docs/changeLogs" / f"{version}.md"
    title, body = notes.read_text().split("\n", 1)
    require(title.startswith(f"# v{version} ") and body.strip(), "Check the changelog heading and body")
    remote = f"https://github.com/{REPO}.git"
    tag = f"refs/tags/{version}"
    refs = {ref: sha for sha, ref in (line.split() for line in
            read("git", "ls-remote", remote, tag, tag + "^{}").splitlines())}
    require(refs.get(tag + "^{}", refs.get(tag)) == commit, "Push the matching release tag first")
    expected = {file.name: "sha256:" + digest(file) for file in (apk, sidecar)}
    gh = ["gh", "release"]
    repo = ["--repo", REPO]
    subprocess.run([*gh, "create", version, *repo, "--verify-tag", "--draft",
                    "--title", title[2:], "--notes-file", "-"], input=body.strip(), text=True, check=True)
    run(*gh, "upload", version, *repo, apk, sidecar)
    def check(draft):
        data = json.loads(read(*gh, "view", version, *repo, "--json", "isDraft,isPrerelease,assets,url"))
        require(data["isDraft"] == draft and not data["isPrerelease"] and
                {a["name"]: a["digest"] for a in data["assets"]} == expected, "Check GitHub release and assets")
        print(data["url"])
    check(True)
    run(*gh, "edit", version, *repo, "--draft=false", "--latest")
    check(False)
    require(read("gh", "api", f"repos/{REPO}/releases/latest", "--jq", ".tag_name") == version,
            "Verify Latest status on GitHub")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["prepare", "verify", "publish"])
    args = parser.parse_args()
    try:
        version, code = synchronize()
        folder = ROOT / "build/releases" / version
        if args.action == "verify":
            verify_package(folder, version, code)
        else:
            operation = prepare if args.action == "prepare" else publish
            operation(folder, version, code, revision())
    except (ValueError, KeyError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        sys.exit(f"Release stopped: {error}")
