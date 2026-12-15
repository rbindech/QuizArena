@echo off
rem Builds QuizArena.jar without Maven (only a JDK 17+ is needed).
setlocal
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes build\tmp
dir /s /b src\main\java\*.java > build\sources.txt
javac --release 17 -encoding UTF-8 -cp lib\derby-10.14.2.0.jar -d build\classes @build\sources.txt
if errorlevel 1 goto :error
xcopy /e /q /y src\main\resources build\classes\ > nul
pushd build\tmp
jar xf ..\..\lib\derby-10.14.2.0.jar
del /q META-INF\MANIFEST.MF META-INF\*.SF META-INF\*.RSA META-INF\*.DSA 2> nul
popd
xcopy /e /q /y build\tmp build\classes\ > nul
echo Main-Class: quizarena.Main> build\manifest.txt
jar cfm QuizArena.jar build\manifest.txt -C build\classes .
if errorlevel 1 goto :error
echo Built QuizArena.jar
goto :eof
:error
echo BUILD FAILED
exit /b 1
