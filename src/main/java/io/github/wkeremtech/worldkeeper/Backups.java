package io.github.wkeremtech.worldkeeper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Writing, listing and restoring the zips. Knows nothing about the game, so it can be tested alone. */
public final class Backups {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final String LOCK = "session.lock";

    /** @param world the name shown in the game, @param folder the folder the world came from */
    public record Backup(Path file, String folder, String world, LocalDateTime when, long size) {
    }

    public static final class Cancelled extends IOException {
        Cancelled() {
            super("cancelled");
        }
    }

    private final Path root;

    public Backups(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    public static long size(Path folder) throws IOException {
        long total = 0;
        for (Path file : files(folder)) total += Files.size(file);
        return total;
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> all = Files.walk(folder)) {
            return all.filter(Files::isRegularFile).filter(file -> !file.getFileName().toString().equals(LOCK)).toList();
        }
    }

    /** Writes the zip under a temporary name and gives it the real one only after checking it. */
    public Path create(Path world, String name, LocalDateTime when, BooleanSupplier cancelled) throws IOException {
        String folder = world.getFileName().toString();
        Path target = root.resolve(folder).resolve(STAMP.format(when) + ".zip");
        Path part = target.resolveSibling(target.getFileName() + ".part");
        Files.createDirectories(target.getParent());
        try {
            int written = 0;
            byte[] buffer = new byte[1 << 16];
            try (OutputStream out = Files.newOutputStream(part); ZipOutputStream zip = new ZipOutputStream(out)) {
                // Region files are compressed already, so more effort would only cost time.
                zip.setLevel(Deflater.BEST_SPEED);
                zip.setComment(name);
                for (Path file : files(world)) {
                    ZipEntry entry = new ZipEntry(folder + "/" + world.relativize(file).toString().replace('\\', '/'));
                    entry.setLastModifiedTime(Files.getLastModifiedTime(file));
                    zip.putNextEntry(entry);
                    try (var in = Files.newInputStream(file)) {
                        for (int n; (n = in.read(buffer)) > 0; ) {
                            if (cancelled.getAsBoolean()) throw new Cancelled();
                            zip.write(buffer, 0, n);
                        }
                    }
                    zip.closeEntry();
                    written++;
                }
            }
            if (written == 0) throw new IOException("the world folder is empty");
            try (ZipFile check = new ZipFile(part.toFile())) {
                if (check.size() != written) throw new IOException("the zip is incomplete");
            }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            return target;
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /** Newest first. Files that this mod did not name are left out, and so never deleted either. */
    public List<Backup> list() {
        List<Backup> found = new ArrayList<>();
        if (!Files.isDirectory(root)) return found;
        try (Stream<Path> zips = Files.walk(root, 2)) {
            for (Path file : zips.filter(f -> f.getFileName().toString().endsWith(".zip")).toList()) {
                String stem = file.getFileName().toString().replaceFirst("\\.zip$", "");
                String folder = file.getParent().getFileName().toString();
                try (ZipFile zip = new ZipFile(file.toFile())) {
                    String name = zip.getComment();
                    found.add(new Backup(file, folder, name == null || name.isBlank() ? folder : name,
                            LocalDateTime.parse(stem, STAMP), Files.size(file)));
                } catch (IOException | DateTimeParseException ignored) {
                    // Not one of ours, or damaged: do not offer it.
                }
            }
        } catch (IOException e) {
            System.err.println("[worldkeeper] Could not list the backups: " + e);
        }
        found.sort(Comparator.comparing(Backup::when).reversed());
        return found;
    }

    public List<Backup> list(String folder) {
        return list().stream().filter(backup -> backup.folder.equals(folder)).toList();
    }

    public void prune(String folder, int keep) throws IOException {
        List<Backup> mine = list(folder);
        for (int i = Math.max(1, keep); i < mine.size(); i++) Files.deleteIfExists(mine.get(i).file);
    }

    /** Unpacks into a new folder in {@code saves} and returns it. Nothing that exists is touched. */
    public static Path restore(Backup backup, Path saves) throws IOException {
        String base = backup.folder + "-" + STAMP.format(backup.when);
        Path target = saves.resolve(base);
        for (int i = 2; Files.exists(target); i++) target = saves.resolve(base + "-" + i);
        try (ZipFile zip = new ZipFile(backup.file.toFile())) {
            for (var entries = zip.entries(); entries.hasMoreElements(); ) {
                ZipEntry entry = entries.nextElement();
                int slash = entry.getName().indexOf('/');
                if (entry.isDirectory() || slash < 0) continue;
                Path file = target.resolve(entry.getName().substring(slash + 1)).normalize();
                if (!file.startsWith(target)) throw new IOException("bad path in zip: " + entry.getName());
                Files.createDirectories(file.getParent());
                try (var in = zip.getInputStream(entry)) {
                    Files.copy(in, file);
                }
                FileTime time = entry.getLastModifiedTime();
                if (time != null) Files.setLastModifiedTime(file, time);
            }
        } catch (IOException | RuntimeException e) {
            // Only what was just unpacked is in there.
            if (Files.exists(target)) remove(target);
            throw e;
        }
        return target;
    }

    private static void remove(Path folder) throws IOException {
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
