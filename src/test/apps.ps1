# Run after ./build.ps1. Checks the packaged catalog without launching Minecraft.
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    $bin = Join-Path $env:JAVA_HOME 'bin'
    $version = (Get-Content src/main/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
    $jar = "dist/pixelpc-$version.jar"
    $files = & "$bin/jar" tf $jar
    if ($LASTEXITCODE) { throw "Cannot read $jar" }
    $expected = @(Get-ChildItem 'src/main/java/pixelpc/client/apps/*/App.java' -File |
        ForEach-Object { "pixelpc/client/apps/$($_.Directory.Name)/App" } | Sort-Object)
    $actual = @($files | Where-Object { $_ -cmatch '^pixelpc/client/apps/[^/]+/App\.class$' } |
        ForEach-Object { $_ -replace '\.class$','' } | Sort-Object)
    if (!$expected.Count -or ($expected -join ',') -cne ($actual -join ',')) {
        throw "App sources differ from $jar. Rebuild the mod."
    }
    $catalog = & "$bin/javap" -c -cp $jar pixelpc.client.AppCatalog
    if ($LASTEXITCODE) { throw 'AppCatalog missing' }
    foreach ($entry in $expected) {
        if (!($catalog -cmatch ([regex]::Escape($entry)+'\."<init>"'))) {
            throw "Missing app constructor in catalog: $entry"
        }
    }
    Write-Output "Registered apps: $($actual.Count)"
    $jna = (Get-ChildItem .tools/META-INF/libraries -Recurse -Filter 'jna*.jar').FullName -join ';'
    $cp = "$jar;.tools/client.jar;$jna"
    $tests = 'src/test/java/pixelpc/client'
    & "$bin/javac" -proc:none -cp $cp -d build/app-tests "$tests/../CallHardwareTest.java" "$tests/../FittingTest.java" "$tests/../TowerCoolingTest.java" "$tests/../ServerSettingsTest.java" "$tests/../MineIdStoreTest.java" "$tests/../MineIdDevicesTest.java" "$tests/../GameLibraryTest.java" "$tests/../MineBankTest.java" "$tests/../MineMailTest.java" "$tests/../CrashTest.java" "$tests/../PlinkoTest.java" "$tests/../BlackjackTest.java" "$tests/../RouletteTest.java" "$tests/../PokerHistoryTest.java" "$tests/../PokerRoomsTest.java" "$tests/../HoldemTest.java" "$tests/../DimeStatsTest.java" "$tests/../DimeWithdrawalTest.java" "$tests/../BimineTest.java" "$tests/apps/mineium/BiminePageTest.java" "$tests/../BankServicesTest.java" "$tests/../WorkShiftTest.java" "$tests/../AtmTest.java" "$tests/apps/minebank/BankAppTest.java" "$tests/PhoneTest.java" "$tests/VoiceLevelsTest.java" "$tests/CallTest.java" "$tests/PrivacyTest.java" "$tests/PowerChimeTest.java" "$tests/DataNoticeTest.java" "$tests/../MailPrivacyTest.java" "$tests/apps/minecord/CameraRasterTest.java" "$tests/apps/minetify/MusicTest.java" "$tests/apps/minestudio/StudioTest.java" "$tests/apps/dime/LobbyTest.java" "$tests/AppSessionTest.java" "$tests/DesktopPreferencesTest.java" "$tests/AppTabsTest.java" "$tests/apps/steamine/SteamineTest.java" "$tests/apps/mine/MineStatsTest.java" "$tests/DesktopToolsTest.java" "$tests/WindowFrameTest.java" "$tests/ShortcutGridTest.java" "$tests/../SharedDriveTest.java" "$tests/../RemovableDriveTest.java" "$tests/../MineCloudTest.java" "$tests/../MineDiskTest.java" "$tests/apps/notes/NotesTest.java" "$tests/apps/notes/EditorTest.java" "$tests/apps/notes/ExplorerTest.java" "$tests/apps/files/SharingTest.java" "$tests/apps/files/FileSearchTest.java" "$tests/apps/snake/SnakeGameTest.java" "$tests/apps/blaster/BlasterGameTest.java"
    if ($LASTEXITCODE) { throw 'Test compilation failed' }
    $libraries = (Get-ChildItem .tools/META-INF/libraries -Recurse -Filter '*.jar').FullName -join ';'
    & "$bin/java" -ea -cp "build/app-tests;$cp;$libraries" pixelpc.client.PhoneTest
    if ($LASTEXITCODE) { throw 'PhoneTest failed' }
    & "$bin/java" -ea -cp "build/app-tests;$cp;$libraries" pixelpc.CallHardwareTest
    if ($LASTEXITCODE) { throw 'CallHardwareTest failed' }
    foreach ($test in 'FittingTest','TowerCoolingTest','ServerSettingsTest','MineIdStoreTest','MineIdDevicesTest','GameLibraryTest','MineBankTest','MineMailTest','MailPrivacyTest','CrashTest','PlinkoTest','BlackjackTest','RouletteTest','PokerHistoryTest','PokerRoomsTest','HoldemTest','DimeStatsTest','DimeWithdrawalTest','BimineTest','BankServicesTest','WorkShiftTest','AtmTest','RemovableDriveTest','MineCloudTest','MineDiskTest') {
        & "$bin/java" -ea -cp "build/app-tests;$cp" "pixelpc.$test"
        if ($LASTEXITCODE) { throw "$test failed" }
    }
    & "$bin/java" -ea -cp "build/app-tests;$cp" pixelpc.SharedDriveTest
    if ($LASTEXITCODE) { throw 'SharedDriveTest failed' }
    foreach ($test in 'apps.mineium.BiminePageTest','VoiceLevelsTest','CallTest','PrivacyTest','PowerChimeTest','DataNoticeTest','apps.minecord.CameraRasterTest','apps.minetify.MusicTest','apps.minestudio.StudioTest','DesktopPreferencesTest','WindowFrameTest','DesktopToolsTest','AppTabsTest','apps.minebank.BankAppTest','apps.steamine.SteamineTest','apps.mine.MineStatsTest','ShortcutGridTest','apps.dime.LobbyTest','AppSessionTest','apps.notes.NotesTest','apps.notes.EditorTest','apps.notes.ExplorerTest','apps.files.SharingTest','apps.files.FileSearchTest','apps.snake.SnakeGameTest','apps.blaster.BlasterGameTest') {
        & "$bin/java" -ea -cp "build/app-tests;$cp" "pixelpc.client.$test"
        if ($LASTEXITCODE) { throw "$test failed" }
    }
    # Projector cinema: rules and logic without the game. The stub replaces Fabric Loader, which starts only with it.
    & "$bin/javac" -proc:none -encoding UTF-8 -cp "$cp;$libraries" -d build/cinema-unit src/test/stubs/net/fabricmc/loader/api/FabricLoader.java src/test/java/pixelpc/cinema/CinemaRulesTest.java "$tests/cinema/CinemaLogicTest.java"
    if ($LASTEXITCODE) { throw 'Cinema test compilation failed' }
    foreach ($test in 'cinema.CinemaRulesTest','client.cinema.CinemaLogicTest') {
        & "$bin/java" -ea -cp "build/cinema-unit;$cp;$libraries" "pixelpc.$test"
        if ($LASTEXITCODE) { throw "$test failed" }
    }
    # CodecTest and SpeakerTest are started by hand. They need the LWJGL natives of an installed game, and CodecTest
    # also downloads FFmpeg (32 MB) into its folder on the first run. SpeakerTest renders into memory and is silent.
    #   $lwjgl = (Get-ChildItem D:/path/to/.minecraft/libraries/org/lwjgl -Recurse -Filter '*.jar' | Where-Object Name -match '3\.4\.1(-natives-windows)?\.jar$').FullName -join ';'
    #   $libraries = (Get-ChildItem .tools/META-INF/libraries -Recurse -Filter '*.jar').FullName -join ';'
    #   $cp = "dist/pixelpc-0.92.2.jar;.tools/client.jar;.tools/javacpp.jar;.tools/ffmpeg.jar;$lwjgl;$libraries"
    #   $sources = 'src/test/java/pixelpc/client/cinema/CodecTest.java','src/test/java/pixelpc/client/cinema/SpeakerTest.java'
    #   & "$env:JAVA_HOME/bin/javac" -proc:none -cp $cp -d build/cinema-media-tests $sources
    #   & "$env:JAVA_HOME/bin/java" -ea --enable-native-access=ALL-UNNAMED -cp "build/cinema-media-tests;$cp" pixelpc.client.cinema.CodecTest build/cinema/media
    #   & "$env:JAVA_HOME/bin/java" -ea --enable-native-access=ALL-UNNAMED -cp "build/cinema-media-tests;$cp" pixelpc.client.cinema.SpeakerTest
} finally {
    Pop-Location
}
