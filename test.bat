@echo off
rem Compiles and runs all JUnit tests without Maven.
rem Uses -sourcepath with relative paths, so it works even if the folder path contains spaces.
setlocal
cd /d "%~dp0"
set CP=lib\derby-10.14.2.0.jar;lib\junit-4.13.2.jar;lib\hamcrest-core-1.3.jar
if exist build\main-classes rmdir /s /q build\main-classes
if exist build\test-classes rmdir /s /q build\test-classes
mkdir build\main-classes build\test-classes
javac --release 17 -encoding UTF-8 -cp %CP% -sourcepath src\main\java -d build\main-classes src\main\java\quizarena\Main.java || exit /b 1
copy /y src\main\resources\questions.txt build\main-classes\ > nul
javac --release 17 -encoding UTF-8 -cp %CP%;build\main-classes -sourcepath src\test\java -d build\test-classes ^
  src\test\java\quizarena\common\ProtocolTest.java ^
  src\test\java\quizarena\server\DatabaseTest.java ^
  src\test\java\quizarena\server\GameSessionTest.java ^
  src\test\java\quizarena\integration\ServerIntegrationTest.java ^
  src\test\java\quizarena\integration\FailureDetectionTest.java ^
  src\test\java\quizarena\integration\ConcurrencyTest.java || exit /b 1
java -cp %CP%;build\main-classes;build\test-classes org.junit.runner.JUnitCore ^
  quizarena.common.ProtocolTest ^
  quizarena.server.DatabaseTest ^
  quizarena.server.GameSessionTest ^
  quizarena.integration.ServerIntegrationTest ^
  quizarena.integration.FailureDetectionTest ^
  quizarena.integration.ConcurrencyTest
