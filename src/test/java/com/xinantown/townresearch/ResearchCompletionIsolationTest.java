package com.xinantown.townresearch;

import com.palmergames.bukkit.towny.TownyAPI;
import com.xinantown.townresearch.model.ResearchLab;
import com.xinantown.townresearch.model.TownResearch;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResearchCompletionIsolationTest {
    @TempDir Path directory;

    @ParameterizedTest(name = "refuse Alpha={0}, Alpha first={1}")
    @CsvSource({"false,true", "true,true", "true,false"})
    void aRefusedCompletionSaveOnlyAffectsItsTown(boolean refuseAlpha, boolean alphaFirst) throws Exception {
        var log = mock(Logger.class);
        var store = new TownDataManager(directory.toFile(), log);
        for (String name : List.of("Alpha", "Beta")) {
            var town = new TownResearch(name, 2);
            var lab = new ResearchLab("world", 1, 2);
            town.addLab(lab);
            town.resumeProject(lab, "sf:" + name, 0L, 1L); // already due
            store.save(name, town);
        }

        String futureVersion = "town_name: Alpha\nstorage_version: 99\n";
        var alphaFile = directory.resolve("alpha.yml");
        var pollingStore = spy(store);
        doAnswer(call -> {
            var scanned = store.loadAll(2);
            if (refuseAlpha) Files.writeString(alphaFile, futureVersion); // changed only after the real scan
            var ordered = new LinkedHashMap<String, TownResearch>();
            for (String name : alphaFirst ? List.of("Alpha", "Beta") : List.of("Beta", "Alpha"))
                ordered.put(name, scanned.get(name));
            return ordered;
        }).when(pollingStore).loadAll(2);

        var plugin = mock(TownResearchPlugin.class);
        when(plugin.getDataManager()).thenReturn(pollingStore);
        when(plugin.getLogger()).thenReturn(log);
        var bridge = mock(SlimefunBridge.class);
        when(bridge.isAvailable()).thenReturn(true);
        var settings = mock(ResearchSettings.class);
        when(settings.getMaxLabs()).thenReturn(2);
        when(settings.getResearchMultiplier(anyString())).thenReturn(1.0);
        when(settings.calcLabSpeedMultiplier(anyInt())).thenReturn(1.0);
        when(settings.getPaidSpeedLevelMultiplier(anyInt())).thenReturn(1.0);

        var lifecycle = new ResearchLifecycleManager(plugin, bridge, settings);
        var api = mock(TownyAPI.class);
        try (var towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            var disk = new TownDataManager(directory.toFile(), log);
            assertDoesNotThrow(lifecycle::checkCompletions, "one town must not abort the poll");
            assertTrue(disk.load("Beta", 2).isCompleted("sf:Beta"), "healthy town was not saved");
            verify(api).getTown("Beta");
            verify(log).info("Town Beta completed research: sf:Beta");
            verify(pollingStore).save(eq("Alpha"), any());
            verify(api, times(refuseAlpha ? 0 : 1)).getTown("Alpha");
            verify(log, times(refuseAlpha ? 0 : 1)).info("Town Alpha completed research: sf:Alpha");
            if (refuseAlpha) {
                assertEquals(futureVersion, Files.readString(alphaFile));
                assertThrows(TownDataManager.StorageException.class, () -> disk.load("Alpha", 2));
            } else {
                assertTrue(disk.load("Alpha", 2).isCompleted("sf:Alpha"));
            }
        }
    }
}
