$ErrorActionPreference = "Stop"

$projectRoot = $PSScriptRoot
$backendPath = Join-Path $projectRoot "neosign-api"
$envFile = Join-Path $backendPath ".env.local"

if (-not (Test-Path $envFile)) {
    throw "Missing secrets file: $envFile"
}

Get-Content $envFile | ForEach-Object {
    $line = $_.Trim()

    if ($line -and -not $line.StartsWith("#")) {
        $parts = $line -split "=", 2

        if ($parts.Count -eq 2) {
            [Environment]::SetEnvironmentVariable(
                $parts[0].Trim(),
                $parts[1].Trim(),
                "Process"
            )
        }
    }
}

# Always use the project file as the source of local secrets. This prevents a
# stale JWT_SECRET inherited from an earlier PowerShell window from winning.
$fileJwtSecret = $null
Get-Content $envFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and -not $line.StartsWith("#")) {
        $parts = $line -split "=", 2
        if ($parts.Count -eq 2 -and $parts[0].Trim() -eq "JWT_SECRET") {
            $fileJwtSecret = $parts[1].Trim().Trim('"').Trim("'")
        }
    }
}

if ($fileJwtSecret) {
    [Environment]::SetEnvironmentVariable("JWT_SECRET", $fileJwtSecret, "Process")
}

$jwtSecret = [Environment]::GetEnvironmentVariable("JWT_SECRET", "Process")
if ([string]::IsNullOrWhiteSpace($jwtSecret)) {
    throw "JWT_SECRET is missing from $envFile. It must be Base64 for exactly 32 bytes. Generate one with: [Convert]::ToBase64String([byte[]](1..32 | ForEach-Object { Get-Random -Maximum 256 }))"
}

try {
    $jwtBytes = [Convert]::FromBase64String($jwtSecret)
} catch {
    throw "JWT_SECRET in $envFile is not valid standard Base64. Generate a new value with: [Convert]::ToBase64String([byte[]](1..32 | ForEach-Object { Get-Random -Maximum 256 }))"
}

if ($jwtBytes.Length -ne 32) {
    throw "JWT_SECRET in $envFile must decode to exactly 32 bytes; it currently decodes to $($jwtBytes.Length) bytes."
}

Set-Location $backendPath

.\mvnw.cmd spring-boot:run
