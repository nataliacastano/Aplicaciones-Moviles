param(
    [string]$Source = (Join-Path $PSScriptRoot '..\branding\gestipro-logo.png'),
    [string]$Resources = (Join-Path $PSScriptRoot '..\app\src\main\res')
)

# Generate Android launcher assets from the original transparent brand image.
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'
$image = [System.Drawing.Bitmap]::new((Resolve-Path -LiteralPath $Source).Path)
try {
    $left = $image.Width; $top = $image.Height; $right = 0; $bottom = 0
    for ($y = 0; $y -lt $image.Height; $y++) {
        for ($x = 0; $x -lt $image.Width; $x++) {
            if ($image.GetPixel($x, $y).A -ge 32) {
                $left = [Math]::Min($left, $x); $right = [Math]::Max($right, $x)
                $top = [Math]::Min($top, $y); $bottom = [Math]::Max($bottom, $y)
            }
        }
    }
    if ($right -le $left -or $bottom -le $top) { throw 'El logotipo no contiene píxeles visibles.' }
    $bounds = [System.Drawing.Rectangle]::FromLTRB($left, $top, ($right + 1), ($bottom + 1))
    $cx = ($left + $right + 1) / 2.0; $cy = ($top + $bottom + 1) / 2.0
    # Fit visible artwork inside the 66dp diameter safe circle of a 108dp layer.
    $radius = 0.0
    for ($y = $top; $y -le $bottom; $y++) {
        for ($x = $left; $x -le $right; $x++) {
            if ($image.GetPixel($x, $y).A -ge 32) {
                $radius = [Math]::Max($radius, [Math]::Sqrt([Math]::Pow($x - $cx, 2) + [Math]::Pow($y - $cy, 2)))
            }
        }
    }
    $artRadius = 128.0
    $scale = $artRadius / $radius
    $dest = [System.Drawing.RectangleF]::new(
        [single](216 + ($left - $cx) * $scale), [single](216 + ($top - $cy) * $scale),
        [single]($bounds.Width * $scale), [single]($bounds.Height * $scale))
    $layer = [System.Drawing.Bitmap]::new(432, 432, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($layer)
    try {
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
        $g.DrawImage($image, $dest, [System.Drawing.RectangleF]::new(
            [single]$bounds.X, [single]$bounds.Y, [single]$bounds.Width, [single]$bounds.Height), [System.Drawing.GraphicsUnit]::Pixel)
    } finally { $g.Dispose() }
    $nodpi = Join-Path $Resources 'drawable-nodpi'
    [IO.Directory]::CreateDirectory($nodpi) | Out-Null
    $layer.Save((Join-Path $nodpi 'ic_launcher_art.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    # The themed icon keeps the hexagon silhouettes and cuts out the white symbols.
    $mono = [System.Drawing.Bitmap]::new(432, 432, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    for ($y = 0; $y -lt 432; $y++) {
        for ($x = 0; $x -lt 432; $x++) {
            $c = $layer.GetPixel($x, $y)
            $neutral = [Math]::Max(0, [Math]::Min(1, (245 - [Math]::Min($c.R, [Math]::Min($c.G, $c.B))) / 45.0))
            $alpha = [int]($c.A * $neutral)
            if ($alpha -gt 0) { $mono.SetPixel($x, $y, [System.Drawing.Color]::FromArgb($alpha, 255, 255, 255)) }
        }
    }
    $mono.Save((Join-Path $nodpi 'ic_launcher_monochrome.png'), [System.Drawing.Imaging.ImageFormat]::Png)
    $mono.Dispose()
    foreach ($density in @(@('mdpi',48), @('hdpi',72), @('xhdpi',96), @('xxhdpi',144), @('xxxhdpi',192))) {
        $folder = Join-Path $Resources ("mipmap-" + $density[0])
        [IO.Directory]::CreateDirectory($folder) | Out-Null
        $size = [int]$density[1]
        foreach ($round in @($false, $true)) {
            $bitmap = [System.Drawing.Bitmap]::new($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
            $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
            try {
                $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
                $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
                $brush = [System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(244, 247, 250))
                $path = [System.Drawing.Drawing2D.GraphicsPath]::new()
                try {
                    if ($round) { $path.AddEllipse(0, 0, $size, $size) }
                    else {
                        $r = [single]($size * 0.22); $d = 2 * $r
                        $path.AddArc(0, 0, $d, $d, 180, 90)
                        $path.AddArc(($size - $d), 0, $d, $d, 270, 90)
                        $path.AddArc(($size - $d), ($size - $d), $d, $d, 0, 90)
                        $path.AddArc(0, ($size - $d), $d, $d, 90, 90); $path.CloseFigure()
                    }
                    $graphics.FillPath($brush, $path)
                    $graphics.SetClip($path)
                    # The adaptive foreground's safe circle becomes 86% of legacy width.
                    $graphics.DrawImage($layer, [System.Drawing.RectangleF]::new(
                        [single](-$size * 0.23), [single](-$size * 0.23), [single]($size * 1.46), [single]($size * 1.46)))
                } finally { $path.Dispose(); $brush.Dispose() }
            } finally { $graphics.Dispose() }
            $name = if ($round) { 'ic_launcher_round.png' } else { 'ic_launcher.png' }
            $bitmap.Save((Join-Path $folder $name), [System.Drawing.Imaging.ImageFormat]::Png)
            $bitmap.Dispose()
        }
    }
    $layer.Dispose()
    "Iconos generados. Radio visible adaptativo: $artRadius / 132 px."
} finally { $image.Dispose() }
