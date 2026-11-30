# Builds "Launch Object Detection.exe" from Launch.cs using the in-box C# compiler.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path $csc)) {
    $csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319\csc.exe'
}
if (-not (Test-Path $csc)) {
    throw 'C# compiler not found. Windows .NET Framework 4.x is required to build the launcher.'
}

if (-not (Test-Path (Join-Path $PSScriptRoot 'app.ico'))) {
    & (Join-Path $PSScriptRoot 'make-icon.ps1')
}

$out = Join-Path $root 'Launch Object Detection.exe'
$arguments = @(
    '/nologo',
    '/target:winexe',
    '/optimize+',
    '/platform:anycpu',
    ('/win32icon:"' + (Join-Path $PSScriptRoot 'app.ico') + '"'),
    ('/win32manifest:"' + (Join-Path $PSScriptRoot 'app.manifest') + '"'),
    '/reference:System.dll',
    '/reference:System.Drawing.dll',
    '/reference:System.Windows.Forms.dll',
    ('/out:"' + $out + '"'),
    ('"' + (Join-Path $PSScriptRoot 'Launch.cs') + '"')
)

& $csc $arguments
if ($LASTEXITCODE -ne 0) {
    throw "csc failed with exit code $LASTEXITCODE"
}

Write-Host "Built $out"
