@echo off
rem R1 Mittari - APK-palvelimet (8000 = legacy, 8001 = moderni).
rem Kaynnistetaan kirjautumisen yhteydessa Startup-kansiosta, jotta palvelimet
rem eivat kuule kun tyokalu-istunto paattyy.
rem
rem Tarkkana: pythonw.exe EI kelpaa, koska http.server kirjoittaa jokaisesta
rem pyynnosta stderrille ja pythonwilla ei ole stderria -> yhteys katkeaa.
rem Siksi kaytetaan python.exe:ta, jonka tulos ohjataan logitiedostoon.

set TOOLS=C:\Users\Administrator\projects\r1-performance\tools

start "R1 legacy APK" /min cmd /c call "%TOOLS%\start-apk-server-legacy.cmd"
start "R1 moderni APK" /min cmd /c call "%TOOLS%\start-apk-server-modern.cmd"

exit /b 0
