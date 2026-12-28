package io.github.wkeremtech.worldkeeper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public final class Worldkeeper implements ClientModInitializer {
    public static final String ID = "worldkeeper";

    public static final class Settings {
        public boolean enabled = true;
        public int keep = 5;
        public int minutesBetween = 10;
        public int leaveFreeGigabytes = 2;
    }

    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId();
    public static Settings settings = new Settings();
    private static Backups backups;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Worldkeeper");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    /** The world folder being backed up right now, or null. */
    private static volatile String busy;
    /** The world folder that is being played right now, or null. */
    private static volatile String playing;

    @Override
    public void onInitializeClient() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve(ID).resolve("settings.json");
        settings = Store.load(file, Settings.class, Settings::new);
        Store.save(file, settings);
        backups = new Backups(FabricLoader.getInstance().getGameDir().resolve("backups").resolve(ID));

        // A world that is being played changes while it is read, so its backup stops; the next one will be good.
        ServerLifecycleEvents.SERVER_STARTING.register(server -> playing = folder(server).getFileName().toString());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            playing = null;
            if (settings.enabled && !server.isDedicatedServer()) {
                Path world = folder(server);
                String name = server.getWorldData().getLevelName();
                WORKER.execute(() -> backUp(world, name));
            }
        });
        // The game ends the program the hard way, so let a running backup finish first.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            WORKER.shutdown();
            try {
                WORKER.awaitTermination(10, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "Worldkeeper finish"));

        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof SelectWorldScreen) {
                Screens.getButtons(screen).add(Button.builder(Component.translatable("worldkeeper.button"),
                        b -> mc.setScreen(new BackupScreen(screen))).bounds(width - 84, 6, 78, 20).build());
            }
        });
    }

    private static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
    }

    public static Backups backups() {
        return backups;
    }

    public static boolean busy() {
        return busy != null;
    }

    private static void backUp(Path world, String name) {
        String folder = world.getFileName().toString();
        try {
            if (!Files.isDirectory(world) || folder.equals(playing)) return;
            LocalDateTime now = LocalDateTime.now();
            List<Backups.Backup> old = backups.list(folder);
            if (!old.isEmpty() && Duration.between(old.getFirst().when(), now).toMinutes() < settings.minutesBetween) return;
            busy = folder;
            Files.createDirectories(backups.root());
            long free = Files.getFileStore(backups.root()).getUsableSpace();
            if (free - Backups.size(world) < settings.leaveFreeGigabytes * 1_000_000_000L) {
                toast("worldkeeper.failed", Component.translatable("worldkeeper.space"));
                return;
            }
            Path file = backups.create(world, name, now, () -> folder.equals(playing));
            backups.prune(folder, settings.keep);
            toast("worldkeeper.done", Component.literal(name + " (" + megabytes(Files.size(file)) + ")"));
        } catch (Backups.Cancelled e) {
            System.out.println("[worldkeeper] " + name + " was opened again, backup stopped");
        } catch (IOException | RuntimeException e) {
            System.err.println("[worldkeeper] Backup of " + name + " failed: " + e);
            toast("worldkeeper.failed", Component.literal(name));
        } finally {
            busy = null;
        }
    }

    /** Unpacks a backup as a new world, then runs {@code after} on the game's own thread. */
    static void restore(Backups.Backup backup, String name, Runnable after) {
        Minecraft mc = Minecraft.getInstance();
        WORKER.execute(() -> {
            try {
                Path world = Backups.restore(backup, mc.getLevelSource().getBaseDir());
                try (var access = mc.getLevelSource().createAccess(world.getFileName().toString())) {
                    access.renameLevel(name);
                }
                toast("worldkeeper.restored", Component.literal(name));
            } catch (IOException | RuntimeException e) {
                System.err.println("[worldkeeper] Restoring " + backup.file() + " failed: " + e);
                toast("worldkeeper.restorefailed", Component.literal(backup.world()));
            }
            mc.execute(after);
        });
    }

    static String megabytes(long bytes) {
        return bytes < 10_000_000 ? "%.1f MB".formatted(bytes / 1e6) : bytes < 1_000_000_000 ? bytes / 1_000_000 + " MB" : "%.1f GB".formatted(bytes / 1e9);
    }

    private static void toast(String title, Component text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> SystemToast.addOrUpdate(mc.getToastManager(), TOAST, Component.translatable(title), text));
    }
}
