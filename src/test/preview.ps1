# Run after ./build.ps1. Starts Minecraft hidden, takes Steamine screenshots and exits.
# The window is never shown (see PreviewWindowMixin), sound is off except for the low-volume BIOS check and optional bench WAV export and a separate game folder is used.
#   ./src/test/preview.ps1 -Minecraft D:\path\to\.minecraft
# Screenshots: build/preview/*.png, list and errors: build/preview/done.txt, log: build/preview/game.log
param(
    [string]$Minecraft = "$env:APPDATA\.minecraft",
    [string]$Version = '',
    [string]$Out = 'build/preview',
    [int]$Timeout = 300,
    [string]$Language = 'ru_ru',
    [switch]$Assembly,
    [switch]$AssemblyWorld,
    [switch]$BenchAudio,
    [switch]$DryCooler,
    [switch]$QuickAssembly,
    [switch]$Performance,
    [switch]$CloseUp,
    [switch]$Peripherals,
    [switch]$Monitors,
    [switch]$Bios,
    [switch]$Classic,
    [ValidateRange(1,120)][int]$Seconds=60,
    [string]$BenchmarkJar
)
$ErrorActionPreference = 'Stop'
if ($Peripherals -or $Monitors -or $Bios -or $Classic) { $Performance=$true }
$oldDrivers=$env:ALSOFT_DRIVERS
$oldConf=$env:ALSOFT_CONF
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    $java = Join-Path $env:JAVA_HOME 'bin/java.exe'
    if (!(Test-Path $java)) { throw 'Set JAVA_HOME to JDK 25' }
    $modVersion = (Get-Content src/main/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
    $jar = if ($Performance -and $BenchmarkJar) {Resolve-Path $BenchmarkJar} else {Resolve-Path "dist/pixelpc-$modVersion.jar"}
    $versions = Join-Path $Minecraft 'versions'
    if (!$Version) {
        $Version = (Get-ChildItem $versions -Directory | Where-Object Name -match '26\.1\.2' |
            Where-Object { (Get-Content (Join-Path $_.FullName "$($_.Name).json") -Raw) -match 'KnotClient' } |
            Select-Object -First 1).Name
        if (!$Version) { throw "No Fabric 26.1.2 version in $versions" }
    }
    $dir = Join-Path $versions $Version
    $profile = Get-Content (Join-Path $dir "$Version.json") -Raw | ConvertFrom-Json
    $libraries = Join-Path $Minecraft 'libraries'

    function Test-Allowed($rules) {
        if (!$rules) { return $true }
        $allowed = $false
        foreach ($rule in $rules) {
            $match = !$rule.os -or !$rule.os.name -or $rule.os.name -eq 'windows'
            if ($match) { $allowed = $rule.action -eq 'allow' }
        }
        return $allowed
    }
    $classpath = [System.Collections.Generic.List[string]]::new()
    foreach ($lib in $profile.libraries) {
        if (!(Test-Allowed $lib.rules)) { continue }
        $path = $lib.artifact.path
        if (!$path) { $path = $lib.downloads.artifact.path }
        if (!$path) {
            $parts = $lib.name.Split(':')
            $suffix = if ($parts.Length -gt 3) { "-$($parts[3])" } else { '' }
            $path = "$($parts[0].Replace('.','/'))/$($parts[1])/$($parts[2])/$($parts[1])-$($parts[2])$suffix.jar"
        }
        $file = Join-Path $libraries $path
        if ((Test-Path $file) -and !$classpath.Contains($file)) { $classpath.Add($file) }
    }
    $classpath.Add((Join-Path $dir "$Version.jar"))

    $Out = [IO.Path]::GetFullPath((Join-Path (Get-Location) $Out))
    $game = Join-Path $Out 'game'
    New-Item -ItemType Directory -Force (Join-Path $game 'mods') | Out-Null
    if ($Performance -and (Test-Path (Join-Path $game 'options.txt'))) {throw 'Use a new output directory for each benchmark'}
    Get-ChildItem (Join-Path $game 'mods') -Filter *.jar | Remove-Item
    Copy-Item $jar (Join-Path $game 'mods')
    Copy-Item .tools/api.jar (Join-Path $game 'mods/fabric-api.jar')
    if ($BenchAudio) {
        if (!$AssemblyWorld) { throw 'BenchAudio requires AssemblyWorld' }
        $env:ALSOFT_DRIVERS='wave'
        $env:ALSOFT_CONF=Join-Path $game 'alsoft.ini'
        @('[wave]','file=bench.wav') | Set-Content $env:ALSOFT_CONF -Encoding ascii
    }
    @("lang:$Language",'soundCategory_music:0.0',$(if ($Bios -or $BenchAudio) {"soundCategory_master:0.08"} else {"soundCategory_master:0.0"}),'inactivityFpsLimit:minimized','maxFps:60','pauseOnLostFocus:false','onboardAccessibility:false','narrator:0',
      'guiScale:0','tutorialStep:none','skipMultiplayerWarning:true','joinedFirstServer:true') |
        Set-Content (Join-Path $game 'options.txt') -Encoding ascii
    Remove-Item (Join-Path $Out '*.png'),(Join-Path $Out 'done.txt') -ErrorAction SilentlyContinue

    $preview="-Dpixelpc.preview=$Out"
    if ($Performance) {
        $Timeout=[Math]::Max($Timeout,15*$Seconds+240)
        $options=Join-Path $game 'options.txt'
        (Get-Content $options) -replace 'maxFps:60','maxFps:260' | Set-Content $options -Encoding ascii
        @('enableVsync:false','renderDistance:6','simulationDistance:5','fov:0.0') | Add-Content $options -Encoding ascii
    }
    if ($AssemblyWorld -or $Performance) {
        $preview="-Dpixelpc.testAssembly=$Out"
        $classes=Join-Path $Out 'assembly-test'
        New-Item -ItemType Directory -Force $classes | Out-Null
        $cp="$jar;.tools/client.jar;.tools/loader.jar;"+((Get-ChildItem .tools/META-INF/libraries,.tools/META-INF/jars -Recurse -Filter *.jar).FullName -join ';')
        $test=if ($Performance) {'PcPerformanceTest'} else {'AssemblyWorldTest'}
        $sources=@("src/test/java/pixelpc/client/$test.java")
        if ($test -eq 'AssemblyWorldTest') { $sources+='src/test/java/pixelpc/ServiceWorld.java' }
        & "$env:JAVA_HOME/bin/javac.exe" -proc:none -cp $cp -d $classes @sources
        if ($LASTEXITCODE) {throw "Assembly test compilation failed"}
        '{"schemaVersion":1,"id":"pixelpc_world_test","version":"1.0.0","environment":"client","depends":{"pixelpc":"*"},"entrypoints":{"client":["pixelpc.client.AssemblyWorldTest"]}}'.Replace('AssemblyWorldTest',$test) | Set-Content (Join-Path $classes 'fabric.mod.json') -Encoding ascii
        [IO.Compression.ZipFile]::CreateFromDirectory($classes,(Join-Path $game 'mods/assembly-test.jar'))
    }
    $natives = Join-Path $dir 'natives'
    $arguments = @(
        '-Xmx2G','-Xss1M','--enable-native-access=ALL-UNNAMED','--sun-misc-unsafe-memory-access=allow',
        "-Djava.library.path=$natives","-Dorg.lwjgl.system.SharedLibraryExtractPath=$natives",
        $preview,"-Dpixelpc.quick=$($QuickAssembly.IsPresent)","-Dpixelpc.dry=$($DryCooler.IsPresent)","-Dpixelpc.classic=$($Classic.IsPresent)","-Dpixelpc.bios=$($Bios.IsPresent)","-Dpixelpc.monitors=$($Monitors.IsPresent)","-Dpixelpc.peripherals=$($Peripherals.IsPresent)","-Dpixelpc.closeUp=$($CloseUp.IsPresent)","-Dpixelpc.seconds=$Seconds","-Dpixelpc.assembly=$($Assembly.IsPresent)",
        '-cp',($classpath -join ';'),$profile.mainClass,
        '--username','Preview','--version',$Version,'--gameDir',$game,
        '--assetsDir',(Join-Path $Minecraft 'assets'),'--assetIndex',$profile.assetIndex.id,
        '--uuid','00000000000000000000000000000001','--accessToken','0','--userType','legacy',
        '--versionType','release','--width','1600','--height','900'
    ) | ForEach-Object { if ($_ -match '\s') { '"' + $_ + '"' } else { $_ } }
    $log = Join-Path $Out 'game.log'
    $process = Start-Process $java -ArgumentList $arguments -WorkingDirectory $game -WindowStyle Hidden `
        -RedirectStandardOutput $log -RedirectStandardError (Join-Path $Out 'game.err') -PassThru
    if (!$process.WaitForExit($Timeout * 1000)) {
        $process.Kill()
        throw "Preview did not finish in $Timeout s. See $log"
    }
    if (!(Test-Path (Join-Path $Out 'done.txt'))) { throw "No screenshots. See $log" }
    Get-Content (Join-Path $Out 'done.txt')
    Write-Output "Screenshots: $Out"
} finally {
    if ($BenchAudio) {
        $env:ALSOFT_DRIVERS=$oldDrivers
        $env:ALSOFT_CONF=$oldConf
    }
    Pop-Location
}
