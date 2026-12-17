# Upload only the Hamgam signing secrets. Run from a trusted local checkout.
param([Parameter(Mandatory)][ValidateSet('Emad211/hamgam')][string]$Repo)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$KeystoreProperties = Join-Path $root 'keystore.properties'
if (-not (Test-Path $KeystoreProperties)) { throw "No $KeystoreProperties (storeFile, storePassword, keyAlias, keyPassword)" }
$props = @{}
foreach ($line in Get-Content $KeystoreProperties -Encoding UTF8) {
    if ($line -match '^\s*([^#!=\s]+)\s*=\s*(.*)$') { $props[$Matches[1]] = $Matches[2] -replace '\\(.)', '$1' }
}
foreach ($k in 'storeFile', 'storePassword', 'keyAlias', 'keyPassword') {
    if (-not $props[$k]) { throw "keystore.properties has no $k" }
}
$jks = $props['storeFile']
if (-not [IO.Path]::IsPathRooted($jks)) { $jks = Join-Path $root $jks }
$expected = 'cdb36fbc45764fcb7e5494752371d2cac93c2a34962c162aee574d4e34a80ee0'
try {
    $env:HAMGAM_VERIFY_STORE_PASS = $props['storePassword']
    $info = & keytool -list -v -keystore $jks -alias $props['keyAlias'] -storepass:env HAMGAM_VERIFY_STORE_PASS
    if ($LASTEXITCODE -ne 0 -or !(($info -join '').Replace(':','') -match $expected)) {
        throw 'Signing certificate does not match Hamgam on Bazaar.'
    }
} finally {
    Remove-Item Env:HAMGAM_VERIFY_STORE_PASS -ErrorAction SilentlyContinue
}
$secrets = [ordered]@{
    KEYSTORE_BASE64   = [Convert]::ToBase64String([IO.File]::ReadAllBytes($jks))
    KEYSTORE_PASSWORD = $props['storePassword']
    KEY_ALIAS         = $props['keyAlias']
    KEY_PASSWORD      = $props['keyPassword']
}
# Values go through stdin: Windows PowerShell 5.1 mangles quotes and trailing backslashes in native arguments,
# and nothing shows up in the process list. gh drops the trailing newline PowerShell adds.
$OutputEncoding = New-Object System.Text.UTF8Encoding($false)
foreach ($name in $secrets.Keys) {
    $secrets[$name] | & gh secret set $name --repo $Repo --app actions | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Could not set secret $name" }
    Write-Host "secret set: $name"
}
