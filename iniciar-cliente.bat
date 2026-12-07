@echo off
setlocal
cd /d "%~dp0"
set "JAVA_EXE=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if exist "%USERPROFILE%\java\bin\java.exe" set "JAVA_EXE=%USERPROFILE%\java\bin\java.exe"
"%JAVA_EXE%" -cp out br.edu.avaliacao.HybridClient
pause
