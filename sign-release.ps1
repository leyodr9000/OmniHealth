$ErrorActionPreference='Stop'
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$tools="$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0"
$private="$env:LOCALAPPDATA\OmniHealthUI\signing"
$key="$private\studio-release.p12"
$pw="$private\studio-release.dpapi"
$out="$PSScriptRoot\app\build\outputs\apk\release"
$apk="$out\OmniHealth-UI-release.apk"
if (!(Test-Path "$out\app-release-unsigned.apk")) {throw "Run :app:assembleRelease first"}
if (!(Test-Path $private)) {
    New-Item -ItemType Directory -Path $private | Out-Null
    $secret=[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(36))
    ConvertTo-SecureString $secret -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $pw
    $env:OMNI_RELEASE_PASS=$secret
    try {
        & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $key -storetype PKCS12 -storepass:env OMNI_RELEASE_PASS -keypass:env OMNI_RELEASE_PASS -alias studio -keyalg RSA -keysize 3072 -validity 12000 -dname "CN=OmniHealth UI Release"
        if ($LASTEXITCODE) {throw "Key generation failed"}
    } finally { $env:OMNI_RELEASE_PASS=$null; $secret=$null }
}
if (!(Test-Path $key)) {throw "Missing existing release key"}
try {
    $securePass = Get-Content $pw | ConvertTo-SecureString
    $env:OMNI_RELEASE_PASS = (New-Object System.Net.NetworkCredential('', $securePass)).Password
    & "$tools\apksigner.bat" sign --ks $key --ks-key-alias studio --ks-pass env:OMNI_RELEASE_PASS --out $apk "$out\app-release-unsigned.apk"
    if ($LASTEXITCODE) {throw "Signing failed"}
} finally { $env:OMNI_RELEASE_PASS=$null; $securePass=$null }
& "$tools\apksigner.bat" verify --verbose --print-certs $apk
if ($LASTEXITCODE) {throw "APK verification failed"}
