#!/bin/bash
set -euo pipefail

# Build the native transport and stage relocatable libraries for Compose Desktop.
project_dir=$(cd "$(dirname "$0")/.." && pwd -P)
destination=${1:?Pass the Compose resource staging directory}
source_dir="$project_dir/composeApp/src/jvmMain/native/usb-transfer"
dependency_dir="$project_dir/build/usb-dependencies"
version=1.1.23
archive="$dependency_dir/libmtp-$version.tar.gz"
source_url="https://downloads.sourceforge.net/project/libmtp/libmtp/$version/libmtp-$version.tar.gz"
checksum=74a2b6e8cb4a0304e95b995496ea3ac644c29371649b892b856e22f12a0bdeed

[[ $(uname -s) == Darwin && $(uname -m) == arm64 ]] || exit 1
if [[ -z ${LIBUSB_PREFIX:-} ]]; then
    brew_command=$(command -v brew || true)
    brew_command=${brew_command:-/opt/homebrew/bin/brew}
    LIBUSB_PREFIX=$("$brew_command" --prefix libusb)
fi
if [[ ! -f "$LIBUSB_PREFIX/lib/libusb-1.0.0.dylib" ]]; then
    printf 'Install libusb and pkgconf with Homebrew, or set LIBUSB_PREFIX to a local libusb installation.\n' >&2
    exit 1
fi
export PATH="/opt/homebrew/bin:$PATH"

mkdir -p "$dependency_dir"
if [[ ! -f "$archive" ]]; then
    download=$(mktemp "$dependency_dir/libmtp-download.XXXXXX")
    trap 'rm -f "$download"' EXIT
    curl --fail --location --retry 2 --output "$download" "$source_url"
    printf '%s  %s\n' "$checksum" "$download" | shasum -a 256 -c -
    mv "$download" "$archive"
    trap - EXIT
else
    printf '%s  %s\n' "$checksum" "$archive" | shasum -a 256 -c -
fi

src="$dependency_dir/libmtp-$version"
prefix="$dependency_dir/install"
libmtp="$prefix/lib/libmtp.9.dylib"
libusb="$LIBUSB_PREFIX/lib/libusb-1.0.0.dylib"
if [[ ! -f "$libmtp" ]] || ! otool -L "$libmtp" | grep -Fq "$LIBUSB_PREFIX/lib/libusb-1.0.0.dylib"; then
    tar -xzf "$archive" -C "$dependency_dir"
    (
        cd "$src"
        PKG_CONFIG_PATH="$LIBUSB_PREFIX/lib/pkgconfig${PKG_CONFIG_PATH:+:$PKG_CONFIG_PATH}" \
            ./configure --prefix="$prefix" --disable-static --disable-mtpz --with-udev="$dependency_dir/udev"
        make -j "$(sysctl -n hw.logicalcpu)"
        make install
    )
fi
if [[ ! -f "$src/COPYING" ]]; then
    tar -xzf "$archive" -C "$dependency_dir" "libmtp-$version/COPYING"
fi

mkdir -p "$destination"
stage=$(mktemp -d "$destination/.usb-transfer.XXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/bin" "$stage/lib" "$stage/notices"
cp -L "$libmtp" "$stage/lib/"
cp -L "$libusb" "$stage/lib/"
chmod u+w "$stage/lib/"*.dylib

usb_install_name=$(otool -L "$libmtp" | awk '/libusb-1.0.0.dylib/ {print $1; exit}')
install_name_tool -id '@rpath/libmtp.9.dylib' \
    -change "$usb_install_name" '@loader_path/libusb-1.0.0.dylib' "$stage/lib/libmtp.9.dylib"
install_name_tool -id '@rpath/libusb-1.0.0.dylib' "$stage/lib/libusb-1.0.0.dylib"

xcrun clang++ -arch arm64 -std=c++17 -fobjc-arc -framework Foundation -O2 \
    -I"$prefix/include" "$source_dir/"*.mm "$stage/lib/libmtp.9.dylib" \
    -Wl,-rpath,@executable_path/../lib -o "$stage/bin/maiden-mtp"
codesign --force --sign - "$stage/lib/libusb-1.0.0.dylib"
codesign --force --sign - "$stage/lib/libmtp.9.dylib"
codesign --force --sign - "$stage/bin/maiden-mtp"
cp "$src/COPYING" "$stage/notices/libmtp-LICENSE.txt"
cp "$LIBUSB_PREFIX/COPYING" "$stage/notices/libusb-LICENSE.txt"
cp "$archive" "$stage/notices/"
usb_version=$(PKG_CONFIG_PATH="$LIBUSB_PREFIX/lib/pkgconfig" pkg-config --modversion libusb-1.0)
cat > "$stage/notices/sources.txt" <<NOTICE
libmtp $version
$source_url
SHA-256: $checksum

libusb $usb_version
https://github.com/libusb/libusb/releases/tag/v$usb_version
NOTICE

rm -rf "$destination/usb-transfer"
mv "$stage" "$destination/usb-transfer"
trap - EXIT
