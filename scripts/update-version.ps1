# Чтение версии из pom.xml
[xml]$pom = Get-Content -Path "pom.xml"

$version = $pom.project.version.Trim()
if (-not $version) {
    Write-Error "Could not extract version from pom.xml"
    exit 1
}

Write-Host "Found version: $version"

$issPath = "installer/script.iss"
if (-not (Test-Path $issPath)) {
    Write-Error "Inno Setup script not found: $issPath. Файл должен быть в git (см. .gitignore)."
    exit 1
}

# Обновление версии в Inno Setup скрипте
$issContent = Get-Content -Path $issPath -Raw
$issContent = $issContent -replace '#define MyAppVersion "[\d.]+"', "#define MyAppVersion `"$version`""
$issContent = [regex]::Replace(
    $issContent,
    'Source:\s+"[^"]*Elephant-Monitor-[^"]*\.jar"',
    "Source: `"..\target\Elephant-Monitor-$version.jar`""
)

# Защита от случайного создания пустого ISS: без [Setup] AppName компилятор
# падает уже на следующем шаге и причина теряется.
if ($issContent -notmatch 'AppName\s*=') {
    Write-Error "Updated $issPath has no AppName directive — проверьте исходный файл"
    exit 1
}

# UTF-8 без BOM: Inno Setup корректно читает такой файл.
[System.IO.File]::WriteAllText(
    (Resolve-Path $issPath),
    $issContent,
    (New-Object System.Text.UTF8Encoding($false))
)
Write-Host "Updated Inno Setup script to version $version"

if ($env:GITHUB_OUTPUT) {
    Add-Content -Path $env:GITHUB_OUTPUT -Value "version=$version" -Encoding utf8
}
