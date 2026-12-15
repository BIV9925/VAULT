#!/usr/bin/env bash
# Runs the pure-Java tests (Base32, TOTP RFC 6238 vectors, CSV import) on any JDK.
set -e
cd "$(dirname "$0")/.."
OUT="$(mktemp -d)"
SRC=app/src/main/java/com/vault/offline
if command -v javac >/dev/null 2>&1; then JAVAC=(javac); else JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${JAVAC[@]}" -d "$OUT" $SRC/Base32.java $SRC/Totp.java $SRC/CsvImport.java tests/LogicTest.java
java -cp "$OUT" com.vault.offline.LogicTest
rm -rf "$OUT"
