$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$bin = Join-Path $env:JAVA_HOME bin
New-Item -ItemType Directory -Force .tools,build/classes080,dist | Out-Null
function Get-Dependency($url, $path) {
    if (!(Test-Path $path)) {
        Invoke-WebRequest $url -OutFile "$path.part"
        Move-Item -LiteralPath "$path.part" -Destination $path
    }
}
if (!(Test-Path .tools/version.json)) {
    $manifest = Invoke-RestMethod https://piston-meta.mojang.com/mc/game/version_manifest_v2.json
    Get-Dependency ($manifest.versions | Where-Object id -eq '26.1.2').url .tools/version.json
}
$downloads = (Get-Content .tools/version.json -Raw | ConvertFrom-Json).downloads
$server = $downloads.server
Get-Dependency $downloads.client.url .tools/client.jar
if ((Get-FileHash .tools/client.jar -Algorithm SHA1).Hash -ne $downloads.client.sha1) { throw 'Invalid Minecraft client file' }
Get-Dependency $server.url .tools/server.jar
if ((Get-FileHash .tools/server.jar -Algorithm SHA1).Hash -ne $server.sha1) { throw 'Invalid Minecraft server file' }
Get-Dependency https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar .tools/loader.jar
$v = '0.155.4+26.1.2'
Get-Dependency "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$v/fabric-api-$v.jar" .tools/api.jar
$rinku = 'rinku_fabric_3.0.4_MC_26.1.2.jar'
Get-Dependency "https://cdn.modrinth.com/data/bQhBuv7x/versions/I7CTzo4b/$rinku" .tools/rinku.jar
if ((Get-FileHash .tools/rinku.jar).Hash -ne 'DEAF9650033622A2CB7F965F4ABA80E883589B2ECF32EDD0A870977F70B997DB') { throw 'Invalid Rinku' }
Copy-Item .tools/rinku.jar "dist/$rinku" -Force
tar -xf .tools/server.jar -C .tools META-INF/libraries
if ($LASTEXITCODE) { throw 'Server extraction failed' }
tar -xf .tools/api.jar -C .tools META-INF/jars
if ($LASTEXITCODE) { throw 'API extraction failed' }
$cp = (Get-ChildItem .tools/META-INF/libraries,.tools/META-INF/jars -Recurse -Filter *.jar).FullName -join ';'
& "$bin/javac" -source 25 -target 25 -proc:none -cp ".tools/client.jar;.tools/rinku.jar;.tools/loader.jar;$cp" -d build/classes080 (Get-ChildItem src/main/java -Recurse -Filter *.java).FullName
if ($LASTEXITCODE) { throw 'Compilation failed' }
& "$bin/jar" --create --file dist/pixelpc-0.8.0.jar -C build/classes080 . -C src/main/resources .
if ($LASTEXITCODE) { throw 'Packaging failed' }
