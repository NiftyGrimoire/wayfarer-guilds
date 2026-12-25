#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
src="$(find app/src/main/java/com/wayfarer/guilds/core app/src/main/java/com/wayfarer/guilds/net -name '*.java')"
if command -v javac >/dev/null; then
  javac --release 17 -d "$out" $src tests/SmokeTest.java tests/RulesTest.java tests/DominionTest.java tests/ExpansionTest.java
else
  java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -d "$out" $src tests/SmokeTest.java tests/RulesTest.java tests/DominionTest.java tests/ExpansionTest.java
fi
java -cp "$out" RulesTest
java -cp "$out" DominionTest
java -cp "$out" ExpansionTest
java -cp "$out" SmokeTest
