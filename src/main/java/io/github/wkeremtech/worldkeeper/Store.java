package io.github.wkeremtech.worldkeeper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

/** Reads and writes one JSON file. A file that cannot be read is set aside, never overwritten. */
public final class Store {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private Store() {
    }

    public static <T> T load(Path file, Type type, Supplier<T> fallback) {
        if (!Files.exists(file)) return fallback.get();
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            T value = GSON.fromJson(in, type);
            if (value != null) return value;
        } catch (IOException | RuntimeException e) {
            System.err.println("[worldkeeper] Could not read " + file + ": " + e);
        }
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[worldkeeper] Could not set the unreadable file aside: " + e);
        }
        return fallback.get();
    }

    /** Writes to a temporary file first, so a crash half way cannot damage the old one. */
    public static boolean save(Path file, Object value) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(value, out);
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            System.err.println("[worldkeeper] Could not save " + file + ": " + e);
            return false;
        }
    }
}
