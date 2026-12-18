@echo off
setlocal
cd /d "%~dp0.."
set "PY=build\dv\py310\Scripts\python.exe"
if not exist "%PY%" py -3.10 -m venv build\dv\py310
if errorlevel 1 goto fail
"%PY%" -c "import numpy, soundfile, fastapi, uvicorn, ziglang, miniaudio" 2>nul
if errorlevel 1 "%PY%" -m pip install -r studio\requirements.txt
if errorlevel 1 goto fail
"%PY%" studio\build_decoder.py
if errorlevel 1 goto fail
"%PY%" -c "import urllib.request; assert b'Digital Void Studio' in urllib.request.urlopen('http://127.0.0.1:8734/',timeout=2).read()" 2>nul
if not errorlevel 1 (
  start "" "http://127.0.0.1:8734/"
  exit /b
)
set "VOID_HEADLESS="
"%PY%" studio\server.py
if not errorlevel 1 exit /b
:fail
echo Check Python 3.10 and the dependencies in studio\requirements.txt
pause
exit /b 1
