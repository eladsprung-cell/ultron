#!/bin/bash
# How does the phone alone understand sentences? "Now" is Tuesday 2026-12-22, 10:00.
#   tools/sentences/survey.sh my.txt   prints the meaning of each line of a file
#   tools/sentences/survey.sh check    all 23,800 sentences, and what changed since the saved meanings
#   tools/sentences/survey.sh save     the same, and saves the new meanings after you read the changes
# ~name = a guess, only when nobody can be asked.  ~?name = asks first.  ----- = not understood.
set -e
cd "$(dirname "$0")/../.."
here=tools/sentences; work=$(mktemp -d)
case "$1" in
  check|save) gunzip -c $here/sentences.txt.gz > "$work/in" ;;
  "") sed -n 2,6p "$0"; exit 1 ;;
  *) cp "$1" "$work/in" ;;
esac
SENTENCES="$work/in" MEANINGS="$work/out" ./gradlew -q :app:testDebugUnitTest --rerun --tests '*SentenceSurvey*'
case "$1" in
  check|save) gunzip -c $here/meanings.txt.gz | diff - "$work/out" && echo "Nothing changed." || true
    if [ "$1" = save ]; then gzip -9nc "$work/out" > $here/meanings.txt.gz; fi ;;
  *) cat "$work/out"; echo ;;
esac
