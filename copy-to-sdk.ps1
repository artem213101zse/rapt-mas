# Копирует исходники этого репозитория поверх живого RAPT в SDK Ren'Py.
# Не трогает Sdk, bin, ключи, local.properties, распакованную игру,
# официальные librenpython.so и bundletool.jar.
#
# Использование:
#   .\copy-to-sdk.ps1
#   .\copy-to-sdk.ps1 "C:\Path\to\renpy-8.5.3-sdk\rapt"
#   .\copy-to-sdk.bat
#
# Если путь не указан, берётся sdk-rapt-path.txt в этой папке
# или стандартный путь Documents\renpy-8.5.3-sdk\rapt.

param(
    [Parameter(Position = 0)]
    [string]$RaptPath
)

$ErrorActionPreference = 'Stop'
$src = $PSScriptRoot

function Test-RaptSource {
    param([string]$Path)
    return (Test-Path -LiteralPath (Join-Path $Path 'android.py')) -and
           (Test-Path -LiteralPath (Join-Path $Path 'buildlib'))
}

if (-not $RaptPath) {
    $cfg = Join-Path $src 'sdk-rapt-path.txt'
    if (Test-Path -LiteralPath $cfg) {
        $RaptPath = (Get-Content -LiteralPath $cfg -Raw -Encoding UTF8).Trim().Trim('"')
    }
}

if (-not $RaptPath) {
    $guess = Join-Path $env:USERPROFILE 'Documents\renpy-8.5.3-sdk\rapt'
    if (Test-RaptSource $guess -or (Test-Path -LiteralPath $guess)) {
        $RaptPath = $guess
    }
}

if (-not $RaptPath) {
    Write-Host 'Укажите путь к живому rapt внутри SDK, например:'
    Write-Host '  .\copy-to-sdk.ps1 "C:\Users\Имя\Documents\renpy-8.5.3-sdk\rapt"'
    Write-Host 'Или сохраните этот путь одной строкой в sdk-rapt-path.txt рядом со скриптом.'
    exit 1
}

$RaptPath = [System.IO.Path]::GetFullPath($RaptPath)
$srcFull = [System.IO.Path]::GetFullPath($src)

if ($RaptPath.TrimEnd('\') -ieq $srcFull.TrimEnd('\')) {
    throw 'Путь назначения совпадает с папкой репозитория. Укажите живой rapt внутри SDK.'
}

if (-not (Test-Path -LiteralPath $RaptPath)) {
    throw "Папка не найдена: $RaptPath`nСначала установите Ren'Py 8.5.3 и в лаунчере выполните Install SDK."
}

if (-not (Test-RaptSource $RaptPath)) {
    throw "Это не похоже на RAPT (нет android.py или buildlib): $RaptPath"
}

$dirs = @('buildlib', 'templates', 'project', 'prototype')
$files = @(
    'android.py',
    'blocklist.txt',
    'keeplist.txt',
    'hash.txt',
    'update_translations.py'
)

# MIR обновляет папки исходников, но оставляет служебное из официального RAPT и сборки.
$excludeDirs = @('build', '.gradle', '.cxx', '.idea', 'jniLibs', 'x-game', 'x-renpy', 'x-log')
$excludeFiles = @('local.properties', '*.keystore', '*.jks', '*.so', 'bundletool.jar')

foreach ($d in $dirs) {
    $from = Join-Path $src $d
    $to = Join-Path $RaptPath $d
    if (-not (Test-Path -LiteralPath $from)) {
        throw "В репозитории нет папки: $d"
    }
    $args = @($from, $to, '/E', '/MIR', '/NFL', '/NDL', '/NJH', '/NJS', '/NP', '/R:2', '/W:2')
    foreach ($xd in $excludeDirs) { $args += @('/XD', $xd) }
    foreach ($xf in $excludeFiles) { $args += @('/XF', $xf) }
    $p = Start-Process -FilePath 'robocopy.exe' -ArgumentList $args -Wait -PassThru -NoNewWindow
    # 0-7 у robocopy — успех
    if ($p.ExitCode -ge 8) {
        throw "Не удалось скопировать $d (код $($p.ExitCode))"
    }
    Write-Host "Скопировано: $d"
}

foreach ($f in $files) {
    $from = Join-Path $src $f
    if (-not (Test-Path -LiteralPath $from)) {
        throw "В репозитории нет файла: $f"
    }
    Copy-Item -LiteralPath $from -Destination (Join-Path $RaptPath $f) -Force
    Write-Host "Скопировано: $f"
}

Write-Host ""
Write-Host "Готово. Исходники скопированы в:"
Write-Host "  $RaptPath"
Write-Host "Sdk, bin, ключи, librenpython.so и bundletool.jar не трогались. Дальше собирайте игру через лаунчер Ren'Py."