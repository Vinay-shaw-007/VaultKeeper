# Pads raw device screenshots into Play-compliant listing images.
#
# Why this exists: Play requires a screenshot's longer side to be at most twice its
# shorter side. The SM-S928B captures at 1080x2340, which is 2.17x, so raw captures are
# rejected outright. Padding to 1320x2340 (1.77x) keeps every pixel of the app -- the
# black bars are invisible against the app's own near-black ground, whereas cropping to
# a legal ratio would have to eat either the app bar or the floating action button.
#
# Output is 24-bit PNG with no alpha channel, because Play rejects transparency.
#
# Usage, from the repository root:
#   powershell -File playstore\pad-screenshots.ps1 <rawDir> [outDir]
#
# Capture the raw images with SysUI demo mode enabled so notification icons are absent:
#   adb shell settings put global sysui_demo_allowed 1
#   adb shell am broadcast -a com.android.systemui.demo -e command enter
#   adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
#   adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
#   adb shell am broadcast -a com.android.systemui.demo -e command status \
#     -e volume hide -e bluetooth hide -e location hide -e alarm hide -e sync hide -e tty hide
#   ... and `-e command exit` afterwards.
# One UI honours the notification and battery commands but ignores the clock one.
#
# The `status ... hide` line is not optional on this device and was learned the hard way while
# retaking 06-app-lock: One UI leaves a persistent OEM glyph in the status bar that
# `notifications visible false` does not clear, because it occupies a status slot rather than a
# notification one. Without that line the retaken frame carries an icon the other seven do not.

param(
    [Parameter(Mandatory = $true)][string]$RawDir,
    [string]$OutDir = "playstore\screenshots"
)

Add-Type -AssemblyName System.Drawing

$map = @{
    "raw-01-list.png"       = "01-vault-list.png"
    "raw-02-detail.png"     = "02-credential-detail.png"
    "raw-03-addform.png"    = "03-add-credential.png"
    "raw-04-groups.png"     = "04-manage-groups.png"
    "raw-05-backup.png"     = "05-encrypted-backup.png"
    "raw-06-lock.png"       = "06-app-lock.png"
    "raw-07-onboarding.png" = "07-onboarding.png"
    "raw-08-generator.png"  = "08-password-generator.png"
}

if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Force $OutDir | Out-Null }

$targetW = 1320
$targetH = 2340

foreach ($k in $map.Keys | Sort-Object) {
    $in = Join-Path $RawDir $k
    if (-not (Test-Path $in)) { Write-Output "MISSING $k"; continue }

    $img = [System.Drawing.Image]::FromFile($in)
    $bmp = New-Object System.Drawing.Bitmap($targetW, $targetH, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.Clear([System.Drawing.Color]::Black)
    $g.DrawImage($img, [int](($targetW - $img.Width) / 2), 0, $img.Width, $img.Height)
    $g.Dispose()

    $out = Join-Path $OutDir $map[$k]
    $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
    $img.Dispose()

    $fi = Get-Item $out
    Write-Output ("{0}  {1}x{2}  {3} KB" -f $map[$k], $targetW, $targetH, [math]::Round($fi.Length / 1KB))
}
