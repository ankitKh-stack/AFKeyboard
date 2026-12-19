# Builds the MSIX package people install, with .NET included: AFKeyboard\bin\AFKeyboard-<version>.msix.
# It is unsigned: the Store signs it. To try it on a PC, see "Package" in the README.
# Needs the Windows SDK (makeappx and makepri).
$ErrorActionPreference = 'Stop'

$project = Join-Path $PSScriptRoot 'AFKeyboard'
$packaging = Join-Path $PSScriptRoot 'packaging'
$layout = Join-Path $project 'bin\package'

$sdk = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.*\x64\makeappx.exe" -ErrorAction SilentlyContinue |
    Sort-Object { [version]$_.Directory.Parent.Name } | Select-Object -Last 1 -ExpandProperty DirectoryName
if (-not $sdk) { throw 'makeappx.exe was not found. Install the Windows SDK.' }

if (Test-Path $layout) { Remove-Item -Recurse -Force $layout } # or files from an older build would ship

# Not a single file: that would unpack itself into %TEMP%, which uninstalling doesn't clean.
dotnet publish $project -c Release -r win-x64 --self-contained -p:PublishSingleFile=false -p:SatelliteResourceLanguages=en -o $layout
if ($LASTEXITCODE -ne 0) { throw 'The build failed. No package was made.' }

Copy-Item (Join-Path $packaging 'Assets') $layout -Recurse
[xml]$manifest = Get-Content (Join-Path $packaging 'AppxManifest.xml') -Raw
$version = ([version](dotnet msbuild $project -getProperty:Version)).ToString(3)
$manifest.Package.Identity.Version = "$version.0" # the Store keeps the last part for itself
$manifest.Save((Join-Path $layout 'AppxManifest.xml'))

# Lets Windows pick the right image for the size and for light or dark.
$priConfig = Join-Path $project 'bin\priconfig.xml'
& "$sdk\makepri.exe" createconfig /cf $priConfig /dq en-us /o | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'makepri createconfig failed.' }
[xml]$config = Get-Content $priConfig -Raw
$config.SelectNodes('//packaging') | ForEach-Object { [void]$_.ParentNode.RemoveChild($_) } # one resources.pri, not one per scale
$config.Save($priConfig)
& "$sdk\makepri.exe" new /pr $layout /cf $priConfig /mn (Join-Path $layout 'AppxManifest.xml') /of (Join-Path $layout 'resources.pri') /o | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'makepri new failed.' }

$package = Join-Path $project "bin\AFKeyboard-$version.msix"
& "$sdk\makeappx.exe" pack /d $layout /p $package /o | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'makeappx failed.' }
Write-Host "Made $package"
