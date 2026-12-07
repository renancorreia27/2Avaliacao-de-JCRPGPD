$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (!(Get-Command javac -ErrorAction SilentlyContinue)) {
    $jdk = Join-Path $env:USERPROFILE 'java'
    if (Test-Path "$jdk\bin\javac.exe") {
        $env:JAVA_HOME = $jdk
        $env:Path = "$jdk\bin;$env:Path"
    }
}
New-Item -ItemType Directory -Force out | Out-Null
$src = @(Get-ChildItem -Recurse src/main/java -Filter *.java | ForEach-Object FullName)
& javac --release 17 -d out @src
if ($LASTEXITCODE -ne 0) { throw 'Falha na compilacao' }
& java -cp out br.edu.avaliacao.HybridClient
