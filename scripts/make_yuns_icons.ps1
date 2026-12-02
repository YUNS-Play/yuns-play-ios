$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$assets = Join-Path $root 'Opaline/Assets.xcassets'
$catalog = Join-Path $assets 'AppIconOpaline.appiconset'
$alternates = Join-Path $root 'Opaline/AltIcons'
$original = Join-Path $assets 'HomeNavigationLogo.imageset/HomeNavigationLogo@3x.png'
$art = [Drawing.Bitmap]::new($original)

# The standalone YUNS symbol sits to the left of the wordmark.
$symbolWidth = [int][Math]::Floor($art.Width * 0.362)
$region = [Drawing.Rectangle]::new(0, 0, $symbolWidth, $art.Height)
$symbol = $art.Clone($region, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
$art.Dispose()
# Remove the tip of the wordmark underline that crosses the symbol crop.
for ($row = [int]($symbol.Height * 0.72); $row -lt $symbol.Height; $row++) {
    for ($column = [int]($symbol.Width * 0.78); $column -lt $symbol.Width; $column++) {
        $symbol.SetPixel($column, $row, [Drawing.Color]::FromArgb(0, 0, 0, 0))
    }
}

$palettes = @{
    Light = @('#EDF3FF', '#A8B9DA')
    Dark = @('#222B4A', '#080B1C')
    ClearLight = @('#E9F8FF', '#9DBAD2')
    ClearDark = @('#405674', '#14182B')
}

function Write-Icon([string]$Path, [int]$Size, [string]$Variant, [switch]$Rounded) {
    $format = if ($Rounded) { 'Format32bppArgb' } else { 'Format24bppRgb' }
    $bitmap = [Drawing.Bitmap]::new($Size, $Size, [Drawing.Imaging.PixelFormat]::$format)
    $graphics = [Drawing.Graphics]::FromImage($bitmap)
    $graphics.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $graphics.InterpolationMode = [Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $bounds = [Drawing.Rectangle]::new(0, 0, $Size, $Size)
    $clip = [Drawing.Drawing2D.GraphicsPath]::new()
    if ($Rounded) {
        $diameter = [single]($Size * 0.44)
        $edge = [single]($Size - $diameter)
        $clip.AddArc(0, 0, $diameter, $diameter, 180, 90)
        $clip.AddArc($edge, 0, $diameter, $diameter, 270, 90)
        $clip.AddArc($edge, $edge, $diameter, $diameter, 0, 90)
        $clip.AddArc(0, $edge, $diameter, $diameter, 90, 90)
        $clip.CloseFigure()
        $graphics.SetClip($clip)
    }
    $palette = $palettes[$Variant]
    $top = [Drawing.ColorTranslator]::FromHtml($palette[0])
    $bottom = [Drawing.ColorTranslator]::FromHtml($palette[1])
    $gradient = [Drawing.Drawing2D.LinearGradientBrush]::new($bounds, $top, $bottom, 52.0)
    $graphics.FillRectangle($gradient, $bounds)
    if ($Variant.StartsWith('Clear')) {
        $highlight = [Drawing.Pen]::new([Drawing.Color]::FromArgb(110, 255, 255, 255), $Size * 0.022)
        $graphics.DrawEllipse($highlight, $Size * 0.08, $Size * 0.08, $Size * 0.84, $Size * 0.84)
        $highlight.Dispose()
    }
    $width = [single]($Size * 0.74)
    $height = [single]($width * $symbol.Height / $symbol.Width)
    $destination = [Drawing.RectangleF]::new(($Size - $width) / 2, ($Size - $height) / 2, $width, $height)
    $graphics.DrawImage($symbol, $destination)
    $gradient.Dispose()
    $clip.Dispose()
    $graphics.Dispose()
    $bitmap.Save($Path, [Drawing.Imaging.ImageFormat]::Png)
    $bitmap.Dispose()
}

$manifest = Get-Content -LiteralPath (Join-Path $catalog 'Contents.json') -Raw | ConvertFrom-Json
foreach ($icon in $manifest.images | Sort-Object filename -Unique) {
    $points = [double](($icon.size -split 'x')[0])
    $scale = if ($icon.scale) { [int]$icon.scale.TrimEnd('x') } else { 1 }
    $variant = if ($icon.appearances.value -contains 'dark') { 'Dark' } else { 'Light' }
    Write-Icon (Join-Path $catalog $icon.filename) ([int]($points * $scale)) $variant
}

foreach ($variant in $palettes.Keys) {
    Write-Icon (Join-Path $alternates "AppIcon$variant@2x.png") 120 $variant
    Write-Icon (Join-Path $alternates "AppIcon$variant@3x.png") 180 $variant
    Write-Icon (Join-Path $alternates "AppIcon$variant@2x~ipad.png") 152 $variant
}

Write-Icon (Join-Path $root 'source/icon.png') 1024 Light
Write-Icon (Join-Path $root 'source/logo.png') 512 Light -Rounded
Write-Icon (Join-Path $root 'source/logo-dark.png') 512 Dark -Rounded
$symbol.Dispose()
