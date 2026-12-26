#!/bin/bash
# Runs Gradle. Maven Central sometimes answers "429 Too Many Requests" to GitHub's computers. Only then it waits and tries again.
# A failed test or a mistake in the code is never tried again.
log=$(mktemp)
for try in 1 2 3 4; do
  ./gradlew "$@" 2>&1 | tee "$log"
  result=${PIPESTATUS[0]}
  [ "$result" = 0 ] && exit 0
  if [ "$try" = 4 ] || ! grep -q "Received status code 429" "$log" || grep -qE "There were failing tests|Compilation error|Lint found errors" "$log"; then exit "$result"; fi
  echo "The library server is too busy. Trying again in $((try * 90)) seconds."
  sleep $((${WAIT:-90} * try))
done
