# Stops everything dev-up.ps1 started: the backend window, the frontend window,
# and the Postgres + Keycloak Docker containers - and the dev-host.ps1 Cloudflare sharing link.
#
#   .\dev-down.ps1                 stop everything, including the sharing link
#   .\dev-down.ps1 -KeepSharing    stop the stack but keep the sharing link (dev-restart.ps1 uses
#                                  this, so the same link works again once the stack is back up)
param([switch]$KeepSharing)

$root = $PSScriptRoot
Set-Location $root

Get-CimInstance Win32_Process | Where-Object { $_.CommandLine -match 'mvnw.cmd spring-boot:run' } | ForEach-Object {
    Write-Host "Stopping backend (PID $($_.ProcessId))"
    taskkill /PID $_.ProcessId /T /F 2>$null | Out-Null
}

# The dev-host sharing server (vite.tunnel.config.ts) is handled below, not here.
# ONLY this project's frontend is stopped: a process counts when its command line holds THIS folder's
# path (dev-up.ps1's window logs into this folder; Vite itself runs from this folder's node_modules),
# or when it is the one listening on this project's Vite port. Another project's `npm run dev` or
# `vite` on the same laptop is never touched.
$vitePort = 5273
Get-CimInstance Win32_Process | Where-Object {
    $_.CommandLine -and
    ($_.CommandLine -match 'npm run dev' -or $_.CommandLine -match '\bvite\b') -and
    $_.CommandLine -notmatch 'vite\.tunnel\.config' -and
    $_.CommandLine.IndexOf($root, [System.StringComparison]::OrdinalIgnoreCase) -ge 0
} | ForEach-Object {
    Write-Host "Stopping frontend (PID $($_.ProcessId))"
    taskkill /PID $_.ProcessId /T /F 2>$null | Out-Null
}
# Whatever still holds this project's Vite port after that (e.g. a Vite started by hand from app/).
Get-NetTCPConnection -LocalPort $vitePort -State Listen -ErrorAction SilentlyContinue | ForEach-Object {
    Write-Host "Stopping the process on port $vitePort (PID $($_.OwningProcess))"
    taskkill /PID $_.OwningProcess /T /F 2>$null | Out-Null
}

docker compose down

# Only a Cloudflare tunnel that points at this project's tunnel port (5274) counts as ours.
$sharing = Get-CimInstance Win32_Process -Filter "Name = 'cloudflared.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match 'localhost:5274' }
if ($sharing -and -not $KeepSharing) {
    & (Join-Path $root 'dev-host.ps1') -Stop
} elseif ($sharing) {
    Write-Host "Keeping the dev-host sharing link (it works again once the stack is back up)."
}

Write-Host "All stopped."
