@echo off
rem Compiles and runs all JUnit tests without Maven.
setlocal enabledelayedexpansion
cd /d "%~dp0"
set CP=lib\derby-10.14.2.0.jar;lib\junit-4.13.2.jar;lib\hamcrest-core-1.3.jar
if exist build\main-classes rmdir /s /q build\main-classes
if exist build\test-classes rmdir /s /q build\test-classes
mkdir build\main-classes build\test-classes
dir /s /b src\main\java\*.java > build\main-sources.txt
dir /s /b src\test\java\*.java > build\test-sources.txt
javac --release 17 -encoding UTF-8 -cp %CP% -d build\main-classes @build\main-sources.txt || exit /b 1
xcopy /e /q /y src\main\resources build\main-classes\ > nul
javac --release 17 -encoding UTF-8 -cp %CP%;build\main-classes -d build\test-classes @build\test-sources.txt || exit /b 1
java -cp %CP%;build\main-classes;build\test-classes org.junit.runner.JUnitCore ^
  quizarena.common.ProtocolTest ^
  quizarena.server.DatabaseTest ^
  quizarena.server.GameSessionTest ^
  quizarena.integration.ServerIntegrationTest ^
  quizarena.integration.FailureDetectionTest ^
  quizarena.integration.ConcurrencyTest
