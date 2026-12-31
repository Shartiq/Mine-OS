package net.fabricmc.loader.api;

import java.nio.file.Path;

// Stands in for Fabric Loader in unit tests, because the real one starts only together with the game.
// Classes under test ask it for nothing but the folder of the settings. The folder does not exist.
public interface FabricLoader {
    static FabricLoader getInstance() { return ()->Path.of(System.getProperty("java.io.tmpdir"),"mine-os-no-settings"); }
    Path getConfigDir();
}
