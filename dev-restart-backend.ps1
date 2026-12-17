# Restarts ONLY the backend (Spring Boot). Postgres, Keycloak and the frontend are left running.
#
#   .\dev-restart-backend.ps1
#
# What it does:
#   1. Stops the running backend window and anything still listening on port 8080.
#   2. Reads the same dev passwords and keys that dev-up.ps1 reads (docker\postgres\.env.local).
#   3. Opens a new backend window and writes its output to logs\backend.log.
#
# Run it from the project folder (the one that holds dev-up.ps1), not from api\.

$root = $PSScriptRoot
Set-Location $root

# 1. Stop the old backend ---------------------------------------------------------------
Get-CimInstance Win32_Process | Where-Object { $_.CommandLine -match 'mvnw.cmd spring-boot:run' } | ForEach-Object {
    Write-Host "Stopping backend window (PID $($_.ProcessId))"
    taskkill /PID $_.ProcessId /T /F 2>$null | Out-Null
}
Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue | ForEach-Object {
    Write-Host "Stopping the process on port 8080 (PID $($_.OwningProcess))"
    taskkill /PID $_.OwningProcess /T /F 2>$null | Out-Null
}
Start-Sleep -Seconds 3

# 2. Read the dev secrets (same file and names as dev-up.ps1) ---------------------------
$envFile = Join-Path $root 'docker\postgres\.env.local'
if (-not (Test-Path $envFile)) {
    Write-Error "docker\postgres\.env.local not found. Run .\docker\postgres\provision-edu-app.ps1 first."
    exit 1
}
function Read-EnvValue([string]$name) {
    $match = Get-Content $envFile | Select-String "^$name=(.*)$"
    if (-not $match) { return "" }
    return $match.Matches[0].Groups[1].Value
}
$eduAppPassword      = Read-EnvValue 'EDU_APP_PASSWORD'
$eduPlatformPassword = Read-EnvValue 'EDU_PLATFORM_PASSWORD'
$devBankKey          = Read-EnvValue 'DEV_BANK_ACCOUNT_KEY'
$devTempKey          = Read-EnvValue 'DEV_TEMP_PASSWORD_KEY'
foreach ($pair in @(@('EDU_APP_PASSWORD', $eduAppPassword), @('EDU_PLATFORM_PASSWORD', $eduPlatformPassword),
                    @('DEV_BANK_ACCOUNT_KEY', $devBankKey), @('DEV_TEMP_PASSWORD_KEY', $devTempKey))) {
    if ([string]::IsNullOrWhiteSpace($pair[1])) {
        Write-Error "$($pair[0]) is missing in $envFile. Run .\dev-up.ps1 once (it creates the keys), then try again."
        exit 1
    }
}

# 3. Start the backend in a new window ---------------------------------------------------
$logsDir = Join-Path $root 'logs'
New-Item -ItemType Directory -Force -Path $logsDir | Out-Null
$backendLog = Join-Path $logsDir 'backend.log'

$backendCmd = @"
`$env:SPRING_DATASOURCE_USERNAME = 'edu_app'
`$env:SPRING_DATASOURCE_PASSWORD = '$eduAppPassword'
`$env:PLATFORM_ADMIN_DATASOURCE_PASSWORD = '$eduPlatformPassword'
`$env:SPRING_PROFILES_ACTIVE = 'dev'
`$env:EDU360_BANK_ACCOUNT_ACTIVE_KEY_ID = 'dev-1'
`$env:EDU360_BANK_ACCOUNT_KEYS = 'dev-1:$devBankKey'
`$env:EDU360_TEMP_PASSWORD_KEY = '$devTempKey'
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev' 2>&1 | Tee-Object -FilePath '$backendLog'
"@
$proc = Start-Process powershell -ArgumentList '-NoExit', '-Command', $backendCmd -WorkingDirectory (Join-Path $root 'api') -PassThru
Start-Sleep -Seconds 3
if ($proc.HasExited) {
    Write-Warning "The backend window closed immediately (exit code $($proc.ExitCode)). Check the api folder."
    exit 1
}
Write-Host "Backend is starting in a new window. Wait until it says 'Started', then try again."
Write-Host "Log: $backendLog   (or .\dev-logs.ps1 backend -Follow)"
