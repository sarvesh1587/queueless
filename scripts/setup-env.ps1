# Creates .env from .env.example with a random value for every secret. Never overwrites an existing .env.
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
if (Test-Path .env) {
    Write-Host '.env already exists, so nothing was changed.'
    exit 0
}
$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$lines = Get-Content .env.example | ForEach-Object {
    if ($_ -match '=change-me$') {
        $bytes = New-Object byte[] 24
        $random.GetBytes($bytes)
        $_ -replace 'change-me$', (-join ($bytes | ForEach-Object { $_.ToString('x2') }))
    } else { $_ }
}
# No byte order mark: Docker Compose would read it as part of the first name.
[System.IO.File]::WriteAllText((Join-Path (Get-Location) '.env'), ($lines -join "`n") + "`n")
Write-Host 'Created .env. Your first sign-in is BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD in that file.'
