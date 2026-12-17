$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot\..").Path
$dist = "$root\frontend\dist"
if (!(Test-Path -LiteralPath "$dist\offline.html")) { throw 'Run npm run build in frontend first.' }
$compiler = "$env:SystemRoot\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
$out = New-Item -Path "$PSScriptRoot\out" -ItemType Directory -Force
$inputs = @(Get-Item -LiteralPath "$dist\offline.html")
$inputs += Get-ChildItem -Path "$dist\assets\*", "$dist\local-ocr\*" -File -Include *.css,*.js,*.mjs,*.gz
$resources = foreach ($file in $inputs) {
    $relative = $file.FullName.Substring($dist.Length + 1).Replace('\', '/')
    '/resource:"' + $file.FullName + '",web/' + $relative
}
$list = Join-Path $out.FullName 'assets.rsp'
$resources | Set-Content -LiteralPath $list -Encoding utf8
$common = @('/nologo','/codepage:65001','/optimize+','/r:System.Windows.Forms.dll','/r:System.Drawing.dll',"@$list","$PSScriptRoot\Launcher.cs")
& $compiler /target:winexe "/out:${out}\EcoTrace.exe" @common
if ($LASTEXITCODE) { throw 'Desktop build failed' }
& $compiler /target:exe "/out:${out}\Smoke.exe" @common
if ($LASTEXITCODE) { throw 'Smoke build failed' }
Get-FileHash -LiteralPath "${out}\EcoTrace.exe"
