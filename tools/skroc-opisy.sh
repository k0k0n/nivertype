#!/usr/bin/env bash
# Skraca opisy wydań, które mają wklejoną całą historię. Bez USUN=true tylko wypisuje, które by skrócił.
# Zmienia sam opis: pliki, tagi i oznaczenie najnowszego wydania zostają.
set -euo pipefail
TU=$(cd "$(dirname "$0")" && pwd)
RAPORT=${GITHUB_STEP_SUMMARY:-/dev/null}
pisz() { echo "$1" | tee -a "$RAPORT"; }

najnowsze=$(gh api "repos/$GH_REPO/releases/latest" --jq .tag_name)
lista=$(gh api "repos/$GH_REPO/releases?per_page=100" --jq '.[] | select(.draft | not) | "\(.id) \(.tag_name)"')
ile=0
while read -r id tag; do
  opis=$(gh api "repos/$GH_REPO/releases/$id" --jq .body)
  if (($(grep -c '^# ' <<< "$opis" || true) < 2)); then continue; fi
  nowy=$(bash "$TU/opis-wydania.sh" <<< "$opis")
  ile=$((ile + 1))
  if [ "${USUN:-false}" != true ]; then pisz "- do skrócenia: $tag"; continue; fi
  # Bez make_latest GitHub oznaczyłby zmieniane wydanie jako najnowsze.
  if [ "$tag" = "$najnowsze" ]; then latest=true; else latest=false; fi
  gh api -X PATCH "repos/$GH_REPO/releases/$id" -f body="$nowy" -f make_latest="$latest" > /dev/null
  pisz "- skrócono opis $tag"
done <<< "$lista"
if ((ile == 0)); then pisz "Opisy są już krótkie."; fi
