# Generates launcher\app.ico (multi-size, PNG-compressed entries).
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$outPath = Join-Path $PSScriptRoot 'app.ico'

function New-IconBitmap([int]$size) {
    $bmp = [System.Drawing.Bitmap]::new($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)

    $scale = $size / 256.0
    $pad = 8.0 * $scale
    $plateWidth = $size - 2.0 * $pad

    # Rounded background plate
    $rect = [System.Drawing.RectangleF]::new($pad, $pad, $plateWidth, $plateWidth)
    $radius = 52.0 * $scale
    $d = $radius * 2.0
    $plate = [System.Drawing.Drawing2D.GraphicsPath]::new()
    $plate.AddArc($rect.X, $rect.Y, $d, $d, 180, 90)
    $plate.AddArc($rect.Right - $d, $rect.Y, $d, $d, 270, 90)
    $plate.AddArc($rect.Right - $d, $rect.Bottom - $d, $d, $d, 0, 90)
    $plate.AddArc($rect.X, $rect.Bottom - $d, $d, $d, 90, 90)
    $plate.CloseFigure()

    $gradient = [System.Drawing.Drawing2D.LinearGradientBrush]::new(
        $rect,
        [System.Drawing.Color]::FromArgb(255, 15, 23, 42),
        [System.Drawing.Color]::FromArgb(255, 2, 6, 23),
        90.0)
    $g.FillPath($gradient, $plate)

    $border = [System.Drawing.Pen]::new(
        [System.Drawing.Color]::FromArgb(70, 148, 163, 184),
        [Math]::Max(1.0, 2.0 * $scale))
    $g.DrawPath($border, $plate)

    # Cyan viewfinder brackets
    $cyan = [System.Drawing.Pen]::new(
        [System.Drawing.Color]::FromArgb(255, 34, 211, 238),
        [Math]::Max(1.5, 18.0 * $scale))
    $cyan.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $cyan.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $inset = 56.0 * $scale
    $length = 48.0 * $scale
    $far = $size - $inset
    $g.DrawLine($cyan, $inset, $inset, $inset + $length, $inset)
    $g.DrawLine($cyan, $inset, $inset, $inset, $inset + $length)
    $g.DrawLine($cyan, $far, $inset, $far - $length, $inset)
    $g.DrawLine($cyan, $far, $inset, $far, $inset + $length)
    $g.DrawLine($cyan, $inset, $far, $inset + $length, $far)
    $g.DrawLine($cyan, $inset, $far, $inset, $far - $length)
    $g.DrawLine($cyan, $far, $far, $far - $length, $far)
    $g.DrawLine($cyan, $far, $far, $far, $far - $length)

    # Detected object in the middle
    $boxW = 72.0 * $scale
    $boxH = 54.0 * $scale
    $box = [System.Drawing.RectangleF]::new(
        ($size - $boxW) / 2.0, ($size - $boxH) / 2.0, $boxW, $boxH)
    $boxRadius = 12.0 * $scale
    $bd = $boxRadius * 2.0
    $boxPath = [System.Drawing.Drawing2D.GraphicsPath]::new()
    $boxPath.AddArc($box.X, $box.Y, $bd, $bd, 180, 90)
    $boxPath.AddArc($box.Right - $bd, $box.Y, $bd, $bd, 270, 90)
    $boxPath.AddArc($box.Right - $bd, $box.Bottom - $bd, $bd, $bd, 0, 90)
    $boxPath.AddArc($box.X, $box.Bottom - $bd, $bd, $bd, 90, 90)
    $boxPath.CloseFigure()

    $amber = [System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(255, 245, 158, 11))
    $g.FillPath($amber, $boxPath)

    $g.Dispose()
    return $bmp
}

$sizes = @(16, 24, 32, 48, 64, 128, 256)
$master = New-IconBitmap 256
$images = @{}
foreach ($s in $sizes) {
    if ($s -eq 256) {
        $images[$s] = $master.Clone()
    } else {
        $scaled = [System.Drawing.Bitmap]::new($s, $s, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
        $sg = [System.Drawing.Graphics]::FromImage($scaled)
        $sg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $sg.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
        $sg.DrawImage($master, 0, 0, $s, $s)
        $sg.Dispose()
        $images[$s] = $scaled
    }
}

$payloads = @{}
foreach ($s in $sizes) {
    $ms = [System.IO.MemoryStream]::new()
    $images[$s].Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
    $payloads[$s] = $ms.ToArray()
    $ms.Dispose()
}

$out = [System.IO.MemoryStream]::new()
$writer = [System.IO.BinaryWriter]::new($out)
$writer.Write([UInt16]0)                 # reserved
$writer.Write([UInt16]1)                 # type: icon
$writer.Write([UInt16]$sizes.Count)      # image count

$offset = 6 + 16 * $sizes.Count
foreach ($s in $sizes) {
    $bytes = $payloads[$s]
    $dim = if ($s -ge 256) { 0 } else { $s }
    $writer.Write([Byte]$dim)
    $writer.Write([Byte]$dim)
    $writer.Write([Byte]0)               # palette
    $writer.Write([Byte]0)               # reserved
    $writer.Write([UInt16]1)             # color planes
    $writer.Write([UInt16]32)            # bits per pixel
    $writer.Write([UInt32]$bytes.Length)
    $writer.Write([UInt32]$offset)
    $offset += $bytes.Length
}
foreach ($s in $sizes) {
    $writer.Write($payloads[$s])
}
$writer.Flush()
[System.IO.File]::WriteAllBytes($outPath, $out.ToArray())
$writer.Dispose()
$out.Dispose()

foreach ($s in $sizes) { $images[$s].Dispose() }
$master.Dispose()

Write-Host "Wrote $outPath"
