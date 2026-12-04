# Regenerates the launcher icons, the in-app logo and the TV banner from the
# single source illustration (播放器logo.png). Run from anywhere; paths are absolute.
Add-Type -AssemblyName System.Drawing

$src = 'F:\edge浏览器下载\播放器logo.png'
$res = 'F:\dsh project\kugou-tv\WhaleBeat\app\src\main\res'

$img = [System.Drawing.Image]::FromFile($src)

function New-Scaled([System.Drawing.Image]$image, [int]$size, [bool]$circle) {
    $bmp = New-Object System.Drawing.Bitmap $size, $size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)
    if ($circle) {
        $path = New-Object System.Drawing.Drawing2D.GraphicsPath
        $path.AddEllipse(0, 0, $size, $size)
        $g.SetClip($path)
    }
    $g.DrawImage($image, (New-Object System.Drawing.Rectangle 0, 0, $size, $size))
    $g.Dispose()
    return $bmp
}

$densities = @{ 'mdpi' = 48; 'hdpi' = 72; 'xhdpi' = 96; 'xxhdpi' = 144; 'xxxhdpi' = 192 }
foreach ($k in $densities.Keys) {
    $s = $densities[$k]
    $square = New-Scaled $img $s $false
    $square.Save("$res\mipmap-$k\ic_launcher.png", [System.Drawing.Imaging.ImageFormat]::Png)
    $square.Dispose()
    $round = New-Scaled $img $s $true
    $round.Save("$res\mipmap-$k\ic_launcher_round.png", [System.Drawing.Imaging.ImageFormat]::Png)
    $round.Dispose()
    "icon $k -> $s"
}

# In-app top-left brand mark: 40dp tile, 320px covers xhdpi and above.
$logo = New-Scaled $img 320 $false
$logo.Save("$res\drawable-nodpi\app_logo.png", [System.Drawing.Imaging.ImageFormat]::Png)
$logo.Dispose()
"app_logo -> 320"

# Android TV banner 320x180: blush card, artwork left, wordmark right.
$bw = 320; $bh = 180
$banner = New-Object System.Drawing.Bitmap $bw, $bh
$bg = [System.Drawing.Graphics]::FromImage($banner)
$bg.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$bg.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::ClearTypeGridFit
$bg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$rect = New-Object System.Drawing.Rectangle 0, 0, $bw, $bh
$brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, ([System.Drawing.Color]::FromArgb(255, 247, 243, 253)), ([System.Drawing.Color]::FromArgb(255, 226, 240, 255)), 20.0
$bg.FillRectangle($brush, $rect)
$brush.Dispose()

# artwork tile with a soft shadow-ish frame
$art = 132
$ax = 18; $ay = [int](($bh - $art) / 2)
$bg.FillRectangle((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(30, 40, 60, 120))), $ax + 3, $ay + 3, $art, $art)
$bg.DrawImage($img, (New-Object System.Drawing.Rectangle $ax, $ay, $art, $art))

$fTitle = New-Object System.Drawing.Font('Microsoft YaHei', 34, ([System.Drawing.FontStyle]::Bold), ([System.Drawing.GraphicsUnit]::Pixel))
$fSub = New-Object System.Drawing.Font('Microsoft YaHei', 12, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel))
$cTitle = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 25, 36, 64))
$cSub = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 78, 108, 168))
$tx = $ax + $art + 18
$bg.DrawString('鲸歌', $fTitle, $cTitle, $tx, 58)
$bg.DrawString('WHALEBEAT', $fSub, $cSub, ($tx + 2), 104)
$bg.Dispose()
$banner.Save("$res\drawable-nodpi\tv_banner.png", [System.Drawing.Imaging.ImageFormat]::Png)
$banner.Dispose()
"tv_banner -> 320x180"

$img.Dispose()
