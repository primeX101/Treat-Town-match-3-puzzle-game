# Creates Treat Town's Play upload key in keys\treattown-upload.jks with a random password,
# and stores the password in local.properties (git-ignored). Run it once, yourself:
#   powershell -ExecutionPolicy Bypass -File tools\release\create-upload-key.ps1
# Afterwards: back up keys\treattown-upload.jks AND the password (copy it from
# local.properties into your password manager). Losing either means asking Google for a reset.

$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$keystore = Join-Path $root 'keys\treattown-upload.jks'
$props = Join-Path $root 'local.properties'
$keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'

if (Test-Path $keystore) { Write-Host "An upload key already exists: $keystore (nothing changed)."; exit 0 }
if ((Get-Content $props -Raw) -match '(?m)^release\.storePassword=') { Write-Host 'local.properties already has a release password; remove it first if you want a new key.'; exit 1 }

# 32 random characters from a cryptographic generator (letters and digits only, so the
# properties file needs no escaping).
$alphabet = [char[]]'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$password = -join ($bytes | ForEach-Object { $alphabet[$_ % $alphabet.Length] })

New-Item -ItemType Directory -Force (Split-Path $keystore) | Out-Null
& $keytool -genkeypair -keystore $keystore -alias upload -keyalg RSA -keysize 4096 -validity 10000 `
    -storepass $password -keypass $password -dname 'CN=Treat Town, O=Treat Town' | Out-Null
if (-not (Test-Path $keystore)) { throw 'keytool did not create the key.' }

Add-Content $props "release.storePassword=$password`nrelease.keyPassword=$password"
Write-Host "Upload key created: $keystore"
Write-Host 'Password saved in local.properties (release.storePassword). Copy it into your password manager'
Write-Host 'and back up the .jks file somewhere safe (not in git).'
