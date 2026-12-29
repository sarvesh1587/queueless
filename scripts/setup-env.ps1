# Creates .env from .env.example with a random value for every secret. In an existing .env it only adds the settings
# that a newer version introduced, and never changes a value that is already there.
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
function Add-Secret([string]$line) {
    if ($line -notmatch '=change-me$') { return $line }
    $bytes = New-Object byte[] 24
    $random.GetBytes($bytes)
    return $line -replace 'change-me$', (-join ($bytes | ForEach-Object { $_.ToString('x2') }))
}
# No byte order mark: Docker Compose would read it as part of the first name.
$path = Join-Path (Get-Location) '.env'
$example = Get-Content .env.example
if (-not (Test-Path .env)) {
    $lines = $example | ForEach-Object { Add-Secret $_ }
    [System.IO.File]::WriteAllText($path, ($lines -join "`n") + "`n")
    Write-Host 'Created .env. Your first sign-in is BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD in that file.'
    exit 0
}
$known = Get-Content .env | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object { $_.Split('=')[0] }
$missing = @($example | Where-Object { $_ -match '^[A-Z_]+=' -and $known -notcontains $_.Split('=')[0] })
if ($missing.Count -eq 0) {
    Write-Host '.env already has every setting, so nothing was changed.'
} else {
    $lines = $missing | ForEach-Object { Add-Secret $_ }
    [System.IO.File]::AppendAllText($path, "`n" + ($lines -join "`n") + "`n")
    Write-Host ('Added to .env: ' + (($missing | ForEach-Object { $_.Split('=')[0] }) -join ' '))
}
