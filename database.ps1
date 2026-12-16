# Private MySQL instance for local development. No changes to installed services.
param([switch]$Stop, [switch]$Test)
$ErrorActionPreference = 'Stop'
$base = if ($env:MYSQL_HOME) { $env:MYSQL_HOME } else { "$env:ProgramFiles\MySQL\MySQL Server 8.4" }
$server = Join-Path $base 'bin\mysqld.exe'
$client = Join-Path $base 'bin\mysql.exe'
$admin = Join-Path $base 'bin\mysqladmin.exe'
if (!(Test-Path -LiteralPath $server)) { throw "Set MYSQL_HOME to the MySQL installation folder." }
$local = Join-Path $PSScriptRoot '.local'
$data = Join-Path $local 'mysql'
$key = Join-Path $local 'db.key'
$init = Join-Path $local 'first-boot.sql'
$pidFile = Join-Path $data 'mysql.pid'
$port = 33864
$rootConf = Join-Path $local 'admin.cnf'
function Test-ForumPort {
    return [bool]([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() | Where-Object { $_.Port -eq $port })
}
function Test-ForumInstance {
    if (!(Test-Path -LiteralPath $pidFile)) { return $false }
    $instance = Get-Process -Id ([int](Get-Content $pidFile -Raw)) -ErrorAction SilentlyContinue
    return ($instance -and $instance.ProcessName -eq 'mysqld' -and (Test-ForumPort))
}
function New-ForumKey {
    $buffer = New-Object byte[] 24
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($buffer)
    $random.Dispose()
    return [Convert]::ToBase64String($buffer)
}
if ($Stop) {
    if (Test-ForumInstance) {
        $mysqlProcess = Get-Process -Id ([int](Get-Content $pidFile -Raw))
        Push-Location $local
        try { & $admin --defaults-file=admin.cnf shutdown } finally { Pop-Location }
        if ($LASTEXITCODE) { throw 'Could not stop the private MySQL instance.' }
        if (!$mysqlProcess.WaitForExit(20000)) { throw 'MySQL is still stopping.' }
        Write-Host 'Forum MySQL stopped.'
    }
    return
}
if (!(Test-ForumInstance)) {
    if (Test-ForumPort) { throw "Port $port is already in use." }
    New-Item -ItemType Directory -Force -Path $local | Out-Null
    if (!(Test-Path -LiteralPath $data)) {
        $rootPassword = New-ForumKey
        $appPassword = New-ForumKey
        Set-Content -LiteralPath $key -Value $appPassword -Encoding ascii
        Set-Content -LiteralPath $rootConf -Value @("[client]","host=127.0.0.1","port=$port","user=root","password=$rootPassword","protocol=tcp") -Encoding ascii
        Set-Content -LiteralPath $init -Encoding ascii -Value @(
            "ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootPassword';",
            "CREATE DATABASE guild_board CHARACTER SET utf8mb4;",
            "CREATE DATABASE guild_test CHARACTER SET utf8mb4;",
            "CREATE USER 'guild'@'127.0.0.1' IDENTIFIED BY '$appPassword';",
            "GRANT ALL ON guild_board.* TO 'guild'@'127.0.0.1';",
            "GRANT ALL ON guild_test.* TO 'guild'@'127.0.0.1';"
        )
        Push-Location $local
        try { & $server --no-defaults --initialize-insecure "--basedir=$base" --datadir=./mysql --log-error=init.log } finally { Pop-Location }
        if ($LASTEXITCODE) { throw 'Failed to initialize MySQL. See .local/mysql/init.log.' }
    }
    if (!(Test-Path -LiteralPath $key)) { throw 'Missing private MySQL credentials.' }
    $arguments = @('--no-defaults', "--basedir=""$base""", '--datadir=./mysql', '--pid-file=mysql.pid', '--log-error=mysql.log',
        "--port=$port", '--bind-address=127.0.0.1', '--mysqlx=OFF', '--innodb-buffer-pool-size=64M', '--max-connections=40')
    if (Test-Path -LiteralPath $init) { $arguments += '--init-file=../first-boot.sql' }
    $process = Start-Process -FilePath $server -ArgumentList $arguments -WorkingDirectory $local -WindowStyle Hidden -PassThru -RedirectStandardError "$local\mysql-stderr.log"
    for ($i = 0; $i -lt 100 -and !$process.HasExited; $i++) {
        Start-Sleep -Milliseconds 250
        if (Test-ForumInstance) { break }
    }
    if (!(Test-ForumInstance)) { throw 'Private MySQL did not start. See .local/mysql/mysql.log.' }
    Push-Location $local
    try { & $client --defaults-file=admin.cnf --execute="SELECT 1 FROM DUAL" --database=guild_board | Out-Null } finally { Pop-Location }
    if ($LASTEXITCODE) { throw 'Failed to verify forum database.' }
    if (Test-Path -LiteralPath $init) { Remove-Item -LiteralPath $init }
}
$database = if ($Test) { 'guild_test' } else { 'guild_board' }
$env:DB_URL = "jdbc:mysql://127.0.0.1:$port/$($database)?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8"
$env:DB_USER = 'guild'
$env:DB_PASSWORD = (Get-Content -LiteralPath $key -Raw).Trim()
Write-Host "MySQL ready on 127.0.0.1:$port ($database)."
