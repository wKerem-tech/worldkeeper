package io.github.wkeremtech.worldkeeper.test;

import io.github.wkeremtech.worldkeeper.BackupScreen;
import io.github.wkeremtech.worldkeeper.Worldkeeper;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

public final class PlayTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        // The test machine has no graphics card: draw little until the world is there, or nothing is left to make it.
        context.runOnClient(mc -> {
            mc.options.menuBackgroundBlurriness().set(0);
            mc.options.framerateLimit().set(10);
            mc.options.renderDistance().set(5);
            mc.options.simulationDistance().set(5);
        });
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.runOnClient(mc -> {
                mc.options.menuBackgroundBlurriness().set(5);
                mc.options.framerateLimit().set(60);
            });
            world.getClientWorld().waitForChunksRender();
            world.getServer().runCommand("setblock ~ ~3 ~ diamond_block");
        }
        context.waitFor(mc -> !Worldkeeper.busy() && !Worldkeeper.backups().list().isEmpty(), 1200);
        check(Worldkeeper.backups().list().size() == 1, "leaving the world makes one backup");

        context.setScreen(() -> new SelectWorldScreen(new TitleScreen()));
        context.waitTicks(40);
        context.takeScreenshot("world-list");
        context.clickScreenButton("worldkeeper.button");
        context.waitForScreen(BackupScreen.class);
        context.waitTicks(5);
        context.takeScreenshot("backups");
        context.getInput().setCursorPos(context.computeOnClient(mc -> mc.getWindow().getScreenWidth() / 2.0), 125);
        context.getInput().pressMouse(0);
        context.waitForScreen(ConfirmScreen.class);
        context.waitTicks(5);
        context.takeScreenshot("confirm");
        context.clickScreenButton("gui.yes");
        context.waitForScreen(SelectWorldScreen.class);
        context.waitTicks(40);
        context.takeScreenshot("restored");
        int worlds = context.computeOnClient(mc -> {
            int count = 0;
            for (var ignored : mc.getLevelSource().findLevelCandidates()) count++;
            return count;
        });
        check(worlds == 2, "the backup comes back as a second world");
        context.setScreen(TitleScreen::new);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("Failed: " + what);
        System.out.println("PLAYTEST ok: " + what);
    }
}
