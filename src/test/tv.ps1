# Compile the production relay against isolated world and networking doubles.
param([string]$Jar,[string]$ToolsDir='.tools')
$ErrorActionPreference='Stop'
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    if (!$Jar) {
        $version=(Get-Content src/main/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
        $Jar="dist/pixelpc-$version.jar"
    }
    $libs=(Get-ChildItem "$ToolsDir/META-INF/libraries","$ToolsDir/META-INF/jars" -Recurse -Filter *.jar).FullName -join ';'
    $cp="$Jar;$ToolsDir/client.jar;$libs"
    $files=(Get-ChildItem src/test/tv/*.java).FullName
    javac -proc:none -cp $cp -d build/tv-tests src/main/java/pixelpc/LiveTv.java $files
    if ($LASTEXITCODE) { throw 'TV test compilation failed' }
    java -ea:pixelpc... -cp "build/tv-tests;$cp" pixelpc.TvDialTest
    if ($LASTEXITCODE) { throw 'TV remote checks failed' }
    java -ea:pixelpc... -cp "build/tv-tests;$cp" pixelpc.TvBulletinTest
    if ($LASTEXITCODE) { throw 'TV bulletin checks failed' }
    java -ea:pixelpc... -cp "build/tv-tests;$cp" pixelpc.LiveTvTest
    if ($LASTEXITCODE) { throw 'TV checks failed' }
    java -ea:pixelpc... -cp "build/tv-tests;$cp" pixelpc.client.apps.minecord.TvSignalTest
    if ($LASTEXITCODE) { throw 'TV signal checks failed' }
} finally {
    Pop-Location
}
