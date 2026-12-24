param([string]$Root)
# Renders the Play Store icon (512) and feature graphic (1024x500) from the brand mark geometry
# (design/phase1/handoff/brand/ShadeTube.svg) and the wordmark outlines of res/drawable/logo_wordmark.xml.
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'
$brand = Join-Path $Root 'design\phase1\handoff\brand'

$INK   = [System.Drawing.Color]::FromArgb(255, 0x0F, 0x0D, 0x0B)
$LIME  = [System.Drawing.Color]::FromArgb(255, 0xDD, 0xFF, 0x47)
$SHADE = [System.Drawing.Color]::FromArgb(255, 0x8B, 0x9E, 0x2F)   # lime with 40 % ink over it
$RING = 0.2907; $DOT = 0.1163

function New-Circle([single]$cx, [single]$cy, [single]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddEllipse($cx - $r, $cy - $r, 2 * $r, 2 * $r); $p
}

# Disc (left lime, right shaded) with the ring hole cut out and the center dot.
function Draw-Mark($g, [single]$cx, [single]$cy, [single]$r) {
    $body = New-Object System.Drawing.Region (New-Circle $cx $cy $r)
    $body.Exclude((New-Circle $cx $cy ($r * $RING)))
    $left = $body.Clone();  $left.Intersect((New-Object System.Drawing.RectangleF ($cx - $r - 2), ($cy - $r - 2), ($r + 2), (2 * $r + 4)))
    $right = $body.Clone(); $right.Intersect((New-Object System.Drawing.RectangleF $cx, ($cy - $r - 2), ($r + 2), (2 * $r + 4)))
    $g.FillRegion((New-Object System.Drawing.SolidBrush $LIME), $left)
    $g.FillRegion((New-Object System.Drawing.SolidBrush $SHADE), $right)
    $g.FillPath((New-Object System.Drawing.SolidBrush $LIME), (New-Circle $cx $cy ($r * $DOT)))
}

# Absolute M/L/H/V/Q/C/Z path data -> GraphicsPath (quadratics converted to cubics).
function ConvertFrom-PathData([string]$d, [single]$s, [single]$ox, [single]$oy) {
    $gp = New-Object System.Drawing.Drawing2D.GraphicsPath ([System.Drawing.Drawing2D.FillMode]::Winding)
    $tokens = [regex]::Matches($d, '[MLHVQCZ]|-?\d*\.?\d+(?:e-?\d+)?') | ForEach-Object { $_.Value }
    $i = 0; $cmd = ''; $x = 0.0; $y = 0.0; $sx = 0.0; $sy = 0.0
    function P($px, $py) { New-Object System.Drawing.PointF ($ox + $px * $s), ($oy + $py * $s) }
    while ($i -lt $tokens.Count) {
        if ($tokens[$i] -match '^[MLHVQCZ]$') { $cmd = $tokens[$i]; $i++ ; if ($cmd -eq 'Z') { $gp.CloseFigure(); $x = $sx; $y = $sy; continue } }
        switch ($cmd) {
            'M' { $x = [double]$tokens[$i]; $y = [double]$tokens[$i+1]; $i += 2; $gp.StartFigure(); $sx = $x; $sy = $y; $cmd = 'L' }
            'L' { $nx = [double]$tokens[$i]; $ny = [double]$tokens[$i+1]; $i += 2; $gp.AddLine((P $x $y), (P $nx $ny)); $x = $nx; $y = $ny }
            'H' { $nx = [double]$tokens[$i]; $i++; $gp.AddLine((P $x $y), (P $nx $y)); $x = $nx }
            'V' { $ny = [double]$tokens[$i]; $i++; $gp.AddLine((P $x $y), (P $x $ny)); $y = $ny }
            'Q' { $qx = [double]$tokens[$i]; $qy = [double]$tokens[$i+1]; $nx = [double]$tokens[$i+2]; $ny = [double]$tokens[$i+3]; $i += 4
                  $gp.AddBezier((P $x $y), (P ($x + 2/3*($qx-$x)) ($y + 2/3*($qy-$y))), (P ($nx + 2/3*($qx-$nx)) ($ny + 2/3*($qy-$ny))), (P $nx $ny)); $x = $nx; $y = $ny }
            'C' { $a = 0..5 | ForEach-Object { [double]$tokens[$i + $_] }; $i += 6
                  $gp.AddBezier((P $x $y), (P $a[0] $a[1]), (P $a[2] $a[3]), (P $a[4] $a[5])); $x = $a[4]; $y = $a[5] }
            default { throw "unsupported path token '$($tokens[$i])'" }
        }
    }
    $gp
}

function New-Canvas($w, $h) {
    $bmp = New-Object System.Drawing.Bitmap $w, $h, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.PixelOffsetMode = 'HighQuality'; $g.CompositingQuality = 'HighQuality'; $g.TextRenderingHint = 'AntiAliasGridFit'
    @($bmp, $g)
}

# ---- Play Store icon: 512x512, full-bleed square (Play applies its own mask).
$bmp, $g = New-Canvas 512 512
$g.Clear($INK)
Draw-Mark $g 256 256 178
$bmp.Save((Join-Path $brand 'playstore_icon_512.png'), [System.Drawing.Imaging.ImageFormat]::Png); $g.Dispose(); $bmp.Dispose()

# ---- Feature graphic: 1024x500.
$bmp, $g = New-Canvas 1024 500
$bg = New-Object System.Drawing.Drawing2D.LinearGradientBrush (New-Object System.Drawing.Point 0, 0), (New-Object System.Drawing.Point 1024, 500), ([System.Drawing.Color]::FromArgb(255, 0x16, 0x15, 0x11)), $INK
$g.FillRectangle($bg, 0, 0, 1024, 500)
# Radial glow, computed per pixel: lime at 24 % in the center, smooth quadratic falloff to 0 at radius 560.
if (-not ('Glow' -as [type])) {
    Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System; using System.Drawing; using System.Drawing.Imaging; using System.Runtime.InteropServices;
public static class Glow {
    public static void Paint(Bitmap bmp, float cx, float cy, float radius, float peak, int r, int g, int b) {
        var rect = new Rectangle(0, 0, bmp.Width, bmp.Height);
        var data = bmp.LockBits(rect, ImageLockMode.ReadWrite, PixelFormat.Format32bppArgb);
        var px = new byte[data.Stride * bmp.Height];
        Marshal.Copy(data.Scan0, px, 0, px.Length);
        for (int y = 0; y < bmp.Height; y++) for (int x = 0; x < bmp.Width; x++) {
            double d = Math.Sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)) / radius;
            if (d >= 1) continue;
            double a = peak * (1 - d) * (1 - d);
            int i = y * data.Stride + x * 4;   // BGRA
            px[i]     = (byte)Math.Round(px[i]     + (b - px[i])     * a);
            px[i + 1] = (byte)Math.Round(px[i + 1] + (g - px[i + 1]) * a);
            px[i + 2] = (byte)Math.Round(px[i + 2] + (r - px[i + 2]) * a);
        }
        Marshal.Copy(px, 0, data.Scan0, px.Length);
        bmp.UnlockBits(data);
    }
}
'@
}
$g.Flush()
[Glow]::Paint($bmp, 205, 250, 560, 0.24, 0xDD, 0xFF, 0x47)
$g.FillPath((New-Object System.Drawing.SolidBrush $INK), (New-Circle 205 250 (120 * $RING + 1)))  # ring hole shows ink, not glow
Draw-Mark $g 205 250 120

[xml]$wm = Get-Content (Join-Path $Root 'app\src\main\res\drawable\logo_wordmark.xml') -Raw -Encoding UTF8
$s = 1.78; $ox = 370; $oy = 250 - 35 * $s - 18
foreach ($p in $wm.vector.path) {
    $argb = [Convert]::ToUInt32($p.fillColor.TrimStart('#'), 16)
    $col = [System.Drawing.Color]::FromArgb([int]($argb -shr 24), [int](($argb -shr 16) -band 255), [int](($argb -shr 8) -band 255), [int]($argb -band 255))
    $g.FillPath((New-Object System.Drawing.SolidBrush $col), (ConvertFrom-PathData $p.pathData $s $ox $oy))
}

$fonts = New-Object System.Drawing.Text.PrivateFontCollection
$fonts.AddFontFile((Join-Path $Root 'app\src\main\res\font\instrument_sans.ttf'))
$font = New-Object System.Drawing.Font $fonts.Families[0], 25, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
$g.DrawString('Your library from Spotify, your sound from YouTube.', $font, (New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 0xA6, 0xAA, 0xB6))), 376, 300)
$bmp.Save((Join-Path $brand 'feature_graphic_1024x500.png'), [System.Drawing.Imaging.ImageFormat]::Png); $g.Dispose(); $bmp.Dispose()
'rendered'
