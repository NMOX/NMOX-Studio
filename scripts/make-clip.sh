#!/bin/sh
# make-clip.sh — the frames the docs forge recorded, as one moving picture.
#
#   scripts/make-clip.sh <dir with clip/ and rack-cables.png> <clip.gif> <card.png>
#
# The forge (scripts/docs-shots.sh, NMOX_SHOTS_ONLY="demo-shop rack-cables")
# writes a frame whenever the window changed, named by its milliseconds
# (DocsClip). This gives each frame the time it stood, so the clip runs at
# the speed of the product. The last one stands until the nineteen seconds are
# over that the pages speak of. The card is the 1200 by 630 a shared link shows,
# cut from the same still. Needs ffmpeg; nothing is downloaded.
set -eu
IN=${1:?usage: make-clip.sh <forge dir> <clip.gif> <card.png>}
GIF=${2:?usage: make-clip.sh <forge dir> <clip.gif> <card.png>}
CARD=${3:?usage: make-clip.sh <forge dir> <clip.gif> <card.png>}
command -v ffmpeg >/dev/null 2>&1 || { echo "make-clip: ffmpeg is not on the PATH" >&2; exit 2; }
IN=$(cd "$IN" && pwd)
LIST=$(mktemp)
trap 'rm -f "$LIST"' EXIT
find "$IN/clip" -name '[0-9]*.png' | sort | awk '
  { n = $0; sub(/.*\//, "", n); sub(/\.png$/, "", n); at = n + 0
    if (NR == 1) first = at; else printf "duration %.3f\n", (at - was) / 1000
    printf "file %c%s%c\n", 39, $0, 39; was = at; last = $0 }
  END { if (NR < 2) exit 1; ran = (was - first) / 1000; stands = ran > 18 ? 1 : 19 - ran
        printf "duration %.3f\nfile %c%s%c\n", stands, 39, last, 39 }' > "$LIST" \
  || { echo "make-clip: no frames in $IN/clip" >&2; exit 1; }
ffmpeg -v error -y -f concat -safe 0 -i "$LIST" -fps_mode vfr \
  -vf "split[a][b];[a]palettegen=max_colors=128:stats_mode=full[p];[b][p]paletteuse=dither=none:diff_mode=rectangle" \
  -loop 0 "$GIF"
ffmpeg -v error -y -i "$IN/rack-cables.png" -vf "crop=2000:1050:500:150,scale=1200:630" -frames:v 1 "$CARD"
ls -l "$GIF" "$CARD"
