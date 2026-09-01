# Renders the 1024x500 Play Store feature graphic.
#
# Play requires this asset and no Gradle task produces it, the same situation as
# icon-512.png. It is built from the same 108-unit shield geometry as the launcher
# icon (res/values/icon_paths.xml) and the same gradient stops as the icon's two
# drawables, so the store art and the installed icon cannot drift apart.
#
# Two constraints shape the layout. Play crops and overlays this image differently
# across its surfaces, so nothing load-bearing sits near an edge. And it is displayed
# small, which is why the wordmark is set as large as it is and the tagline stack is
# only two lines.
#
# The keyhole is a hole, not a drawn shape: both subpaths go into one GraphicsPath
# with FillMode.Alternate, GDI+'s name for the SVG evenOdd rule the icon uses.
# Painting a keyhole on top of a filled shield would break the moment the background
# behind it changed.
#
# This file is deliberately pure ASCII. PowerShell 5.1 reads an unmarked .ps1 as ANSI,
# so a UTF-8 character typed literally here arrives as mojibake in the rendered image
# -- which is exactly what happened to the middot separator on the first attempt. Any
# non-ASCII character must be built with [char] instead.
#
# Usage, from the repository root:
#   powershell -File playstore\render-feature-graphic.ps1

param(
    [string]$OutFile = "playstore\feature-graphic.png"
)

Add-Type -AssemblyName System.Drawing

$W = 1024
$H = 500

$bmp = New-Object System.Drawing.Bitmap($W, $H, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic

# --- background: the icon's diagonal gradient, corner to corner -----------------
$rect = New-Object System.Drawing.Rectangle(0, 0, $W, $H)
$brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    (New-Object System.Drawing.Point(0, 0)),
    (New-Object System.Drawing.Point($W, $H)),
    [System.Drawing.Color]::FromArgb(255, 15, 16, 53),
    [System.Drawing.Color]::FromArgb(255, 123, 92, 255))
$blend = New-Object System.Drawing.Drawing2D.ColorBlend(3)
$blend.Colors = @(
    [System.Drawing.Color]::FromArgb(255, 15, 16, 53),
    [System.Drawing.Color]::FromArgb(255, 61, 47, 214),
    [System.Drawing.Color]::FromArgb(255, 123, 92, 255))
$blend.Positions = @(0.0, 0.62, 1.0)
$brush.InterpolationColors = $blend
$g.FillRectangle($brush, $rect)
$brush.Dispose()

# --- cyan glow, the icon's radial accent ---------------------------------------
$glowPath = New-Object System.Drawing.Drawing2D.GraphicsPath
$glowPath.AddEllipse(-140, -260, 900, 900)
$glow = New-Object System.Drawing.Drawing2D.PathGradientBrush($glowPath)
$glow.CenterColor = [System.Drawing.Color]::FromArgb(56, 0, 229, 255)
$glow.SurroundColors = @([System.Drawing.Color]::FromArgb(0, 0, 229, 255))
$g.FillPath($glow, $glowPath)
$glow.Dispose()
$glowPath.Dispose()

# --- shield, from res/values/icon_paths.xml ------------------------------------
$shield = New-Object System.Drawing.Drawing2D.GraphicsPath
$shield.FillMode = [System.Drawing.Drawing2D.FillMode]::Alternate

$outline = @(
    (New-Object System.Drawing.PointF(36.80, 30.20)),
    (New-Object System.Drawing.PointF(71.20, 30.20)),
    (New-Object System.Drawing.PointF(74.40, 34.50)),
    (New-Object System.Drawing.PointF(74.40, 55.70)),
    (New-Object System.Drawing.PointF(54.00, 78.65)),
    (New-Object System.Drawing.PointF(33.60, 55.70)),
    (New-Object System.Drawing.PointF(33.60, 34.50)))
$shield.AddPolygon($outline)

$shield.StartFigure()
$shield.AddBezier(56.30, 54.85, 59.16, 53.75, 60.83, 50.75, 60.26, 47.74)
$shield.AddBezier(60.26, 47.74, 59.70, 44.72, 57.07, 42.53, 54.00, 42.53)
$shield.AddBezier(54.00, 42.53, 50.93, 42.53, 48.30, 44.72, 47.74, 47.74)
$shield.AddBezier(47.74, 47.74, 47.17, 50.75, 48.84, 53.75, 51.71, 54.85)
$shield.AddLine(51.71, 54.85, 49.92, 65.05)
$shield.AddLine(49.92, 65.05, 58.08, 65.05)
$shield.CloseFigure()

# The icon fills the shield with a vertical gradient rather than flat white. The brush
# is defined in the 108-unit viewport, so the transform below scales it along with the
# path and the two assets stay identical.
$fill = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    (New-Object System.Drawing.PointF(54.0, 30.2)),
    (New-Object System.Drawing.PointF(54.0, 78.65)),
    [System.Drawing.Color]::FromArgb(255, 255, 255, 255),
    [System.Drawing.Color]::FromArgb(255, 220, 228, 255))

$state = $g.Save()
$scale = 6.1
$g.TranslateTransform(240.0, 250.0)
$g.ScaleTransform($scale, $scale)
$g.TranslateTransform(-54.0, -54.425)
$g.FillPath($fill, $shield)
$g.Restore($state)
$fill.Dispose()
$shield.Dispose()

# --- wordmark and taglines -----------------------------------------------------
$fName = New-Object System.Drawing.Font("Segoe UI", 58, [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
$fLead = New-Object System.Drawing.Font("Segoe UI", 30, [System.Drawing.FontStyle]::Regular, [System.Drawing.GraphicsUnit]::Pixel)
$fSub  = New-Object System.Drawing.Font("Segoe UI", 23, [System.Drawing.FontStyle]::Regular, [System.Drawing.GraphicsUnit]::Pixel)

$bName = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 255, 255, 255))
$bLead = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(240, 226, 230, 255))
$bSub  = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(210, 150, 232, 255))

$dot = [char]0x00B7
$x = 432
$g.DrawString("VaultKeeper", $fName, $bName, $x, 158)
$g.DrawString("Passwords that never leave your phone", $fLead, $bLead, ($x + 4), 246)
$g.DrawString("No account  $dot  No sync  $dot  No internet permission", $fSub, $bSub, ($x + 4), 300)

foreach ($o in @($fName, $fLead, $fSub, $bName, $bLead, $bSub)) { $o.Dispose() }

$g.Dispose()
$bmp.Save($OutFile, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()

$fi = Get-Item $OutFile
Write-Output ("{0}  {1}x{2}  {3} KB" -f $fi.Name, $W, $H, [math]::Round($fi.Length / 1KB))
