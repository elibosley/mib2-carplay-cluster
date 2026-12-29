#!/bin/sh
# Makes the new look's own fonts (com.wlcp.look.Icons, Look's themes), which wl.sh install puts beside each skin's fonts:
#   wlcp-icons.ttf       the tile icons: a few glyphs of Phosphor Light (MIT, LICENSE-Phosphor)
#   wlcp-icons-fill.ttf  the same icons from Phosphor Fill (the Sakura theme)
#   wlcp-fredoka.ttf     Fredoka Medium, Latin only (SIL OFL 1.1, LICENSE-Fredoka): the Sakura theme's text
#   wlcp-orbitron.ttf    Orbitron SemiBold, Latin only, renamed Wlcp Neon (SIL OFL 1.1, LICENSE-Orbitron): the Neon theme's text
# The variable fonts are cut to one static instance: the unit's font engine is from 2018. Not part of the build: run it
# when an icon or a font changes, with fonttools (pip install fonttools==4.55.3), npm and curl, then commit the fonts.
set -e
cd "$(dirname "$0")"
PHOSPHOR=2.1.2
GOOGLE_FONTS=d50d12f162efc7bde4ce60f64b03949c56c9f317
# device-mobile radio phone car gear squares-four music-notes navigation-arrow game-controller gauge car-profile steering-wheel
CODES=U+E1E0,U+E77E,U+E3B8,U+E112,U+E270,U+E464,U+E340,U+EADE,U+E26E,U+E628,U+E8CC,U+E9AC
# printable ASCII, Latin-1, dashes, quotes, bullet, ellipsis
LATIN=U+0020-007E,U+00A0-00FF,U+2013-2014,U+2018-201D,U+2022,U+2026
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
(cd "$T" && npm pack "@phosphor-icons/web@$PHOSPHOR" --silent > /dev/null && tar xzf "phosphor-icons-web-$PHOSPHOR.tgz")
for w in light fill; do
    out=wlcp-icons.ttf; [ $w = fill ] && out=wlcp-icons-fill.ttf
    src=$(ls "$T"/package/src/$w/*.ttf)
    pyftsubset "$src" --unicodes="$CODES" --output-file=$out --no-hinting --desubroutinize --name-IDs='*' --notdef-outline
done
cp "$T/package/LICENSE" LICENSE-Phosphor
G=https://raw.githubusercontent.com/google/fonts/$GOOGLE_FONTS/ofl
curl -sfL "$G/fredoka/Fredoka%5Bwdth,wght%5D.ttf" -o "$T/fredoka.ttf"
curl -sfL "$G/fredoka/OFL.txt" -o LICENSE-Fredoka
curl -sfL "$G/orbitron/Orbitron%5Bwght%5D.ttf" -o "$T/orbitron.ttf"
curl -sfL "$G/orbitron/OFL.txt" -o LICENSE-Orbitron
fonttools varLib.instancer "$T/fredoka.ttf" wght=500 wdth=100 -o "$T/fredoka-static.ttf"
fonttools varLib.instancer "$T/orbitron.ttf" wght=600 -o "$T/orbitron-static.ttf"
pyftsubset "$T/fredoka-static.ttf" --unicodes="$LATIN" --output-file=wlcp-fredoka.ttf --name-IDs='*' --layout-features='kern,liga'
pyftsubset "$T/orbitron-static.ttf" --unicodes="$LATIN" --output-file=wlcp-orbitron.ttf --name-IDs='*' --layout-features='kern,liga'
# Orbitron's licence reserves its name for the original: our cut is renamed "Wlcp Neon" (Fredoka has no reserved name)
"${PYTHON:-python3}" - <<'EOF'
from fontTools.ttLib import TTFont
f = TTFont("wlcp-orbitron.ttf")
for r in f["name"].names:
    if r.nameID in (1, 3, 4, 16, 18, 21):
        r.string = "Wlcp Neon"
    elif r.nameID in (6, 20, 25):
        r.string = "WlcpNeon"
f.save("wlcp-orbitron.ttf")
EOF
ls -l *.ttf
