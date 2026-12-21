package pixelpc.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;
import java.util.TreeSet;

record PhoneSettings(Set<String> apps,String wall) {
    static PhoneSettings load(Path file,Set<String> allowed) throws IOException {
        var apps=new TreeSet<String>();
        String wall="";
        if (Files.exists(file)) for (String line:Files.readAllLines(file)) {
            if (allowed.contains(line)) apps.add(line);
            else if (line.startsWith("wall=")) wall=line.substring(5);
        }
        return new PhoneSettings(Set.copyOf(apps),wall);
    }
    static void save(Path file,Set<String> apps,String wall) throws IOException {
        Files.createDirectories(file.getParent());
        var lines=new ArrayList<>(apps);
        lines.add("wall="+wall);
        Files.write(file,lines);
    }
}
