@echo off
rem Moderni R1 Mittari -APK (port 8001). Erimmaisskripti, jotta cmd:n
rem sisalaiset lainausmerkit eivat riko kaynnistysta.
set PY=C:\Users\Administrator\AppData\Local\Programs\Python\Python312\python.exe
set DIR=C:\Users\Administrator\projects\r1-performance\android\app\build\outputs\apk\release
set LOG=C:\Users\Administrator\apk-server-8001.log
"%PY%" -m http.server 8001 --bind 0.0.0.0 --directory "%DIR%" >> "%LOG%" 2>&1
