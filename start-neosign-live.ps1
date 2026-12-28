$ErrorActionPreference = "Stop"

$root = $PSScriptRoot
$deployment = Join-Path $root "neosign-deployment\docker-compose.yml"
$deploymentEnv = Join-Path $root "neosign-deployment\.env"
$apiEnv = Join-Path $root "neosign-api\.env.local"
$web = Join-Path $root "neosign-web"
$cloudflared = (Get-Command cloudflared.exe -ErrorAction Stop).Source
$runtime = Join-Path $env:TEMP "neosign-cloudflared"
$stdout = Join-Path $runtime "stdout.log"
$stderr = Join-Path $runtime "stderr.log"

function Stop-PortOwner([int]$port) {
    Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -ExpandProperty OwningProcess -Unique |
        ForEach-Object { Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue }
}

function Wait-ForPort([int]$port, [int]$seconds, [string]$label) {
    for ($i = 0; $i -lt $seconds; $i++) {
        if (Test-NetConnection 127.0.0.1 -Port $port -InformationLevel Quiet) { return }
        Start-Sleep -Seconds 1
    }
    throw "$label did not start on port $port. Check the service window for the error."
}

Stop-PortOwner 4200
Stop-PortOwner 8081
Get-Process cloudflared -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue

Write-Host "Starting MySQL..."
docker compose --env-file $deploymentEnv -f $deployment up -d mysql
if ($LASTEXITCODE -ne 0) { throw "Docker MySQL could not be started." }

Write-Host "Starting Angular frontend..."
Start-Process cmd.exe -ArgumentList "/k", "cd /d `"$web`" && npx.cmd ng serve --proxy-config proxy.conf.json --allowed-hosts=true" | Out-Null

Wait-ForPort 4200 60 "Angular frontend"

New-Item -ItemType Directory -Force -Path $runtime | Out-Null
Remove-Item $stdout, $stderr -Force -ErrorAction SilentlyContinue
Write-Host "Creating Cloudflare quick tunnel..."
Start-Process -FilePath $cloudflared -ArgumentList "tunnel", "--url", "http://127.0.0.1:4200" -RedirectStandardOutput $stdout -RedirectStandardError $stderr | Out-Null

$publicUrl = $null
for ($i = 0; $i -lt 45 -and -not $publicUrl; $i++) {
    Start-Sleep -Seconds 1
    $text = ((Get-Content $stdout, $stderr -Raw -ErrorAction SilentlyContinue) -join "`n")
    $match = [regex]::Match($text, 'https://[a-z0-9-]+\.trycloudflare\.com')
    if ($match.Success) { $publicUrl = $match.Value }
}
if (-not $publicUrl) { throw "Cloudflare did not return a public URL. Check $stderr" }

$lines = @(Get-Content $apiEnv -ErrorAction Stop)
$found = $false
$lines = $lines | ForEach-Object {
    if ($_ -match '^NEOSIGN_PUBLIC_URL=') {
        $found = $true
        "NEOSIGN_PUBLIC_URL=$publicUrl"
    } else { $_ }
}
if (-not $found) { $lines += "NEOSIGN_PUBLIC_URL=$publicUrl" }
Set-Content -Path $apiEnv -Value $lines

Write-Host "Starting API with public URL: $publicUrl"
Start-Process cmd.exe -ArgumentList "/k", "call `"$root\start-backend.cmd`"" | Out-Null
Wait-ForPort 8081 90 "NeoSign API"

try {
    $health = Invoke-WebRequest -Uri "http://127.0.0.1:8081/actuator/health" -UseBasicParsing -TimeoutSec 10
    if ($health.StatusCode -ne 200) { throw "HTTP $($health.StatusCode)" }
} catch {
    throw "NeoSign API is listening but health check failed: $($_.Exception.Message)"
}

$publicReady = $false
for ($i = 0; $i -lt 45 -and -not $publicReady; $i++) {
    try {
        $publicCheck = Invoke-WebRequest -Uri $publicUrl -UseBasicParsing -TimeoutSec 10
        if ($publicCheck.StatusCode -eq 200) { $publicReady = $true }
    } catch {
        Start-Sleep -Seconds 2
    }
}
if (-not $publicReady) {
    throw "Cloudflare URL was created but did not become reachable after 90 seconds: $publicUrl. Check $stderr"
}

Write-Host ""
Write-Host "NeoSign is ready. Open: $publicUrl"
Write-Host "Guest signing route: $publicUrl/guest-sign#<guest-token>"
Write-Host "Keep this window and the Cloudflare process running."
Write-Host "Old invitation links contain the old tunnel hostname; resend those invitations."
Read-Host "Press Enter to close this launcher window (services keep running)"
