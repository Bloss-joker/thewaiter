# Windows / local development only. The script never manages the system MySQL service.
param([ValidateSet('start','stop','restart','build','test')][string]$Action='start')
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$local = Join-Path $PSScriptRoot '.local'
$pidFile = Join-Path $local 'server.pid'
$site = 'http://127.0.0.1:8186/'
$jar = 'target/guild-board.jar'

function Get-ForumProcess {
    if (Test-Path -LiteralPath $pidFile) {
        $processId = [int](Get-Content -LiteralPath $pidFile -Raw)
        $info = Get-CimInstance Win32_Process -Filter "ProcessId=$processId"
        if ($info.Name -eq 'java.exe' -and $info.CommandLine.Contains('target/guild-board.jar')) {
            return Get-Process -Id $processId -ErrorAction SilentlyContinue
        }
    }
}

function Invoke-ForumBuild([switch]$Tests) {
    $maven = Get-Command mvn.cmd -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -First 1
    if (!$maven) {
        $maven = Get-ChildItem "$HOME\.m2\wrapper\dists" -Recurse -Filter mvn.cmd -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty FullName -First 1
    }
    if (!$maven) { throw 'Please install Maven 3.9 or put mvn.cmd on PATH.' }
    $tasks = @('-DskipTests','package')
    if ($Tests) {
        & "$PSScriptRoot\database.ps1" -Test
        $env:GUILD_TEST_URL = $env:DB_URL
        $tasks = @('test')
    }
    & $maven -o -s offline.xml @tasks
    if ($LASTEXITCODE) {
        Write-Host 'Offline Maven build failed. Retrying with the configured repositories.'
        & $maven @tasks
        if ($LASTEXITCODE) { throw 'Maven build failed.' }
    }
}

$instance = Get-ForumProcess
if ($Action -eq 'test') {
    Invoke-ForumBuild -Tests
    return
}
if ($Action -eq 'build') {
    if ($instance) { throw 'Stop the local application before replacing its jar, or use restart.' }
    Invoke-ForumBuild
    return
}
if ($Action -in @('stop','restart')) {
    if ($instance) {
        Stop-Process -Id $instance.Id
        if (!$instance.WaitForExit(15000)) { throw 'Java is still stopping.' }
        Write-Host 'Stopped forum web server.'
    }
    if ($Action -eq 'stop') {
        & "$PSScriptRoot\database.ps1" -Stop
        return
    }
} elseif ($instance) {
    Write-Host "Forum already started at $site"
    return
}
if ([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() | Where-Object { $_.Port -eq 8186 }) {
    throw 'Port 8186 is in use by another process.'
}
if (!(Test-Path -LiteralPath $jar) -or $Action -eq 'restart') { Invoke-ForumBuild }
& "$PSScriptRoot\database.ps1"
$env:SERVER_ADDRESS='127.0.0.1'
$env:SERVER_PORT='8186'
$smtpEnvironment = @{}
foreach ($key in @('SMTP_HOST','SMTP_PORT','SMTP_SECURITY','SMTP_USERNAME','SMTP_FROM','SMTP_PASSWORD')) {
    $smtpEnvironment[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
}
try {
    & "$PSScriptRoot\setup-mail.ps1" -Load
    $process = Start-Process -FilePath 'java.exe' -ArgumentList '-jar',$jar -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput "$local\server.log" -RedirectStandardError "$local\errors.log"
} finally {
    foreach ($key in $smtpEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($key, $smtpEnvironment[$key], 'Process')
    }
    $smtpEnvironment.Clear()
}
Set-Content -LiteralPath $pidFile -Value $process.Id -Encoding ascii
for ($i=0; $i -lt 60 -and !$process.HasExited; $i++) {
    Start-Sleep -Milliseconds 500
    try {
        if ((Invoke-WebRequest -Uri $site -UseBasicParsing -TimeoutSec 2).StatusCode -eq 200) {
            Write-Host "Forum ready at $site"
            return
        }
    } catch { continue }
}
throw 'Forum failed to start. See .local/server.log and .local/errors.log.'
