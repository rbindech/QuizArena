@echo off
rem Builds QuizArena.jar without Maven (only a JDK 17+ is needed).
rem Works with spaces and long folder paths (no file lists, no xcopy of the Derby classes).
setlocal
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes
javac --release 17 -encoding UTF-8 -cp lib\derby-10.14.2.0.jar -sourcepath src\main\java -d build\classes src\main\java\quizarena\Main.java
if errorlevel 1 goto :error
copy /y src\main\resources\questions.txt build\classes\ > nul
rem Unpack the Derby driver directly into build\classes so that one jar is enough.
pushd build\classes
jar xf ..\..\lib\derby-10.14.2.0.jar
del /q META-INF\MANIFEST.MF META-INF\*.SF META-INF\*.RSA META-INF\*.DSA 2> nul
popd
echo Main-Class: quizarena.Main> build\manifest.txt
jar cfm QuizArena.jar build\manifest.txt -C build\classes .
if errorlevel 1 goto :error
echo Built QuizArena.jar
goto :eof
:error
echo BUILD FAILED
exit /b 1
