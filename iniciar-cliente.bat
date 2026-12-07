@echo off
setlocal
cd /d "%~dp0"
set "JAVA_EXE=java.exe"
set "JAVAC_EXE=javac.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" (
 set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
 set "JAVAC_EXE=%JAVA_HOME%\bin\javac.exe"
)
if exist "%USERPROFILE%\java\bin\java.exe" (
 set "JAVA_EXE=%USERPROFILE%\java\bin\java.exe"
 set "JAVAC_EXE=%USERPROFILE%\java\bin\javac.exe"
)
if not exist "src\main\java\br\edu\avaliacao\HybridClient.java" (
 echo ERRO: Execute na pasta completa do projeto.
 pause
 exit /b 1
)
if not exist "out" mkdir "out"
echo Compilando os arquivos Java atualizados...
"%JAVAC_EXE%" --release 17 -encoding UTF-8 -d out ^
 "src\main\java\br\edu\avaliacao\HybridClient.java" ^
 "src\main\java\br\edu\avaliacao\HybridServer.java" ^
 "src\main\java\br\edu\avaliacao\HybridCompute.java" ^
 "src\main\java\br\edu\avaliacao\HybridBenchmark.java" ^
 "src\main\java\br\edu\avaliacao\HybridDashboard.java" ^
 "src\main\java\br\edu\avaliacao\HybridComparisonDashboard.java" ^
 "src\main\java\br\edu\avaliacao\RangeCalculator.java"
if errorlevel 1 (
 echo ERRO: Falha na compilacao. Verifique o Java portatil.
 pause
 exit /b 1
)
"%JAVA_EXE%" -Dfile.encoding=UTF-8 -cp out br.edu.avaliacao.HybridClient
pause
