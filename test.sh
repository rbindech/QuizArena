#!/bin/sh
# Compiles and runs all JUnit tests without Maven.
set -e
cd "$(dirname "$0")"
CP="lib/derby-10.14.2.0.jar:lib/junit-4.13.2.jar:lib/hamcrest-core-1.3.jar"
rm -rf build/test-classes build/main-classes && mkdir -p build/test-classes build/main-classes
javac --release 17 -encoding UTF-8 -cp "$CP" -d build/main-classes $(find src/main/java -name '*.java')
cp -r src/main/resources/* build/main-classes/
javac --release 17 -encoding UTF-8 -cp "$CP:build/main-classes" -d build/test-classes $(find src/test/java -name '*.java')
TESTS=$(cd src/test/java && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)
java -cp "$CP:build/main-classes:build/test-classes" org.junit.runner.JUnitCore $TESTS
