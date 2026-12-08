# One-time: creates Hamgam's release signing key and keystore.properties (both gitignored).
# You type the password yourself; keep the .keystore file and the password safe forever:
# every future update of the published app must be signed with this same key.
#   .\make-release-key.ps1
param([string]$Alias = 'hamgam')
$ErrorActionPreference = 'Stop'
$root = Resolve-Path "$PSScriptRoot\..\.."
$store = Join-Path $root 'hamgam-release.keystore'
if (Test-Path $store) { throw "$store already exists: keep using it." }
$secure = Read-Host 'Password for the new key (at least 6 characters)' -AsSecureString
$pass = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
& keytool -genkeypair -v -keystore $store -alias $Alias -keyalg RSA -keysize 4096 -validity 10000 `
    -storepass $pass -keypass $pass -dname 'CN=Emad Karimi, O=Hamgam'
@"
storeFile=$($store -replace '\\', '/')
storePassword=$pass
keyAlias=$Alias
keyPassword=$pass
"@ | Set-Content -Encoding ASCII (Join-Path $root 'keystore.properties')
Write-Host "Done. Back up $store and your password. Build: .\gradlew.bat assembleRelease"
