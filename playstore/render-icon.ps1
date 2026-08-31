Add-Type -AssemblyName System.Drawing
# Renders the Play Store icon from the same 108-unit geometry as res/values/icon_paths.xml.
# Keep the coordinates below in step with that file: this is the one asset no Gradle task
# produces, and a listing icon that has drifted from the launcher icon is worse than none.
$ss = $PSScriptRoot

# Same 108-unit canvas as the VectorDrawables, scaled up.
$S = 512.0 / 108.0
function P([double]$x, [double]$y) {
    New-Object System.Drawing.PointF ([float]($x * $S)), ([float]($y * $S))
}

# The shield silhouette, verbatim from res/values/icon_paths.xml.
function New-ShieldPath {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.FillMode = [System.Drawing.Drawing2D.FillMode]::Alternate   # = evenOdd

    $outline = @( (P 36.80 30.20), (P 71.20 30.20), (P 74.40 34.50),
                  (P 74.40 55.70), (P 54.00 78.65), (P 33.60 55.70), (P 33.60 34.50) )
    $p.AddPolygon([System.Drawing.PointF[]]$outline)

    $p.StartFigure()
    $p.AddBezier((P 56.30 54.85), (P 59.16 53.75), (P 60.83 50.75), (P 60.26 47.74))
    $p.AddBezier((P 60.26 47.74), (P 59.70 44.72), (P 57.07 42.53), (P 54.00 42.53))
    $p.AddBezier((P 54.00 42.53), (P 50.93 42.53), (P 48.30 44.72), (P 47.74 47.74))
    $p.AddBezier((P 47.74 47.74), (P 47.17 50.75), (P 48.84 53.75), (P 51.71 54.85))
    $p.AddLine((P 51.71 54.85), (P 49.92 65.05))
    $p.AddLine((P 49.92 65.05), (P 58.08 65.05))
    $p.CloseFigure()
    return $p
}

function New-Canvas([int]$size) {
    $bmp = New-Object System.Drawing.Bitmap $size, $size
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    return @($bmp, $g)
}

# ---------------------------------------------------------------- Play Store icon
$bmp, $g = New-Canvas 512

# Linear gradient, corner to corner, matching ic_launcher_background.xml.
$rect = New-Object System.Drawing.RectangleF 0, 0, 512, 512
$bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    (New-Object System.Drawing.PointF 0, 0),
    (New-Object System.Drawing.PointF 512, 512),
    [System.Drawing.Color]::FromArgb(255, 15, 16, 53),
    [System.Drawing.Color]::FromArgb(255, 123, 92, 255))
$blend = New-Object System.Drawing.Drawing2D.ColorBlend 3
$blend.Colors = @(
    [System.Drawing.Color]::FromArgb(255, 15, 16, 53),
    [System.Drawing.Color]::FromArgb(255, 61, 47, 214),
    [System.Drawing.Color]::FromArgb(255, 123, 92, 255))
$blend.Positions = @(0.0, 0.62, 1.0)
$bg.InterpolationColors = $blend
$g.FillRectangle($bg, $rect)

# Radial cyan glow above centre.
$glowPath = New-Object System.Drawing.Drawing2D.GraphicsPath
$r = 54.0 * $S
$glowPath.AddEllipse([float](256 - $r), [float](41 * $S - $r), [float](2 * $r), [float](2 * $r))
$glow = New-Object System.Drawing.Drawing2D.PathGradientBrush $glowPath
$glow.CenterColor = [System.Drawing.Color]::FromArgb(56, 0, 229, 255)
$glow.SurroundColors = @([System.Drawing.Color]::FromArgb(0, 0, 229, 255))
$g.FillPath($glow, $glowPath)

# The shield, near-white vertical gradient.
$shield = New-ShieldPath
$fg = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
    (New-Object System.Drawing.PointF 256, ([float](30.2 * $S))),
    (New-Object System.Drawing.PointF 256, ([float](78.65 * $S))),
    [System.Drawing.Color]::FromArgb(255, 255, 255, 255),
    [System.Drawing.Color]::FromArgb(255, 220, 228, 255))
$g.FillPath($fg, $shield)

$g.Dispose()
$bmp.Save("$ss\icon-512.png", [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
"wrote icon-512.png"

# ------------------------------------------------- themed (Material You) preview
# What Android 13+ does with <monochrome>: one wallpaper-derived ground, the silhouette
# stencilled in the matching foreground colour. Two sample palettes.
$palettes = @(
    @{ name = "themed_preview_dark";  bg = @(41, 39, 64);    fg = @(198, 196, 255) },
    @{ name = "themed_preview_light"; bg = @(228, 224, 255); fg = @(60, 55, 120) }
)
foreach ($pal in $palettes) {
    $bmp2, $g2 = New-Canvas 512
    $g2.Clear([System.Drawing.Color]::FromArgb(255, $pal.bg[0], $pal.bg[1], $pal.bg[2]))
    $brush = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, $pal.fg[0], $pal.fg[1], $pal.fg[2]))
    $g2.FillPath($brush, (New-ShieldPath))
    $g2.Dispose()
    $bmp2.Save("$ss\$($pal.name).png", [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp2.Dispose()
    "wrote $($pal.name).png"
}
