# In-game tests of the projector cinema. Runs hidden Minecraft clients, works in PowerShell 5.1 and 7.
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role solo      one player, picture, input, speed
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role look      screenshots of rooms and equipment
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role ui        screenshots of the control panel
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role server    three games: a world, a host with the browser and a guest
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role web       real sites on the internet without sound, screen sizes
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role sync      timing of picture and sound
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role probe     browser pages under different settings
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role two       three games: a viewer between two cinemas of two other players
#   ./src/test/cinema.ps1 -Minecraft D:\path\to\.minecraft -Role dedicated -AcceptEula
#       a dedicated server, a host with the browser and a guest. The switch means that you agree to
#       the Minecraft EULA (https://aka.ms/MinecraftEULA). Without it the server does not start.
# Results: build/cinema/<role>/*.txt, *.png and game.log. Rinku and its Chromium are taken from the given folder.
param(
    [Parameter(Mandatory=$true)][string]$Minecraft,
    [ValidateSet('solo','look','sync','probe','ui','server','web','two','dedicated')][string]$Role='solo',
    [string]$Version='',
    [int]$Timeout=300,
    [string]$Media='',
    [string]$BrowserLog='LOGSEVERITY_WARNING',
    [string]$Case='',
    [switch]$Meter,
    [switch]$AcceptEula,
    [string]$Run='',
    # Low by default to keep the computer cool. Use -MaxFps 260 only to measure the speed of the game.
    [int]$MaxFps=30,
    [int]$Width=1600,[int]$Height=900
)
$ErrorActionPreference='Stop'
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    $java=Join-Path $env:JAVA_HOME 'bin/java.exe'
    $modVersion=(Get-Content src/main/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
    $jar=(Resolve-Path "dist/pixelpc-$modVersion.jar").Path
    $versions=Join-Path $Minecraft 'versions'
    if (!$Version) {
        # The newest Fabric Loader wins, because Rinku needs a recent one.
        $Version=(Get-ChildItem $versions -Directory | Where-Object { Test-Path (Join-Path $_.FullName "$($_.Name).json") } | ForEach-Object {
            $text=Get-Content (Join-Path $_.FullName "$($_.Name).json") -Raw
            if ($text -match 'KnotClient' -and $text -match '26\.1\.2' -and $text -match 'fabric-loader:(\d+\.\d+\.\d+)') { [pscustomobject]@{Name=$_.Name;Loader=[version]$Matches[1]} }
        } | Sort-Object Loader -Descending | Select-Object -First 1).Name
        if (!$Version) { throw "No Fabric 26.1.2 version in $versions" }
    }
    $dir=Join-Path $versions $Version
    $profile=Get-Content (Join-Path $dir "$Version.json") -Raw | ConvertFrom-Json
    $libraries=Join-Path $Minecraft 'libraries'
    $classpath=@()
    foreach ($lib in $profile.libraries) {
        $allowed=!$lib.rules
        foreach ($rule in $lib.rules) { if (!$rule.os -or !$rule.os.name -or $rule.os.name -eq 'windows') { $allowed=$rule.action -eq 'allow' } }
        if (!$allowed) { continue }
        $path=$lib.artifact.path
        if (!$path) { $path=$lib.downloads.artifact.path }
        if (!$path) {
            $p=$lib.name.Split(':')
            $suffix=if ($p.Length -gt 3) { "-$($p[3])" } else { '' }
            $path="$($p[0].Replace('.','/'))/$($p[1])/$($p[2])/$($p[1])-$($p[2])$suffix.jar"
        }
        $file=Join-Path $libraries $path
        if ((Test-Path $file) -and $classpath -notcontains $file) { $classpath+=$file }
    }
    $root=[IO.Path]::GetFullPath((Join-Path (Get-Location) "build/cinema/$(if ($Run) { $Run } else { $Role })"))
    New-Item -ItemType Directory -Force $root | Out-Null
    Get-ChildItem $root -File | Remove-Item
    # The test mod: compiled against the built mod, loaded next to it.
    $classes=Join-Path $root 'test-classes'
    New-Item -ItemType Directory -Force $classes | Out-Null
    $cp="$jar;"+((Get-ChildItem .tools -Filter *.jar | Where-Object Name -notmatch 'natives|server|windows' | ForEach-Object FullName) -join ';')+';'+((Get-ChildItem .tools/META-INF/libraries,.tools/META-INF/jars -Recurse -Filter *.jar).FullName -join ';')
    $sources=@('src/test/java/pixelpc/cinema/CinemaRoom.java','src/test/java/pixelpc/cinema/CinemaDedicated.java')+(Get-ChildItem src/test/java/pixelpc/client/cinema -Filter *.java | Where-Object Name -notin 'CodecTest.java','SpeakerTest.java' | ForEach-Object FullName)
    & "$env:JAVA_HOME/bin/javac.exe" -nowarn -proc:none -cp $cp -d $classes $sources
    if ($LASTEXITCODE) { throw 'Cinema test compilation failed' }
    '{"schemaVersion":1,"id":"pixelpc_cinema_test","version":"1.0.0","environment":"*","depends":{"pixelpc":"*"},"entrypoints":{"client":["pixelpc.client.cinema.CinemaWorldTest"],"server":["pixelpc.cinema.CinemaDedicated"]}}' | Set-Content (Join-Path $classes 'fabric.mod.json') -Encoding ascii
    $testJar=Join-Path $root 'cinema-test.jar'
    & "$env:JAVA_HOME/bin/jar.exe" --create --file $testJar -C $classes .
    $rinku=(Get-ChildItem (Join-Path $Minecraft 'mods') -Filter 'rinku*.jar' | Select-Object -First 1).FullName
    $natives=Join-Path $dir 'natives'

    # Three games share one computer: smaller heaps and windows for them.
    $heap='-Xmx2G'
    if ($Role -in 'server','dedicated') { $heap='-Xmx1100M'; $Width=1280; $Height=720 }
    if ($Role -eq 'two') { $heap='-Xmx900M'; $Width=854; $Height=480 }
    # Start-Client has a parameter role, and PowerShell does not tell it from Role.
    $dedicated=$Role -eq 'dedicated'
    function Start-Client([string]$name,[string]$role,[string]$server) {
        $game=Join-Path $root $name
        New-Item -ItemType Directory -Force (Join-Path $game 'mods'),(Join-Path $game 'config/rinku') | Out-Null
        Get-ChildItem (Join-Path $game 'mods') -Filter *.jar | Remove-Item
        Copy-Item $jar,$testJar (Join-Path $game 'mods')
        Copy-Item .tools/api.jar (Join-Path $game 'mods/fabric-api.jar')
        if ($role -notin 'viewer','server','two-world','two-guest') {
            Copy-Item $rinku (Join-Path $game 'mods')
            # Chromium is shared through a junction instead of a copy of 430 MB.
            $link=Join-Path $game 'rinku-libraries'
            if (!(Test-Path $link)) { New-Item -ItemType Junction -Path $link -Target (Join-Path $Minecraft 'rinku-libraries') | Out-Null }
        }
        # Chromium reports its problems. Its data folder is private to this client: two processes with
        # one folder fight for it, and the second kills the first, which could be a real game.
        @("cef-native-log-severity=$BrowserLog",'cef-console-log-forwarding-min-severity=LOGSEVERITY_DISABLE','use-cache=true') | Set-Content (Join-Path $game 'config/rinku/rinku.properties') -Encoding ascii
        $mediaLink=Join-Path $game 'mine-os-media'
        $shared=[IO.Path]::GetFullPath((Join-Path (Get-Location) 'build/cinema/media'))
        New-Item -ItemType Directory -Force $shared | Out-Null
        if (!(Test-Path $mediaLink)) { New-Item -ItemType Junction -Path $mediaLink -Target $shared | Out-Null }
        @('lang:ru_ru','soundCategory_music:0.0','soundCategory_master:0.0','inactivityFpsLimit:minimized',"maxFps:$MaxFps",'enableVsync:false','pauseOnLostFocus:false','onboardAccessibility:false','narrator:0',
          'guiScale:0','tutorialStep:none','skipMultiplayerWarning:true','joinedFirstServer:true','renderDistance:6','simulationDistance:5','fov:0.0') | Set-Content (Join-Path $game 'options.txt') -Encoding ascii
        $id=[Math]::Abs($name.GetHashCode()).ToString().PadLeft(12,'0').Substring(0,12)
        $arguments=@($heap,'-Xss1M','--enable-native-access=ALL-UNNAMED','--sun-misc-unsafe-memory-access=allow',"-Djava.library.path=$natives","-Dorg.lwjgl.system.SharedLibraryExtractPath=$natives",
            "-Dpixelpc.hidden=true","-Dpixelpc.cinema=$role","-Dpixelpc.cinemaOut=$root","-Dpixelpc.cinemaMedia=$Media","-Dpixelpc.cinemaCase=$Case","-Dpixelpc.cinemaDedicated=$dedicated",'-cp',(($classpath+(Join-Path $dir "$Version.jar")) -join ';'),$profile.mainClass,
            '--username',$name,'--version',$Version,'--gameDir',$game,'--assetsDir',(Join-Path $Minecraft 'assets'),'--assetIndex',$profile.assetIndex.id,
            '--uuid',"00000000000000000000$id",'--accessToken','0','--userType','legacy','--versionType','release','--width',"$Width",'--height',"$Height")
        if ($server) { $arguments+=@('--quickPlayMultiplayer',$server) }
        $quoted=$arguments | ForEach-Object { if ($_ -match '\s') { '"'+$_+'"' } else { $_ } }
        $local=$env:LOCALAPPDATA
        $env:LOCALAPPDATA=Join-Path $game 'local'
        New-Item -ItemType Directory -Force $env:LOCALAPPDATA | Out-Null
        try { $process=Start-Process $java -ArgumentList $quoted -WorkingDirectory $game -WindowStyle Hidden -RedirectStandardOutput (Join-Path $root "$name.log") -RedirectStandardError (Join-Path $root "$name.err") -PassThru }
        finally { $env:LOCALAPPDATA=$local }
        $null=$process.Handle
        # The person at this computer comes first. Chromium inherits this.
        $process.PriorityClass='BelowNormal'
        return $process
    }
    function Start-Server([switch]$Again) {
        $game=Join-Path $root 'Dedicated'
        if (!$Again) {
            if (Test-Path $game) { Remove-Item $game -Recurse -Force }
            New-Item -ItemType Directory -Force (Join-Path $game 'mods') | Out-Null
            Copy-Item $jar,$testJar (Join-Path $game 'mods')
            Copy-Item .tools/api.jar (Join-Path $game 'mods/fabric-api.jar')
            Add-Type -AssemblyName System.IO.Compression.FileSystem
            $bundle=[IO.Compression.ZipFile]::OpenRead((Resolve-Path .tools/server.jar).Path)
            try { [IO.Compression.ZipFileExtensions]::ExtractToFile(($bundle.Entries | Where-Object FullName -match '^META-INF/versions/.+/server-.+\.jar$'),(Join-Path $game 'server.jar')) } finally { $bundle.Dispose() }
            'eula=true' | Set-Content (Join-Path $game 'eula.txt') -Encoding ascii
            # Only this computer can connect. An empty server would sleep and the script with it.
            @('online-mode=false','enforce-secure-profile=false','server-ip=127.0.0.1','server-port=25799','level-type=minecraft\:flat','gamemode=creative','spawn-protection=0','allow-flight=true',
              'view-distance=6','simulation-distance=5','pause-when-empty-seconds=-1','generate-structures=false') | Set-Content (Join-Path $game 'server.properties') -Encoding ascii
        }
        $loader=foreach ($lib in $profile.libraries) { if ($lib.name -match '^(org\.ow2\.asm|net\.fabricmc):') { $p=$lib.name.Split(':'); Join-Path $libraries "$($p[0].Replace('.','/'))/$($p[1])/$($p[2])/$($p[1])-$($p[2]).jar" } }
        $serverPath=(@($loader | Where-Object { Test-Path $_ })+(Get-ChildItem .tools/META-INF/libraries -Recurse -Filter *.jar).FullName) -join ';'
        $arguments=@('-Xmx1G','--enable-native-access=ALL-UNNAMED','--sun-misc-unsafe-memory-access=allow',"-Dfabric.gameJarPath=$(Join-Path $game 'server.jar')","-Dpixelpc.cinemaOut=$root","-Dpixelpc.cinemaAgain=$Again",
            '-cp',$serverPath,'net.fabricmc.loader.impl.launch.knot.KnotServer','nogui') | ForEach-Object { if ($_ -match '\s') { '"'+$_+'"' } else { $_ } }
        $name=if ($Again) { 'Dedicated2' } else { 'Dedicated' }
        $process=Start-Process $java -ArgumentList $arguments -WorkingDirectory $game -WindowStyle Hidden -RedirectStandardOutput (Join-Path $root "$name.log") -RedirectStandardError (Join-Path $root "$name.err") -PassThru
        $null=$process.Handle
        $process.PriorityClass='BelowNormal'
        return $process
    }
    if ($Role -eq 'dedicated' -and !$AcceptEula) { throw 'A dedicated server needs your consent to the Minecraft EULA (https://aka.ms/MinecraftEULA). Read it and add -AcceptEula.' }
    $running=@()
    $first=$null
    try {
        if ($Role -notin 'server','two','dedicated') { $running+=Start-Client 'Host' $Role '' }
        elseif ($Role -eq 'two') {
            # Only the game "Host" has Chromium. The page of "Second" is painted by the test.
            $running+=Start-Client 'Server' 'two-world' ''
            Start-Sleep -Seconds 12
            $running+=Start-Client 'Host' 'two-host' ''
            Start-Sleep -Seconds 12
            $running+=Start-Client 'Second' 'two-guest' ''
        } elseif ($Role -eq 'dedicated') {
            $first=Start-Server
            $running+=$first
            # The games start only when the server has built the cinema.
            for ($i=0; $i -lt 90 -and !$first.HasExited -and !(Test-Path (Join-Path $root 'mark-world')); $i++) { Start-Sleep -Seconds 1 }
            if (!(Test-Path (Join-Path $root 'mark-world'))) { Get-Content (Join-Path $root 'Dedicated.log') -Tail 25; throw 'The dedicated server did not start' }
            $running+=Start-Client 'Host' 'host' ''
            Start-Sleep -Seconds 14
            $running+=Start-Client 'Viewer' 'viewer' ''
        } else {
            # Three games one after another, so that the computer does not choke while they load.
            $running+=Start-Client 'Server' 'server' ''
            Start-Sleep -Seconds 12
            $running+=Start-Client 'Host' 'host' ''
            Start-Sleep -Seconds 14
            $running+=Start-Client 'Viewer' 'viewer' ''
        }
        $watch=[Diagnostics.Stopwatch]::StartNew()
        $refresh=0; $family=@(); $peaks=@{}
        if ($Meter) { . (Join-Path $PSScriptRoot 'sound-meter.ps1') }
        while (($running | Where-Object { !$_.HasExited }) -and $watch.Elapsed.TotalSeconds -lt $Timeout) {
            Start-Sleep -Milliseconds $(if ($Meter) { 40 } else { 700 })
            if ($Meter) {
                # Only programs of this test count: the games and their Chromium helpers.
                if ($watch.Elapsed.TotalSeconds -ge $refresh) {
                    $refresh=$watch.Elapsed.TotalSeconds+2
                    $games=$running | ForEach-Object Id
                    $family=@($games)+@(Get-CimInstance Win32_Process -Filter "Name='jcef_helper.exe'" | Where-Object { $games -contains $_.ParentProcessId } | ForEach-Object ProcessId)
                }
                $line=(Get-ChildItem $root -Filter *.txt | ForEach-Object { Get-Content $_.FullName } | Where-Object { $_ -like 'LEAK*' } | Select-Object -Last 1)
                if ($line) { foreach ($e in [SoundMeter]::Read().GetEnumerator()) { if ($family -contains [int]$e.Key -and $e.Value -gt $peaks[$line]) { $peaks[$line]=$e.Value } elseif (!$peaks.ContainsKey($line)) { $peaks[$line]=[single]0 } } }
                continue
            }
            # The server stops itself in the middle of the script and comes back as a new process.
            if ($first -and $first.HasExited -and (Test-Path (Join-Path $root 'mark-restart'))) { $first=$null; $running+=Start-Server -Again }
            if ($first -and $first.HasExited) { Write-Output 'BROKEN The server stopped too early'; break }
            # Do not wait for a game that cannot start.
            $broken=Get-ChildItem $root -Filter *.log | Where-Object { Select-String -LiteralPath $_.FullName -Pattern 'Incompatible mods found|Game crashed!|Unreported exception thrown' -Quiet }
            if ($broken) { Write-Output "BROKEN $($broken.Name)"; break }
        }
        $late=$running | Where-Object { !$_.HasExited }
        if ($late) { Write-Output 'TIMEOUT' }
        foreach ($p in $running) { if ($p.HasExited -and $p.ExitCode) { Write-Output ('EXIT CODE 0x{0:X8}' -f $p.ExitCode) } }
    } finally { foreach ($p in $running) { if (!$p.HasExited) { $p.Kill() } } }
    foreach ($k in $peaks.Keys) { Write-Output ('{0}: peak in the speakers {1:F5}' -f $k,$peaks[$k]) }
    foreach ($file in Get-ChildItem $root -Filter *.txt) { Write-Output "== $($file.BaseName)"; Get-Content $file.FullName }
} finally { Pop-Location }
