[CmdletBinding()]
param([switch]$Load)
$ErrorActionPreference = 'Stop'
$directory = Join-Path $PSScriptRoot '.local'
$file = Join-Path $directory 'smtp.json'

if ($Load -and (![string]::IsNullOrWhiteSpace($env:SMTP_HOST) -or !(Test-Path -LiteralPath $file -PathType Leaf))) {
    return
}
if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw '本机加密配置仅支持 Windows。其他平台请使用 SMTP 环境变量，详见 MAIL.md。'
}

function Assert-GuildMailConfig($config) {
    if ([Uri]::CheckHostName($config.host) -eq [UriHostNameType]::Unknown) {
        throw 'SMTP 主机名无效。只填写主机名，不加协议或端口。'
    }
    if ($config.port -notmatch '^\d{1,5}$' -or [int]$config.port -lt 1 -or [int]$config.port -gt 65535) {
        throw '端口必须在 1 至 65535 之间。'
    }
    if ($config.security -notin @('ssl','starttls')) { throw '加密方式应为 ssl 或 starttls。' }
    if ([string]::IsNullOrWhiteSpace($config.username) -or $config.username -match '[\r\n]') {
        throw '请填写 SMTP 登录账号。'
    }
    try {
        $address = [System.Net.Mail.MailAddress]::new($config.from)
        if ($address.Address -ne $config.from -or $config.from -match '[\r\n]') { throw 'invalid' }
    } catch {
        throw '请填写发信邮箱地址，不加显示名称。'
    }
}

if ($Load) {
    # forum.ps1 passes these to the child process and then restores its environment.
    try {
        $settings = Get-Content -LiteralPath $file -Raw -Encoding UTF8 | ConvertFrom-Json
        Assert-GuildMailConfig $settings
        $secret = ConvertTo-SecureString -String $settings.password
    } catch {
        throw '无法载入发信配置。请用配置时的 Windows 账户启动，或重新运行 .\setup-mail.ps1。'
    }
    try {
        $env:SMTP_HOST = $settings.host
        $env:SMTP_PORT = [string]$settings.port
        $env:SMTP_SECURITY = $settings.security
        $env:SMTP_USERNAME = $settings.username
        $env:SMTP_FROM = $settings.from
        $env:SMTP_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
    } finally {
        $secret.Dispose()
    }
    return
}

Write-Host '失业者公会 · 设置发信邮箱'
Write-Host '发信邮箱用于给用户发送验证码。请使用专用授权码，勿在聊天中提供。'
if (Test-Path -LiteralPath $file) {
    if ((Read-Host '本机已有配置，重新设置并替换？输入 Y 确认，直接回车取消') -ne 'Y') { return }
}
Write-Host '1. QQ 邮箱    2. 163 邮箱    3. 自定义 SMTP'
$choice = (Read-Host '选择发信服务（1 / 2 / 3）').Trim()
$security = 'ssl'
$port = '465'
switch ($choice) {
    '1' { $smtpHost = 'smtp.qq.com' }
    '2' { $smtpHost = 'smtp.163.com' }
    '3' {
        $smtpHost = (Read-Host 'SMTP 主机名').Trim()
        $security = (Read-Host '加密方式（ssl / starttls）').Trim().ToLowerInvariant()
        $defaultPort = if ($security -eq 'starttls') { '587' } else { '465' }
        $port = (Read-Host "端口（回车使用 $defaultPort）").Trim()
        if (!$port) { $port = $defaultPort }
    }
    default { throw '请选择 1、2 或 3。' }
}
$from = (Read-Host '完整的发信邮箱地址').Trim()
$username = $from
if ($choice -eq '3') {
    $customUser = (Read-Host 'SMTP 登录账号（回车使用发信邮箱地址）').Trim()
    if ($customUser) { $username = $customUser }
}
$settings = [ordered]@{
    host = $smtpHost
    port = $port
    security = $security
    username = $username
    from = $from
}
Assert-GuildMailConfig $settings
$settings.port = [int]$port
$secret = Read-Host 'SMTP 授权码或应用专用密码（隐藏输入）' -AsSecureString
try {
    if (!$secret.Length) { throw '授权码不能为空，未更改配置。' }
    $settings['password'] = ConvertFrom-SecureString -SecureString $secret
} finally {
    $secret.Dispose()
}
New-Item -ItemType Directory -Path $directory -Force | Out-Null
$settings | ConvertTo-Json | Set-Content -LiteralPath $file -Encoding UTF8
Write-Host '已保存本机配置，尚未发信。运行 .\forum.ps1 stop 后再运行 .\forum.ps1 start 生效。'
if (![string]::IsNullOrWhiteSpace($env:SMTP_HOST)) {
    Write-Warning '当前会话已设置 SMTP_HOST，启动时会优先使用环境变量。'
}
