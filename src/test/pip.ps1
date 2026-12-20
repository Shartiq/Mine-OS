# Run after build.ps1. Keep test doubles off the production classpath.
param([string]$Jar)
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    if (!$Jar) {
        $version = (Get-Content src/main/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
        $Jar = "dist/pixelpc-$version.jar"
    }
    $libs = (Get-ChildItem .tools/META-INF/libraries,.tools/META-INF/jars -Recurse -Filter *.jar).FullName -join ';'
    $cp = "$Jar;.tools/client.jar;.tools/loader.jar;.tools/mixin.jar;$libs"
    $bin = Join-Path $env:JAVA_HOME bin
    & "$bin/javac" '-proc:none' -cp $cp -d build/pip-tests src/test/pip/Minecraft.java src/test/pip/PipSessionTest.java
    if ($LASTEXITCODE) { throw 'PiP test compilation failed' }
    & "$bin/java" '-ea:pixelpc...' -cp "build/pip-tests;$cp" pixelpc.client.PipSessionTest
    if ($LASTEXITCODE) { throw 'PiP checks failed' }
} finally {
    Pop-Location
}
