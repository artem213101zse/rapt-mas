# Устанавливает libstockfish.so в jniLibs живого RAPT (не в git — *.so исключены).
# Нужно после свежего Install SDK или если jniLibs app были стёрты.
#
# Источник по умолчанию: tools\android-stockfish рядом с игрой MonikaModDev-RU.
# Использование:
#   .\install-stockfish-jni.ps1
#   .\install-stockfish-jni.ps1 -RaptPath "C:\...\renpy-8.5.3-sdk\rapt"
#   .\install-stockfish-jni.ps1 -StockfishDir "C:\path\tools\android-stockfish"

param(
    [string]$RaptPath,
    [string]$StockfishDir
)

$ErrorActionPreference = 'Stop'
$src = $PSScriptRoot

if (-not $RaptPath) {
    $cfg = Join-Path $src 'sdk-rapt-path.txt'
    if (Test-Path -LiteralPath $cfg) {
        $RaptPath = (Get-Content -LiteralPath $cfg -Raw -Encoding UTF8).Trim().Trim('"')
    }
}
if (-not $RaptPath) {
    $RaptPath = Join-Path $env:USERPROFILE 'Documents\renpy-8.5.3-sdk\rapt'
}
$RaptPath = [System.IO.Path]::GetFullPath($RaptPath)
if (-not (Test-Path -LiteralPath (Join-Path $RaptPath 'android.py'))) {
    throw "Не похоже на RAPT: $RaptPath"
}

if (-not $StockfishDir) {
    $guesses = @(
        (Join-Path $env:USERPROFILE 'Desktop\MonikaModDev-RU\tools\android-stockfish'),
        (Join-Path $env:USERPROFILE 'Desktop\MonikaModDev-RU-android-test\tools\android-stockfish')
    )
    foreach ($g in $guesses) {
        if (Test-Path -LiteralPath (Join-Path $g 'arm64-v8a\libstockfish.so')) {
            $StockfishDir = $g
            break
        }
    }
}
if (-not $StockfishDir) {
    throw 'Не найден tools\android-stockfish (arm64-v8a\libstockfish.so). Укажите -StockfishDir.'
}
$StockfishDir = [System.IO.Path]::GetFullPath($StockfishDir)

$abis = @('arm64-v8a', 'x86_64')
foreach ($root in @('project', 'prototype')) {
    foreach ($abi in $abis) {
        $so = Join-Path $StockfishDir "$abi\libstockfish.so"
        if (-not (Test-Path -LiteralPath $so)) {
            throw "Нет файла: $so"
        }
        $destDir = Join-Path $RaptPath "$root\app\src\main\jniLibs\$abi"
        New-Item -ItemType Directory -Force -Path $destDir | Out-Null
        Copy-Item -LiteralPath $so -Destination (Join-Path $destDir 'libstockfish.so') -Force
        Write-Host "OK: $root/app/.../jniLibs/$abi/libstockfish.so"
    }
}

Write-Host ''
Write-Host "Готово. Stockfish установлен в jniLibs живого RAPT:"
Write-Host "  $RaptPath"
Write-Host 'После copy-to-sdk.bat jniLibs не затираются (исключены). Пересоберите APK.'