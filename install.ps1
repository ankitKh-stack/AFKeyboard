# Installs AFKeyboard for the current user, or updates it: run it again after code changes.
# Your API keys and Vocabulary are in %APPDATA%\AFKeyboard, which this never touches.
$ErrorActionPreference = 'Stop'

# It would start AFKeyboard as admin too, which it must never run as.
if (([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Run this from a normal terminal, not as administrator.'
}

$installDir = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'Programs\AFKeyboard'

# Not the default publish folder: a copy started from there would lock the file.
$buildDir = Join-Path $PSScriptRoot 'AFKeyboard\bin\install'
dotnet publish (Join-Path $PSScriptRoot 'AFKeyboard') -c Release -o $buildDir
if ($LASTEXITCODE -ne 0) { throw 'The build failed. Nothing was installed.' }

$running = Get-Process -Name AFKeyboard -ErrorAction SilentlyContinue
if ($running) {
    $running | Stop-Process -Force
    $running | Wait-Process
}

New-Item -ItemType Directory -Force $installDir | Out-Null
$exe = Join-Path $installDir 'AFKeyboard.exe'
Copy-Item (Join-Path $buildDir 'AFKeyboard.exe') $exe -Force

$shell = New-Object -ComObject WScript.Shell
$startMenuShortcut = $shell.CreateShortcut((Join-Path ([Environment]::GetFolderPath('Programs')) 'AFKeyboard.lnk'))
$startMenuShortcut.TargetPath = $exe
$startMenuShortcut.Save()

$startupShortcut = $shell.CreateShortcut((Join-Path ([Environment]::GetFolderPath('Startup')) 'AFKeyboard.lnk'))
$startupShortcut.TargetPath = $exe
$startupShortcut.Arguments = '--startup'
$startupShortcut.Save()

Start-Process $exe
Write-Host 'AFKeyboard is installed and running: look for its icon in the tray.'
