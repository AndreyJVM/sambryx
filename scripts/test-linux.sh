#!/usr/bin/env bash
# Run the real GNU command fixtures in a disposable Linux checkout.
set -euo pipefail
cd "$(dirname "$0")/.."
docker run --rm -v "$PWD:/source:ro" -w /work maven:3.9-eclipse-temurin-21 bash -ec '
  cp -R /source/{.mvn,mvnw,pom.xml,src,config} .
  bash mvnw -B test -Dfrontend.skip=true -Dfrontend.copy.skip=true
'
