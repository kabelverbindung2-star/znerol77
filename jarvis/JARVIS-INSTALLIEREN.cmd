@echo off
title Jarvis installieren
echo Jarvis wird geladen ...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; [Net.ServicePointManager]::SecurityProtocol='Tls12'; $ProgressPreference='SilentlyContinue'; $r='kabelverbindung2-star/znerol77'; $sha=(Invoke-RestMethod ('https://api.github.com/repos/'+$r+'/actions/workflows/jarvis.yml/runs?branch=claude/wonderful-franklin-zw36tq&status=success&event=push&per_page=1')).workflow_runs[0].head_sha; if(-not $sha){throw 'Keine getestete Version gefunden.'}; $t=Join-Path $env:TEMP ('jarvis-'+[guid]::NewGuid()); New-Item -ItemType Directory $t | Out-Null; Invoke-WebRequest -UseBasicParsing ('https://codeload.github.com/'+$r+'/zip/'+$sha) -OutFile ($t+'\j.zip'); Expand-Archive ($t+'\j.zip') $t; $j=(Get-ChildItem $t -Directory)[0].FullName+'\jarvis'; Set-Content ($j+'\version.txt') $sha -NoNewline; & powershell -NoProfile -ExecutionPolicy Bypass -File ($j+'\install.ps1'); $c=$LASTEXITCODE; Remove-Item $t -Recurse -Force; exit $c"
if errorlevel 1 echo. & echo Das hat nicht geklappt. Schick die Meldung oben an Claude.
if not defined JARVIS_CI pause
