package com.xinantown.townresearch;

import com.palmergames.bukkit.towny.Towny;
import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.economy.BankAccount;
import com.xinantown.townresearch.model.ResearchLab;
import com.xinantown.townresearch.model.TownResearch;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.*;

class ResearchStorageFeedbackTest {
    @TempDir Path directory;

    @BeforeAll
    static void initializeTownTypeWithoutARealServer() throws Exception {
        try (var settings = mockStatic(TownySettings.class); var towny = mockStatic(Towny.class)) {
            // Account looks up optional CraftBukkit constructors and logs when no server is present.
            var plugin = mock(Towny.class);
            when(plugin.getLogger()).thenReturn(mock(Logger.class));
            towny.when(Towny::getPlugin).thenReturn(plugin);
            settings.when(TownySettings::getTownAccountPrefix).thenReturn("town-");
            Class.forName(Town.class.getName());
            Class.forName(BankAccount.class.getName());
        }
    }

    @Test
    void commandReportsBadStorageAndPreservesTheFile() throws Exception {
        var manager = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
        var plugin = mock(TownResearchPlugin.class);
        when(plugin.getDataManager()).thenReturn(manager);
        var settings = mock(ResearchSettings.class);
        when(settings.getMaxLabs()).thenReturn(5);
        var command = new ResearchCommand(plugin, new ResearchGuiListener(manager, 5),
                mock(SlimefunBridge.class), settings);
        var player = mock(Player.class);
        var town = mock(Town.class);
        when(town.getName()).thenReturn("Town");
        var api = mock(TownyAPI.class);
        when(api.getTown(player)).thenReturn(town);

        try (var towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            for (String content : List.of("town_name: Town\nstorage_version: 99\n",
                    "town_name: [broken\n", "town_name: Town\npaused_projects: broken\n")) {
                Files.writeString(directory.resolve("town.yml"), content);
                clearInvocations(player);
                assertTrue(command.onCommand(player, null, "research", new String[]{"list"}));
                verify(player).sendMessage(contains("请联系管理员核对"));
                verify(player, never()).sendMessage(startsWith("§a"));
                assertEquals(content, Files.readString(directory.resolve("town.yml")));
            }
        }
    }

    @Test
    void cachedFileChangedToFutureVersionRejectsStartBeforeBankAccess() throws Exception {
        var manager = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
        var research = new TownResearch("Town", 5);
        research.addLab(new ResearchLab("world", 1, 2));
        manager.save("Town", research);
        String future = "town_name: Town\nstorage_version: 99\n";
        Files.writeString(directory.resolve("town.yml"), future);
        var town = mock(Town.class);
        when(town.getName()).thenReturn("Town");
        var settings = mock(ResearchSettings.class);
        when(settings.getMaxLabs()).thenReturn(5);
        var slimefun = mock(SlimefunBridge.class);

        String result = new ResearchService(manager, slimefun, settings)
                .startResearch(town, mock(Player.class), "sf:test");

        assertNotNull(result);
        assertTrue(result.contains("勿重复付费操作"));
        verify(town, never()).getAccount();
        verifyNoInteractions(slimefun);
        assertTrue(research.getActiveProjects().isEmpty());
        assertEquals(future, Files.readString(directory.resolve("town.yml")));
    }

    @ParameterizedTest
    @CsvSource({"start,false", "start,true", "buyspeed,false", "buyspeed,true"})
    void localResearchFollowsBankReceipt(String action, boolean confirmed) throws Exception {
        var manager = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
        var lab = new ResearchLab("world", 1, 2);
        var initial = new TownResearch("Town", 5);
        initial.addLab(lab);
        manager.save("Town", initial);
        var file = directory.resolve("town.yml");
        byte[] before = Files.readAllBytes(file);

        var player = mock(Player.class);
        var mayor = mock(Resident.class);
        var id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(mayor.getUUID()).thenReturn(id);
        var town = mock(Town.class);
        when(town.getName()).thenReturn("Town");
        when(town.hasMayor()).thenReturn(true);
        when(town.getMayor()).thenReturn(mayor);
        var bank = mock(BankAccount.class);
        when(town.getAccount()).thenReturn(bank);
        when(bank.getHoldingBalance()).thenReturn(1000.0);
        boolean start = action.equals("start");
        double cost = start ? 100.0 : 200.0;
        String reason = start ? "研究项目: sf:test" : "研究加速 Lv.1";
        when(bank.withdraw(cost, reason)).thenReturn(confirmed);

        var settings = mock(ResearchSettings.class);
        when(settings.getMaxLabs()).thenReturn(5);
        when(settings.getBaseCost()).thenReturn(100.0);
        when(settings.getBaseMinutes()).thenReturn(60L);
        when(settings.getPaidSpeedMaxLevel()).thenReturn(2);
        when(settings.getPaidSpeedLevelCost(1)).thenReturn(200.0);
        var plugin = mock(TownResearchPlugin.class);
        when(plugin.getDataManager()).thenReturn(manager);
        var sf = mock(SlimefunBridge.class);
        when(sf.exists("sf:test")).thenReturn(true);
        var command = new ResearchCommand(plugin, new ResearchGuiListener(manager, 5), sf, settings);
        var api = mock(TownyAPI.class);
        when(api.getTown(player)).thenReturn(town);
        try (var towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            assertTrue(command.onCommand(player, null, "research",
                    start ? new String[]{"start", "sf:test"} : new String[]{"buyspeed"}));
        }

        verify(bank).getHoldingBalance();
        verify(bank).withdraw(cost, reason);
        verifyNoMoreInteractions(bank);
        if (confirmed) {
            verify(player).sendMessage(contains(start ? "已启动" : "已升级"));
        } else {
            verify(player).sendMessage(contains("未确认扣款"));
            verify(player, never()).sendMessage(startsWith("§a"));
            assertArrayEquals(before, Files.readAllBytes(file));
        }
        var reopened = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
        for (var state : List.of(manager.load("Town", 5), reopened.load("Town", 5))) {
            assertEquals(confirmed && start, state.isResearching("sf:test"));
            assertEquals(confirmed && !start ? 1 : 0, state.getPaidSpeedLevel());
        }
    }

    @ParameterizedTest
    @CsvSource({"unset", "pause"})
    void resumeAfterReloadRespectsLabRegistration(String action) throws Exception {
        var lab = new ResearchLab("world", 1, 2);
        var initial = new TownResearch("Town", 5);
        initial.addLab(lab);
        initial.startProject(lab, "sf:test", 60);
        var manager = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
        manager.save("Town", initial);

        var player = mock(Player.class);
        var mayor = mock(Resident.class);
        var id = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(id);
        when(mayor.getUUID()).thenReturn(id);
        var town = mock(Town.class);
        when(town.hasMayor()).thenReturn(true);
        when(town.getMayor()).thenReturn(mayor);
        when(town.getName()).thenReturn("Town");
        var block = mock(TownBlock.class, RETURNS_DEEP_STUBS);
        when(block.hasTown()).thenReturn(true);
        when(block.getTownOrNull()).thenReturn(town);
        when(block.getWorld().getName()).thenReturn(lab.worldName());
        when(block.getX()).thenReturn(lab.townBlockX());
        when(block.getZ()).thenReturn(lab.townBlockZ());
        var api = mock(TownyAPI.class);
        when(api.getTown(player)).thenReturn(town);
        when(api.getTownBlock(player.getLocation())).thenReturn(block);
        var plugin = mock(TownResearchPlugin.class);
        when(plugin.getDataManager()).thenReturn(manager);
        var settings = mock(ResearchSettings.class);
        when(settings.getMaxLabs()).thenReturn(5);
        var command = new ResearchCommand(plugin, new ResearchGuiListener(manager, 5),
                mock(SlimefunBridge.class), settings);

        try (var towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            assertTrue(command.onCommand(player, null, "research", new String[]{action}));
            var file = directory.resolve("town.yml");
            byte[] before = Files.readAllBytes(file);
            var reopened = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
            when(plugin.getDataManager()).thenReturn(reopened);
            clearInvocations(player);
            assertTrue(command.onCommand(player, null, "research", new String[]{"resume"}));

            if (action.equals("unset")) {
                verify(player).sendMessage(contains("/town research set"));
                verify(player, never()).sendMessage(startsWith("§a"));
                assertArrayEquals(before, Files.readAllBytes(file));
                assertTrue(reopened.load("Town", 5).isPaused(lab));
                assertTrue(command.onCommand(player, null, "research", new String[]{"set"}));
            } else {
                verify(player).sendMessage(contains("已恢复"));
            }
        }
        verify(town, never()).getAccount();
        var saved = new TownDataManager(directory.toFile(), Logger.getLogger("test")).load("Town", 5);
        assertFalse(saved.isPaused(lab));
        assertEquals("sf:test", saved.getActiveProjects().get(lab).sfKey());
    }

    @Test
    void ioFailureIsReportedInsteadOfCachingFalseSuccess() throws Exception {
        Path blockedParent = directory.resolve("not-a-directory");
        Files.writeString(blockedParent, "preserve");
        var manager = new TownDataManager(blockedParent.toFile(), Logger.getLogger("test"));

        var failure = assertThrows(TownDataManager.StorageException.class,
                () -> manager.save("Town", new TownResearch("Town", 5)));

        assertTrue(failure.playerMessage().contains("本次操作未确认完成"));
        assertNull(manager.load("Town", 5));
        assertEquals("preserve", Files.readString(blockedParent));
    }

    @Test
    void refusedStorageDoesNotGrantOrRevokeResearcherPermissions() throws Exception {
        var manager = new TownDataManager(directory.toFile(), Logger.getLogger("test"));
        var original = UUID.randomUUID();
        var added = UUID.randomUUID();
        var research = new TownResearch("Town", 5);
        research.addResearcher(original);
        manager.save("Town", research);
        var gui = new ResearchGuiListener(manager, 5);
        gui.loadResearchers("Town");
        String future = "town_name: Town\nstorage_version: 99\n";
        Files.writeString(directory.resolve("town.yml"), future);

        assertThrows(TownDataManager.StorageException.class, () -> gui.addResearcher("Town", added));
        assertThrows(TownDataManager.StorageException.class, () -> gui.removeResearcher("Town", original));

        var api = mock(TownyAPI.class);
        var player = mock(Player.class);
        try (var towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            when(player.getUniqueId()).thenReturn(original);
            assertTrue(gui.isResearcher("Town", player));
            when(player.getUniqueId()).thenReturn(added);
            assertFalse(gui.isResearcher("Town", player));
        }
        assertEquals(future, Files.readString(directory.resolve("town.yml")));
    }
}
