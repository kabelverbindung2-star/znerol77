# Richtet Jarvis ein. Nochmal starten repariert die Installation.
$ErrorActionPreference = 'Stop'

# Alten Jarvis beenden, sonst sind seine Dateien gesperrt
Get-CimInstance Win32_Process -Filter "Name='pythonw.exe'" |
    Where-Object { $_.CommandLine -match 'jarvis' -and $_.CommandLine -match 'start\.pyw|jarvis\.app' } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }

# Fester Platz, damit der Download-Ordner danach geloescht werden kann
$ziel = if ($env:JARVIS_ZIEL) { $env:JARVIS_ZIEL } else { "$env:LOCALAPPDATA\Jarvis\programm" }
if ($PSScriptRoot -ne $ziel) {
    robocopy $PSScriptRoot $ziel /E /XD .venv __pycache__ update-neu update-alt /NFL /NDL /NJH /NJS /NP | Out-Null
    if ($LASTEXITCODE -ge 8) { throw 'Jarvis konnte nicht kopiert werden.' }
    Remove-Item "$ziel\update-neu", "$ziel\update-alt", "$ziel\update-kaputt.txt" -Recurse -Force -ErrorAction SilentlyContinue
}
Set-Location $ziel

function Find-Python {
    foreach ($v in '3.13', '3.12', '3.14') {
        try {
            $exe = & py "-$v" -c "import sys; print(sys.executable)" 2>$null
            if ($LASTEXITCODE -eq 0 -and $exe) { return $exe }
        } catch {}
    }
    $local = "$env:LOCALAPPDATA\Programs\Python\Python313\python.exe"
    if (Test-Path $local) { return $local }
}

$python = Find-Python
if (-not $python) {
    Write-Host 'Python fehlt, ich installiere es ...'
    winget install --id Python.Python.3.13 -e --scope user --accept-source-agreements --accept-package-agreements
    $python = Find-Python
    if (-not $python) { throw 'Python wurde nicht gefunden. Bitte von python.org installieren und nochmal starten.' }
}

Write-Host '1/3 Pakete ...'
if (-not (Test-Path .venv\Scripts\python.exe)) { & $python -m venv .venv }
& .venv\Scripts\python.exe -m pip install --quiet --disable-pip-version-check -r requirements.txt
if ($LASTEXITCODE -ne 0) { throw 'Pakete konnten nicht installiert werden.' }

Write-Host '2/3 Sprachmodelle (einmalig etwa 560 MB) ...'
& .venv\Scripts\python.exe -m jarvis.models
if ($LASTEXITCODE -ne 0) { throw 'Sprachmodelle konnten nicht geladen werden.' }

if ($env:JARVIS_CI) { exit 0 }

Write-Host '3/3 Claude ...'
$claude = (Get-Command claude -ErrorAction SilentlyContinue).Source
if (-not $claude) {
    Write-Host 'Claude Code fehlt, ich installiere es von claude.ai ...'
    Invoke-RestMethod https://claude.ai/install.ps1 | Invoke-Expression
    $claude = "$env:USERPROFILE\.local\bin\claude.exe"
}
# Nur mit dem Claude-Konto, nie mit einem API-Schluessel
Remove-Item Env:ANTHROPIC_API_KEY, Env:ANTHROPIC_AUTH_TOKEN -ErrorAction SilentlyContinue
& $claude auth status *> $null
if ($LASTEXITCODE -ne 0) { & $claude auth login --claudeai }

$link = (New-Object -ComObject WScript.Shell).CreateShortcut("$([Environment]::GetFolderPath('Desktop'))\Jarvis.lnk")
$link.TargetPath = "$ziel\.venv\Scripts\pythonw.exe"
$link.Arguments = '"' + "$ziel\start.pyw" + '"'
$link.WorkingDirectory = $ziel
$link.Save()
& .venv\Scripts\python.exe -m jarvis.config
Start-Process "$ziel\.venv\Scripts\pythonw.exe" -ArgumentList "`"$ziel\start.pyw`"" -WorkingDirectory $ziel
Write-Host 'Fertig! Jarvis laeuft und startet ab jetzt unsichtbar mit Windows (Symbol neben der Uhr).'
