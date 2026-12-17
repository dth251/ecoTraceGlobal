# Run after build.ps1 and the offline smoke test.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot\..").Path
$out = "$PSScriptRoot\out"
$files = @("$out\EcoTrace.exe", "$PSScriptRoot\HUONG-DAN.txt")
foreach ($name in @('A-source.xml','B-text.pdf','A-scan.pdf','B-glare.jpg')) {
    $files += "$root\frontend\scope2-samples\$name"
}
$notices = "$out\THIRD-PARTY.txt"
$modules = "$root\frontend\node_modules"
$packages = @("react","react-dom","pdfjs-dist","react-pdf","pdf-lib","tesseract.js","tesseract.js-core",
              "@tesseract.js-data/eng","@tesseract.js-data/vie","zod","recharts")
$licenses = foreach ($pkg in $packages) {
    $folder = "$modules\$pkg"
    $info = Get-Content "$folder\package.json" -Raw | ConvertFrom-Json
    "$pkg $($info.version) - $($info.license)"
    $license = Get-ChildItem -LiteralPath $folder -Filter 'LICENSE*' -File | Select-Object -First 1
    if ($license) { Get-Content -LiteralPath $license.FullName -Raw }
}
$licenses | Set-Content -LiteralPath $notices -Encoding utf8
$files += $notices
Compress-Archive -LiteralPath $files -DestinationPath "$out\EcoTrace-Windows.zip" -Force
Get-FileHash -LiteralPath "$out\EcoTrace-Windows.zip"
