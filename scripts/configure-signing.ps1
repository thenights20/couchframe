# Run locally in PowerShell, with Java JDK 17 and GitHub CLI installed.
# Never commit the resulting key or password. Existing release certificate
# cannot be recovered from a signed APK; this establishes a NEW key.
$ErrorActionPreference = "Stop"
$repo = "thenights20/couchframe"
$dir = Join-Path $HOME ".framextv-signing"
New-Item -ItemType Directory -Force $dir | Out-Null
$key = Join-Path $dir "framextv-release.p12"
$cert = Join-Path $dir "framextv-release.der"
gh auth status
if ($LASTEXITCODE -ne 0) { throw "Execute gh auth login primeiro." }
if (Test-Path $key) { Write-Host "Chave existente será reutilizada. Nunca gere outra para substituir esta." }
$secure = Read-Host "Digite uma senha longa e única para preservar a chave" -AsSecureString
$password = [System.Net.NetworkCredential]::new("", $secure).Password
if ($password.Length -lt 16) { throw "Use pelo menos 16 caracteres." }
try {
    $env:FRAMEXTV_STORE_PASSWORD = $password
    if (!(Test-Path $key)) {
    keytool -genkeypair -storetype PKCS12 -keystore $key -storepass:env FRAMEXTV_STORE_PASSWORD -keypass:env FRAMEXTV_STORE_PASSWORD -alias framextv -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=FrameXTV Release,O=FrameXTV"
    if ($LASTEXITCODE -ne 0) { throw "Falha ao gerar chave." }
    }
    keytool -exportcert -keystore $key -storepass:env FRAMEXTV_STORE_PASSWORD -alias framextv -file $cert
    if ($LASTEXITCODE -ne 0) { throw "Falha ao exportar certificado." }
    $values = @{
        TV_KEYSTORE_BASE64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($key));
        TV_STORE_PASSWORD = $password; TV_KEY_ALIAS = "framextv"; TV_KEY_PASSWORD = $password;
        TV_CERT_SHA256 = (Get-FileHash $cert -Algorithm SHA256).Hash.ToLowerInvariant()
    }
    foreach ($name in $values.Keys) {
        $values[$name] | gh secret set $name --repo $repo
        if ($LASTEXITCODE -ne 0) { throw "Falha ao configurar $name. Preserve a chave local." }
    }
    Write-Host "Chave preservada em $key. Guarde uma cópia segura e a senha. Secrets configurados."
} finally {
    Remove-Item Env:FRAMEXTV_STORE_PASSWORD -ErrorAction SilentlyContinue
    $password = $null; $values = $null
}
