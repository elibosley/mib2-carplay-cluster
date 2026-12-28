#!/bin/sh
# Makes wlcp-icons.ttf, the home screen's tile icons (com.wlcp.look.Icons): only these glyphs of Phosphor Light
# (Phosphor Icons, MIT, LICENSE-Phosphor beside this script), at their own code points. Not part of the build: run it
# when an icon is added, with fonttools (pip install fonttools==4.55.3) and npm, then commit the font.
set -e
cd "$(dirname "$0")"
V=2.1.2
# device-mobile radio phone car gear squares-four music-notes navigation-arrow game-controller gauge car-profile steering-wheel
CODES=U+E1E0,U+E77E,U+E3B8,U+E112,U+E270,U+E464,U+E340,U+EADE,U+E26E,U+E628,U+E8CC,U+E9AC
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
(cd "$T" && npm pack "@phosphor-icons/web@$V" --silent > /dev/null && tar xzf "phosphor-icons-web-$V.tgz")
pyftsubset "$T/package/src/light/Phosphor-Light.ttf" --unicodes="$CODES" --output-file=wlcp-icons.ttf \
    --no-hinting --desubroutinize --name-IDs='*' --notdef-outline
cp "$T/package/LICENSE" LICENSE-Phosphor
ls -l wlcp-icons.ttf
