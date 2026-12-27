$ErrorActionPreference = "Stop"

$projectRoot = $PSScriptRoot
$backendPath = Join-Path $projectRoot "neosign-api"
$envFile = Join-Path $backendPath ".env.local"

if (-not (Test-Path $envFile)) {
    throw "Missing secrets file: $envFile"
}

$localVariables = @{}

Get-Content $envFile | ForEach-Object {
    $line = $_.Trim()

    if ($line -and -not $line.StartsWith("#")) {
        $parts = $line -split "=", 2

        if ($parts.Count -eq 2) {
            $name = $parts[0].Trim()
            $localVariables[$name] = $true
            [Environment]::SetEnvironmentVariable(
                $name,
                $parts[1].Trim(),
                "Process"
            )
        }
    }
}

$userSettingNames = @(
    "NEOSIGN_PUBLIC_URL",
    "NEOSIGN_EMAIL_ENABLED",
    "NEOSIGN_EMAIL_FROM",
    "NEOSIGN_SMTP_HOST",
    "NEOSIGN_SMTP_PORT",
    "NEOSIGN_SMTP_USERNAME",
    "NEOSIGN_SMTP_PASSWORD"
)

foreach ($name in $userSettingNames) {
    if (-not $localVariables.ContainsKey($name)) {
        $value = [Environment]::GetEnvironmentVariable($name, "User")
        if ($null -ne $value) {
            [Environment]::SetEnvironmentVariable($name, $value, "Process")
        }
    }
}

# NEOSIGN PUBLIC URL PRIORITY FIX

$publicUrl = [Environment]::GetEnvironmentVariable(
    "NEOSIGN_PUBLIC_URL", "User"
)

if (-not [string]::IsNullOrWhiteSpace($publicUrl)) {
    $env:NEOSIGN_PUBLIC_URL = $publicUrl.TrimEnd('/')
}

$env:SERVER_PORT = "8081"
$env:SERVER_ADDRESS = "127.0.0.1"

Write-Host "NeoSign public URL: $env:NEOSIGN_PUBLIC_URL" -ForegroundColor Green

Set-Location $backendPath

.\mvnw.cmd spring-boot:run