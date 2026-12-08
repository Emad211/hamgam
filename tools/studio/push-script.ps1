# Sends a script from the PC to the teleprompter on the phone (Content Studio).
#   .\push-script.ps1 D:\ContentStudio\scripts\post-9.md          one file; its file name becomes the script title
#   .\push-script.ps1 D:\ContentStudio\scripts\*.md               several
# A script with the same title on the phone is replaced in place. The app imports on its next resume, so this script
# also brings the app to the front. Formats: .md .txt .docx .odt .rtf .html .pdf
param(
    [Parameter(Mandatory = $true, Position = 0, ValueFromRemainingArguments = $true)][string[]]$Path,
    [string]$Package = 'com.emadbuilds.hamgam',
    [string]$Device = '',
    [switch]$NoLaunch
)
$ErrorActionPreference = 'Stop'
function Invoke-Adb { if ($Device) { & adb -s $Device @args } else { & adb @args } }
$inbox = "/sdcard/Android/data/$Package/files/inbox"
Invoke-Adb shell mkdir -p $inbox | Out-Null
foreach ($p in $Path) {
    foreach ($f in Get-Item $p) {
        Invoke-Adb push $f.FullName "$inbox/$($f.Name)" | Out-Null
        Write-Host "pushed: $($f.Name)"
    }
}
if ($NoLaunch) { Write-Host 'queued: imported next time the app opens'; return }
# Bring the app to the front: a new intent pauses and resumes it, and onResume imports the inbox.
Invoke-Adb shell am start -n "$Package/com.olerast.suflyor.MainActivity" | Out-Null
Write-Host "opened $Package"
