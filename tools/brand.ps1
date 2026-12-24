# Vector artwork for the launcher and the store banner. Requires Windows fonts.
Add-Type -AssemblyName System.Drawing
function New-Artboard($w,$h) {
    $script:b=[Drawing.Bitmap]::new($w,$h)
    $script:g=[Drawing.Graphics]::FromImage($b)
    $g.SmoothingMode='AntiAlias'
    $g.TextRenderingHint='AntiAliasGridFit'
    $brush=[Drawing.Drawing2D.LinearGradientBrush]::new([Drawing.Rectangle]::new(0,0,$w,$h),[Drawing.Color]::FromArgb(21,38,49),[Drawing.Color]::FromArgb(4,9,14),65)
    $g.FillRectangle($brush,0,0,$w,$h)
    $brush.Dispose()
}
function Get-HexColor($hex) { [Drawing.ColorTranslator]::FromHtml("#$hex") }
function Add-Rect($color,$x,$y,$w,$h) {
    $br=[Drawing.SolidBrush]::new((Get-HexColor $color))
    $g.FillRectangle($br,$x,$y,$w,$h)
    $br.Dispose()
}
function Add-TextPath($color,$txt,$x,$y,$w,$h,$font="Impact",$slant=0,$style=0) {
    $path=[Drawing.Drawing2D.GraphicsPath]::new()
    $path.AddString($txt,[Drawing.FontFamily]::new($font),$style,300,[Drawing.PointF]::new(0,0),[Drawing.StringFormat]::GenericTypographic)
    $r=$path.GetBounds()
    $t=[Drawing.Drawing2D.Matrix]::new()
    $t.Translate($x,$y)
    $t.Shear(-$slant,0)
    $t.Scale(($w/$r.Width),($h/$r.Height))
    $t.Translate(-$r.Left,-$r.Top)
    $path.Transform($t)
    $br=[Drawing.SolidBrush]::new((Get-HexColor $color))
    $g.FillPath($br,$path)
    $br.Dispose();$path.Dispose();$t.Dispose()
}
function Add-Ring($color,$r,$line,$start=0,$sweep=360) {
    $pen=[Drawing.Pen]::new((Get-HexColor $color),$line)
    $g.DrawArc($pen,(-$r),(-$r),(2*$r),(2*$r),$start,$sweep)
    $pen.Dispose()
}
$ivory='FBF3DE'; $red='FF5C20'; $gray='74919E'
function Add-Emblem($x,$y,$k) {
    $state=$g.Save()
    $g.TranslateTransform($x,$y); $g.ScaleTransform($k,$k)
    Add-Ring '253741' 398 25
    Add-Ring $red 398 25 -82 298
    for($j=0;$j -lt 60;$j++){
        if($j%5 -eq 0){Add-Rect $ivory -6 -361 12 36}
        else {Add-Rect '617883' -2 -360 4 14}
        $g.RotateTransform(6)
    }
    Add-TextPath $ivory '3' -212 -185 259 368 'Impact' .16
    Add-TextPath $red '0' 72 -185 255 368 'Impact' .16
    Add-Rect '0B151F' 60 -15 213 30
    Add-Rect $ivory 86 -6 164 12
    Add-Rect $ivory 162 -60 12 120
    for($i=0;$i -lt 3;$i++){ Add-Rect $red (-341+13*$i) (-6-34*$i) (104-12*$i) 14 }
    Add-Rect $red -54 -475 108 40
    Add-Rect $red -26 -441 52 37
    $g.Restore($state)
}
function Save-Art($path) {
    $b.Save([IO.Path]::GetFullPath($path),[Drawing.Imaging.ImageFormat]::Png)
}
New-Artboard 1024 1024
Add-Emblem 512 543 1
Save-Art 'release/icon.png'
Save-Art 'app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png'
$g.Dispose();$b.Dispose()
New-Artboard 2560 1440
for($j=0;$j -lt 35;$j++){Add-Rect '182933' (80*$j) 0 1 1440}
for($j=0;$j -lt 19;$j++){Add-Rect '182933' 0 (80*$j) 2560 1}
for($j=0;$j -lt 6;$j++){
    $state=$g.Save()
    $g.TranslateTransform((2210+100*$j),0)
    $g.RotateTransform(16)
    Add-Rect '1F333D' 0 -300 60 2100
    $g.Restore($state)
}
Add-Rect $red 156 164 91 16
Add-TextPath $ivory 'R A N G E    /    0 3 0' 280 155 442 35 'Bahnschrift'
Add-TextPath $gray 'P I C O      V R' 798 155 242 35 'Bahnschrift'
Add-TextPath $ivory '快枪' 192 368 737 333 'Microsoft YaHei' .146 1
Add-TextPath $red '30' 956 368 353 333 'Impact' .146
Add-TextPath $ivory '秒' 1340 368 327 333 'Microsoft YaHei' .146 1
Add-TextPath $ivory 'Q U I C K    D R A W' 164 804 832 71 'Bahnschrift'
Add-Rect $red 1052 833 436 12
Add-TextPath 'A8BCC3' '四靶轮换    /    单枪与双枪    /    限时挑战' 164 1003 1254 66 'Microsoft YaHei' 0 1
for($j=0;$j -lt 48;$j++) { Add-Rect $gray (163+$j*27) 1247 3 (10+([int]($j%4 -eq 0))*18) }
Add-Emblem 2095 711 .9
Save-Art 'release/cover.png'
$g.Dispose();$b.Dispose()
