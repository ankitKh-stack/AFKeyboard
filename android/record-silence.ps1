# Collects recordings for the silence test from a phone on USB, made through the app's own microphone path:
#   .\record-silence.ps1 quiet-room
# Dictate without speaking while it waits. Each one is also sent to Deepgram, like any Dictation.
param([Parameter(Mandatory)][ValidateSet('quiet-room', 'noisy-room', 'voices', 'fingers')][string]$Scene) # GoldenTests.cs knows 'voices' by name
$ErrorActionPreference = 'Stop'

function Invoke-App([string]$Command) {
    adb shell run-as com.afkeyboard $Command
    if ($LASTEXITCODE -ne 0) { throw "Failed on the phone: $Command. Is it connected, with a debug build installed?" }
}

$folder = Join-Path $PSScriptRoot "..\testdata\phone-silence\$Scene"
New-Item -ItemType Directory -Force $folder | Out-Null
Invoke-App 'mkdir -p files/recordings'
try {
    Invoke-App 'touch files/recording-started'
    Read-Host "Recording '$Scene' for up to 15 minutes. Hold the bubble for a few seconds without speaking, as often as you like, then press Enter here"
}
finally { Invoke-App 'rm -f files/recording-started' }

$names = @(Invoke-App 'ls files/recordings')
# Through cmd, because Windows PowerShell corrupts binary output. Windows' own tar, because Git's can't take a C:\ path.
cmd /c "adb exec-out run-as com.afkeyboard tar -cf - -C files/recordings . | %SystemRoot%\System32\tar.exe -xf - -C `"$folder`""
if ($LASTEXITCODE -ne 0 -or ($names | Where-Object { -not (Test-Path (Join-Path $folder $_)) })) {
    throw "Copying failed. The recordings are still on the phone: run this again with '$Scene' to copy them."
}
Invoke-App 'rm -r files/recordings'
Write-Host "$($names.Count) new recordings in testdata\phone-silence\$Scene"
