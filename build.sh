#!/bin/sh
# Builds QuizArena.jar without Maven (only a JDK 17+ is needed).
set -e
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/classes build/tmp
javac --release 17 -encoding UTF-8 -cp "lib/derby-10.14.2.0.jar" -d build/classes $(find src/main/java -name '*.java')
cp -r src/main/resources/* build/classes/
# Put the Derby driver inside the jar so a single file is enough to run everything.
(cd build/tmp && jar xf ../../lib/derby-10.14.2.0.jar && rm -rf META-INF/*.SF META-INF/*.RSA META-INF/*.DSA META-INF/MANIFEST.MF)
cp -r build/tmp/* build/classes/
printf "Main-Class: quizarena.Main\n" > build/manifest.txt
jar cfm QuizArena.jar build/manifest.txt -C build/classes .
echo "Built QuizArena.jar"
