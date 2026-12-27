package director.app.web;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.Map;

class LogosTest {
    @Test void ownLogosAreFoundByTheNameOfTheClub(@TempDir Path dir) throws Exception {
        assertEquals(Map.of(), Logos.find(dir, Map.of(1L, "Arsenal")));
        Path spain = Files.createDirectories(dir.resolve("logos/Spain"));
        for (String f : new String[]{"Atletico Madrid.png", "Málaga CF.svg", "Inter.png", "Notes.txt"}) Files.writeString(spain.resolve(f), "x");
        var found = Logos.find(dir, Map.of(1L, "Atlético Madrid", 2L, "Málaga", 3L, "Inter FC", 4L, "Inter Club", 5L, "Notes", 6L, "Real Madrid"));
        assertEquals(java.util.Set.of(1L, 2L), found.keySet(), "Inter could be either club, and a text file is no logo");
        assertTrue(found.get(1L).startsWith("/media/logos/Spain/Atletico%20Madrid.png?v="), found.get(1L));
    }
}
