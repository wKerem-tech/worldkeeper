package io.github.wkeremtech.worldkeeper;

import java.io.IOException;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class BackupScreen extends ListScreen {
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private List<Backups.Backup> found = List.of();
    private boolean wasBusy;

    public BackupScreen(Screen parent) {
        super(Component.translatable("worldkeeper.title"), parent, true);
    }

    @Override
    protected void init() {
        found = Worldkeeper.backups().list();
        super.init();
    }

    @Override
    public void tick() {
        boolean busy = Worldkeeper.busy();
        if (wasBusy && !busy) {
            found = Worldkeeper.backups().list();
            refresh();
        }
        wasBusy = busy;
    }

    @Override
    protected Component emptyText() {
        return Component.translatable(Worldkeeper.busy() ? "worldkeeper.working" : "worldkeeper.empty");
    }

    @Override
    protected List<Row> rows(String query) {
        List<Row> rows = new ArrayList<>();
        for (Backups.Backup backup : found) {
            if (!(backup.world() + " " + backup.folder()).toLowerCase(Locale.ROOT).contains(query)) continue;
            Component detail = Component.literal(SHOWN.format(backup.when()) + "  ·  " + Worldkeeper.megabytes(backup.size()));
            rows.add(new Row(new ItemStack(Items.CHEST), Component.literal(backup.world()), detail,
                    () -> askRestore(backup), () -> askDelete(backup, detail)));
        }
        return rows;
    }

    private void askRestore(Backups.Backup backup) {
        String name = backup.world() + " (" + SHORT.format(backup.when()) + ")";
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) {
                Worldkeeper.restore(backup, name, () -> {
                    // A fresh world list, so the restored world is in it.
                    if (minecraft.screen == this) minecraft.setScreen(new SelectWorldScreen(new TitleScreen()));
                });
            }
        }, Component.translatable("worldkeeper.restore"), Component.translatable("worldkeeper.restore.text", name)));
    }

    private void askDelete(Backups.Backup backup, Component detail) {
        minecraft.setScreen(new ConfirmScreen(yes -> {
            if (yes) {
                try {
                    Files.deleteIfExists(backup.file());
                } catch (IOException e) {
                    System.err.println("[worldkeeper] Could not delete " + backup.file() + ": " + e);
                }
            }
            minecraft.setScreen(this);
        }, Component.translatable("worldkeeper.delete"), Component.literal(backup.world() + "  ·  ").append(detail)));
    }

    @Override
    protected List<Button> footer() {
        return List.of(Button.builder(Component.translatable("worldkeeper.folder"), b -> {
            try {
                Files.createDirectories(Worldkeeper.backups().root());
                Util.getPlatform().openPath(Worldkeeper.backups().root());
            } catch (IOException e) {
                System.err.println("[worldkeeper] Could not open the folder: " + e);
            }
        }).build());
    }
}
