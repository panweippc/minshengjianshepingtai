# MSJS database daily backup script (with offsite copy support)
#
# Usage (password is read from env var, never stored in this file):
#   $env:MYSQL_PWD = "<db-password>"
#   .\scripts\backup-db.ps1 -DbHost 192.168.2.14 -User dev_user -Database msjs -OutputDir sql
#   .\scripts\backup-db.ps1 -DbHost 192.168.2.14 -User dev_user -Database msjs -OutputDir sql -RemoteDir "\\<backup-server>\db-backup\msjs"
#
# Run this script on the server that has mysqldump (application/db server),
# from the project root folder (the folder containing scripts/).
#
# Level-3 compliance backup requirements:
#   1. Full backup at least once per day;
#   2. Backup files must be copied to storage different from the DB host;
#   3. Retention defaults to 30 days, expired files are removed automatically;
#   4. Restore drill at least once per quarter.
# Do not create scheduled tasks from this script; call it from your existing
# operations scheduler or backup platform.

param(
    [Parameter(Mandatory = $true)]
    [Alias('Host')]
    [string]$DbHost,

    [Parameter(Mandatory = $true)]
    [string]$User,

    [Parameter(Mandatory = $true)]
    [string]$Database,

    [string]$OutputDir = "sql",

    [string]$MysqldumpPath = "mysqldump",

    # Offsite backup folder (NAS / another server share, must be writable)
    [string]$RemoteDir = "",

    # Backup retention days
    [int]$RetentionDays = 30
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($env:MYSQL_PWD)) {
    throw "Environment variable MYSQL_PWD is required (database password); plain-text password is not stored in this script."
}

$dateText = Get-Date -Format "yyyyMMdd_HHmmss"
$fileName = "${Database}_backup_${dateText}.sql"
$pattern = "${Database}_backup_*.sql"

if (-not (Test-Path $OutputDir)) {
    New-Item -ItemType Directory -Path $OutputDir | Out-Null
}
$target = Join-Path $OutputDir $fileName

& $MysqldumpPath --host=$DbHost --user=$User --single-transaction --routines --triggers --events --no-tablespaces --set-gtid-purged=OFF --default-character-set=utf8mb4 "--result-file=$target" $Database

if ($LASTEXITCODE -ne 0) {
    throw "Database backup failed, exit code: $LASTEXITCODE"
}

$file = Get-Item $target
Write-Host "Local backup done: $($file.FullName) ($([math]::Round($file.Length / 1MB, 2)) MB)"

# Offsite copy: keep backup separated from the DB host
if (-not [string]::IsNullOrWhiteSpace($RemoteDir)) {
    if (-not (Test-Path $RemoteDir)) {
        throw "Offsite backup folder is not accessible, check network and share permissions: $RemoteDir"
    }
    Copy-Item -Path $target -Destination $RemoteDir -Force
    Write-Host "Offsite backup done: $RemoteDir\$fileName"
    Get-ChildItem -Path $RemoteDir -Filter $pattern -File |
        Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-$RetentionDays) } |
        ForEach-Object {
            Remove-Item $_.FullName -Force
            Write-Host "Removed expired offsite backup: $($_.Name)"
        }
} else {
    Write-Warning "RemoteDir is not set. Only local backup was created; Level-3 offsite backup requirement is NOT satisfied."
}

# Remove expired local backups
Get-ChildItem -Path $OutputDir -Filter $pattern -File |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-$RetentionDays) } |
    ForEach-Object {
        Remove-Item $_.FullName -Force
        Write-Host "Removed expired local backup: $($_.Name)"
    }
