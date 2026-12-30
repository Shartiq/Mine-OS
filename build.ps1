$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$bin = Join-Path $env:JAVA_HOME bin
New-Item -ItemType Directory -Force .tools,build/classes0310,dist | Out-Null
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
$version = Get-Content .tools/version.json -Raw | ConvertFrom-Json
$downloads = $version.downloads
foreach ($module in 'lwjgl','lwjgl-tinyfd','lwjgl-openal') {
    $artifact = ($version.libraries | Where-Object name -eq "org.lwjgl:${module}:3.4.1").downloads.artifact
    Get-Dependency $artifact.url ".tools/$module.jar"
    if ((Get-FileHash ".tools/$module.jar" -Algorithm SHA1).Hash -ne $artifact.sha1) { throw "Invalid $module" }
}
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
# Mixin annotations for the hidden preview window (provided by Fabric Loader at runtime).
Get-Dependency 'https://maven.fabricmc.net/net/fabricmc/sponge-mixin/0.17.5+mixin.0.8.7/sponge-mixin-0.17.5+mixin.0.8.7.jar' .tools/mixin.jar
if ((Get-FileHash .tools/mixin.jar).Hash -ne '03F0065023BFC3045D71BFB99872451D9AD5A0800A5A0DAC34AB8C7D5C134F5D') { throw 'Invalid Mixin' }
Get-Dependency https://repo.maven.apache.org/maven2/javazoom/jlayer/1.0.1/jlayer-1.0.1.jar .tools/jlayer.jar
if ((Get-FileHash .tools/jlayer.jar).Hash -ne '850508C837454A1B06017C32A36876FAE516DE1E89A829F725FEE1E6DCC52000') { throw 'Invalid JLayer' }
Get-Dependency https://repo.maven.apache.org/maven2/javazoom/jlayer/1.0.1/jlayer-1.0.1-sources.jar .tools/jlayer-src.jar
if ((Get-FileHash .tools/jlayer-src.jar).Hash -ne 'ECDE410FC8940AB5D8D5A1D5C585870A3A194F4001701E66A27B8DD8CB7B75CE') { throw 'Invalid JLayer source' }
Get-Dependency https://www.gnu.org/licenses/old-licenses/lgpl-2.1.txt .tools/lgpl.txt
if ((Get-FileHash .tools/lgpl.txt).Hash -ne '20E50FE7AAE3E56378EBF0417D9DE904F55A0E61E4DF315333E632A4D3555D95') { throw 'Invalid license' }
New-Item -ItemType Directory -Force build/classes0310/META-INF/jars,build/jlayer | Out-Null
$nested = 'build/classes0310/META-INF/jars/jlayer.jar'
Copy-Item .tools/jlayer.jar $nested -Force
Copy-Item .tools/lgpl.txt build/jlayer/LICENSE.txt -Force
Copy-Item .tools/jlayer-src.jar build/jlayer/sources.zip -Force
'{"schemaVersion":1,"id":"pixelpc_jlayer","version":"1.0.1","name":"JavaZoom JLayer","license":"LGPL-2.1-or-later","environment":"client"}' | Set-Content build/jlayer/fabric.mod.json -Encoding ascii
& "$bin/jar" --update --file $nested -C build/jlayer .
if ($LASTEXITCODE) { throw 'JLayer packaging failed' }
# Java bindings of FFmpeg for the projector cinema. The game downloads the native libraries itself, see MediaRuntime.
$apache = (Get-ChildItem .tools/META-INF/libraries -Recurse -Filter 'commons-io-*.jar').FullName
foreach ($module in @(
    @{ name='javacpp'; version='1.5.13'; hash='077F27D663CC928ADCE43E912A90EC06F97F92F120CA02D414735AE0FB1C743C'
       mod='{"schemaVersion":1,"id":"pixelpc_javacpp","version":"1.5.13","name":"JavaCPP","license":"Apache-2.0"}' },
    @{ name='ffmpeg'; version='8.0.1-1.5.13'; hash='04EEA81256800AC56B46ECC86DD4340EC5BC8341E5ECF3DF373ABE0F4D352AD0'
       mod='{"schemaVersion":1,"id":"pixelpc_ffmpeg","version":"8.0.1","name":"JavaCPP Presets for FFmpeg","license":"Apache-2.0","depends":{"pixelpc_javacpp":"*"}}' }
)) {
    $name = $module.name
    Get-Dependency "https://repo.maven.apache.org/maven2/org/bytedeco/$name/$($module.version)/$name-$($module.version).jar" ".tools/$name.jar"
    if ((Get-FileHash ".tools/$name.jar").Hash -ne $module.hash) { throw "Invalid $name" }
    New-Item -ItemType Directory -Force "build/$name" | Out-Null
    $nested = "build/classes0310/META-INF/jars/$name.jar"
    Copy-Item ".tools/$name.jar" $nested -Force
    # The jars carry no license text. Apache Commons IO from the game libraries has the same one.
    tar -xf $apache -C "build/$name" --strip-components 1 META-INF/LICENSE.txt
    if ($LASTEXITCODE) { throw 'License extraction failed' }
    $module.mod | Set-Content "build/$name/fabric.mod.json" -Encoding ascii
    & "$bin/jar" --update --file $nested -C "build/$name" .
    if ($LASTEXITCODE) { throw "$name packaging failed" }
}
$cp = (Get-ChildItem .tools/META-INF/libraries,.tools/META-INF/jars -Recurse -Filter *.jar).FullName -join ';'
# App packages are discovered at build time. No client classes are loaded on the server.
$appRoot = 'src/main/java/pixelpc/client/apps'
$entries = foreach ($folder in (Get-ChildItem -Directory $appRoot | Sort-Object Name)) {
    if (!(Test-Path -LiteralPath (Join-Path $folder.FullName 'App.java'))) { continue }
    if ($folder.Name -cnotmatch '^[a-z][a-z0-9_]*$') { throw "Invalid app package: $($folder.Name)" }
    "        apps.add(new pixelpc.client.apps.$($folder.Name).App(context));"
}
@"
package pixelpc.client;

final class AppCatalog {
    static java.util.List<DesktopApp> create(DesktopApp.Context context) {
        var apps=new java.util.ArrayList<DesktopApp>();
$($entries -join "`n")
        apps.sort(java.util.Comparator.comparingInt(DesktopApp::order));
        return java.util.List.copyOf(apps);
    }
}
"@ | Set-Content -Encoding ascii build/AppCatalog.java
# Only keep compiled classes for sources in this build (including removed apps).
$classes = Join-Path $PSScriptRoot 'build/classes0310/pixelpc'
if (Test-Path -LiteralPath $classes) {
    $resolved = (Resolve-Path -LiteralPath $classes).Path
    if ($resolved -ne [IO.Path]::GetFullPath($classes)) { throw 'Unexpected compilation directory' }
    Get-ChildItem -LiteralPath $resolved -File -Recurse -Filter '*.class' | ForEach-Object {
        Remove-Item -LiteralPath $_.FullName
    }
}
# Windows allows 32767 characters in a command, so the compiler reads the list of files from a file.
Get-ChildItem src/main/java -Recurse -Filter *.java | ForEach-Object { (Resolve-Path -LiteralPath $_.FullName -Relative).Replace('\','/') } | Set-Content -Encoding ascii build/sources.txt
& "$bin/javac" -source 25 -target 25 -proc:none -cp ".tools/client.jar;.tools/lwjgl.jar;.tools/lwjgl-tinyfd.jar;.tools/lwjgl-openal.jar;.tools/rinku.jar;.tools/jlayer.jar;.tools/javacpp.jar;.tools/ffmpeg.jar;.tools/loader.jar;.tools/mixin.jar;$cp" -d build/classes0310 build/AppCatalog.java "@build/sources.txt"
if ($LASTEXITCODE) { throw 'Compilation failed' }
& "$bin/jar" --create --file dist/pixelpc-0.93.0.jar -C build/classes0310 . -C src/main/resources .
if ($LASTEXITCODE) { throw 'Packaging failed' }
