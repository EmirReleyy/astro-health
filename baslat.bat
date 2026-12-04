@echo off
title AstroHealth
cd /d "%~dp0"

rem Java PATH'te yoksa Temurin kurulum klasorunde ara
where java >nul 2>nul
if errorlevel 1 (
  for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do set "JAVA_HOME=%%D"
)
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"

java -version >nul 2>nul
if errorlevel 1 (
  echo.
  echo HATA: Java bulunamadi.
  echo Su komutla kur, sonra bu dosyayi yeniden calistir:
  echo    winget install EclipseAdoptium.Temurin.21.JDK
  echo.
  pause
  exit /b 1
)

rem Onceki AstroHealth hala aciksa (8080 portunu tutan java) kapat
for /f "tokens=5" %%P in ('netstat -ano ^| findstr /r /c:":8080 .*LISTENING"') do (
  tasklist /FI "PID eq %%P" | findstr /i "java" >nul && (
    echo Onceki AstroHealth kapatiliyor ^(PID %%P^)...
    taskkill /F /PID %%P >nul 2>nul
  )
)

echo.
echo AstroHealth baslatiliyor...
echo "Started AstroHealthApplication" yazisini gorunce tarayicida su adresi ac:
echo    http://localhost:8080
echo Durdurmak icin bu pencerede Ctrl+C.
echo.

rem clean: silinen siniflarin eski derlemeleri kalmasin
call mvnw.cmd clean spring-boot:run
echo.
pause
