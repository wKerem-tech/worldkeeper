package io.github.wkeremtech.worldkeeper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackupsTest {
    private static final LocalDateTime NOON = LocalDateTime.of(2026, 1, 2, 12, 0, 0);
    @TempDir
    private Path dir;
    private Path world;
    private Path saves;
    private Backups backups;
    private final byte[] region = new byte[200_000];

    @BeforeEach
    void makeWorld() throws IOException {
        new Random(1).nextBytes(region);
        saves = dir.resolve("saves");
        world = saves.resolve("My World");
        Files.createDirectories(world.resolve("region"));
        Files.writeString(world.resolve("level.dat"), "level");
        Files.write(world.resolve("region/r.0.0.mca"), region);
        Files.writeString(world.resolve("session.lock"), "x");
        backups = new Backups(dir.resolve("backups"));
    }

    @Test
    void comesBackExactlyAsItWas() throws IOException {
        backups.create(world, "Büyük Dünya", NOON, () -> false);
        Backups.Backup backup = backups.list().getFirst();
        assertEquals("Büyük Dünya", backup.world());
        assertEquals("My World", backup.folder());
        assertEquals(NOON, backup.when());

        Path restored = Backups.restore(backup, saves);
        assertFalse(restored.equals(world));
        assertArrayEquals(region, Files.readAllBytes(restored.resolve("region/r.0.0.mca")));
        assertFalse(Files.exists(restored.resolve("session.lock")));
        assertFalse(Backups.restore(backup, saves).equals(restored), "a second restore gets its own folder");
    }

    @Test
    void keepsTheNewest() throws IOException {
        for (int i = 0; i < 4; i++) backups.create(world, "w", NOON.plusHours(i), () -> false);
        Path foreign = backups.root().resolve("My World/my own copy.zip");
        Files.writeString(foreign, "mine");
        backups.prune("My World", 2);
        assertEquals(2, backups.list().size());
        assertEquals(NOON.plusHours(3), backups.list().getFirst().when());
        assertTrue(Files.exists(foreign), "files of the player are never deleted");
        backups.prune("My World", 0);
        assertEquals(1, backups.list().size(), "at least one always stays");
    }

    @Test
    void cancellingLeavesNothingBehind() throws IOException {
        assertThrows(Backups.Cancelled.class, () -> backups.create(world, "w", NOON, () -> true));
        assertTrue(backups.list().isEmpty());
        try (var files = Files.list(backups.root().resolve("My World"))) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void refusesPathsOutsideTheWorld() throws IOException {
        Path evil = backups.root().resolve("x/2026-01-02_12-00-00.zip");
        Files.createDirectories(evil.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(evil))) {
            zip.putNextEntry(new ZipEntry("x/../../evil.txt"));
            zip.write(1);
            zip.closeEntry();
        }
        assertThrows(IOException.class, () -> Backups.restore(backups.list().getFirst(), saves));
        assertFalse(Files.exists(dir.resolve("evil.txt")));
        assertFalse(Files.exists(saves.resolve("evil.txt")));
    }
}
