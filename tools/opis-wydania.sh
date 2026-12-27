#!/usr/bin/env bash
# Z listy zmian (wejście) zostawia tylko najnowszą wersję i dodaje odnośnik do pełnej historii.
# Pierwsza linia musi mieć postać „# X.Y.Z (N)”, bo klawiatura czyta ten opis przed aktualizacją.
set -euo pipefail
tr -d '\r' | awk '
  /^# / { if (++wersje > 1) exit }
  /^Starsze zmiany \/ Older changes:/ { exit }
  wersje { if ($0 == "") { puste++; next } while (puste > 0) { print ""; puste-- } print }
'
printf '\nStarsze zmiany / Older changes: [CHANGELOG.md](https://github.com/%s/blob/main/CHANGELOG.md)\n' "${GH_REPO:-k0k0n/nivertype}"
