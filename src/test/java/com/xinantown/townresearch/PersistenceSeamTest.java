package com.xinantown.townresearch;

import com.xinantown.townresearch.model.ResearchLab;
import com.xinantown.townresearch.model.TownResearch;
import com.xinantown.townresearch.persistence.TownDataStore;
import com.xinantown.townresearch.persistence.TownStorageException;
import com.xinantown.townresearch.persistence.YamlTownDataStore;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 持久化接缝测试：证明 Manager 的公开行为与每城一档的落盘格式在抽取 Store 之后完全不变。
 * <p>与 {@link TownDataManager} 同包，以便使用包内可见的注入口（该注入口不对插件外暴露）。</p>
 */
class PersistenceSeamTest {

    @TempDir
    Path tempDir;

    /** 内存实现：注入后 Manager 不应再碰磁盘。 */
    private static final class InMemoryTownDataStore implements TownDataStore {
        private final Map<String, TownResearch> saved = new LinkedHashMap<>();
        private int saveCalls;

        @Override
        public TownResearch load(String townName, int maxLabs) {
            return saved.get(townName);
        }

        @Override
        public void save(String townName, TownResearch data) {
            saveCalls++;
            saved.put(townName, data);
        }

        @Override
        public Map<String, TownResearch> loadAll(int defaultMaxLabs) {
            return new LinkedHashMap<>(saved);
        }

        @Override
        public void validateReadable(String townName) {
            // 内存实现无外部文件可校验
        }
    }

    @Test
    void injectedStoreKeepsManagerBehaviourAndWritesNoFile() throws Exception {
        Path dataDir = tempDir.resolve("data");

        // 对照组：同样是 save/load 调用，走 YAML 实现时确实会在 data/ 下生成文件 —— 证明下面的
        // 文件计数不是「目录本来就不存在」的恒真断言。
        new TownDataManager(dataDir.toFile(), Logger.getLogger("test"))
                .save("Control", new TownResearch("Control", 5));
        assertEquals(1, countYml(dataDir), "对照组：YAML 实现应落盘 1 个文件");

        InMemoryTownDataStore store = new InMemoryTownDataStore();
        TownDataManager mgr = new TownDataManager(store);
        TownResearch tr = new TownResearch("Town", 5);
        tr.addLab(new ResearchLab("world", 1, 2));
        tr.addCompleted("sf:demo");

        mgr.save("Town", tr);

        assertEquals(1, store.saveCalls);
        assertTrue(mgr.load("Town", 5).isCompleted("sf:demo"));
        assertEquals(1, mgr.loadAll(5).size());
        assertNull(mgr.load("Ghost", 5));

        assertEquals(1, countYml(dataDir), "注入 InMemory 实现后不应新增落盘文件");
    }

    private static long countYml(Path dir) throws Exception {
        try (var files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().endsWith(".yml")).count();
        }
    }

    @Test
    void yamlStoreKeepsDocumentedKeyNamesAndValues() {
        File dir = tempDir.resolve("data").toFile();
        TownResearch tr = new TownResearch("SpawnTown", 5);
        tr.addLab(new ResearchLab("world", 100, 64));
        tr.addCompleted("sf:test_item");
        tr.addResearcher(UUID.fromString("11111111-2222-3333-4444-555555555555"));
        tr.addPendingRevoke(UUID.fromString("99999999-8888-7777-6666-555555555555"));
        tr.setPaidSpeedLevel(2);
        tr.resumeProject(new ResearchLab("world", 100, 64), "sf:active", 5678L, 60L);

        new YamlTownDataStore(dir, Logger.getLogger("test")).save("SpawnTown", tr);

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File(dir, "spawntown.yml"));
        assertEquals(1, cfg.getInt("storage_version"));
        assertEquals("SpawnTown", cfg.getString("town_name"));
        assertEquals("world", cfg.getMapList("labs").get(0).get("world"));
        assertEquals(100, cfg.getMapList("labs").get(0).get("x"));
        assertEquals(64, cfg.getMapList("labs").get(0).get("z"));
        assertEquals(List.of("sf:test_item"), cfg.getStringList("completed"));
        assertEquals(List.of("11111111-2222-3333-4444-555555555555"), cfg.getStringList("researchers"));
        assertEquals(List.of("99999999-8888-7777-6666-555555555555"), cfg.getStringList("pending_revokes"));
        assertEquals(2, cfg.getInt("paid_speed_level"));
        assertEquals("sf:active", cfg.getMapList("active_projects").get(0).get("key"));
        assertEquals(5678L, ((Number) cfg.getMapList("active_projects").get(0).get("started")).longValue());
        assertEquals(60L, ((Number) cfg.getMapList("active_projects").get(0).get("duration")).longValue());
        assertEquals(List.of(), cfg.getMapList("paused_projects"));
    }

    @Test
    void yamlStoreRefusesFutureVersionWithoutOverwriting() throws Exception {
        Path dir = tempDir.resolve("data");
        Files.createDirectories(dir);
        String future = "town_name: Town\nstorage_version: 99\n";
        Files.writeString(dir.resolve("town.yml"), future);

        TownDataStore store = new YamlTownDataStore(dir.toFile(), Logger.getLogger("test"));

        assertThrows(TownStorageException.class, () -> store.save("Town", new TownResearch("Town", 5)));
        assertEquals(future, Files.readString(dir.resolve("town.yml")));
    }

    @Test
    void managerTranslatesStoreFailureToItsOwnStorageException() throws Exception {
        Path dir = tempDir.resolve("data");
        Files.createDirectories(dir);
        // 先写一份合法档并读进缓存，随后由「外部」把它替换成未来版本。
        Files.writeString(dir.resolve("town.yml"), "town_name: Town\nstorage_version: 1\ncompleted:\n- sf:cached\n");
        TownDataManager mgr = new TownDataManager(dir.toFile(), Logger.getLogger("test"));
        assertTrue(mgr.load("Town", 5).isCompleted("sf:cached"), "前置：记录已进缓存");

        String replaced = "town_name: Town\nstorage_version: 99\n";
        Files.writeString(dir.resolve("town.yml"), replaced);

        var failure = assertThrows(TownDataManager.StorageException.class,
                () -> mgr.save("Town", new TownResearch("Town", 5)));

        // 1) 面向玩家的文案仍是本类自己的常量
        assertTrue(failure.playerMessage().contains("本次操作未确认完成"));
        // 2) 原文件未被覆盖：写前回读守卫拦下了这次 save
        assertEquals(replaced, Files.readString(dir.resolve("town.yml")), "版本不支持时不得覆盖原文件");
        // 3) cause 链：Manager 的 StorageException → Store 的 TownStorageException → 版本校验的 IllegalStateException
        assertInstanceOf(TownStorageException.class, failure.getCause(), "必须保留 Store 层异常");
        assertTrue(failure.getCause().getMessage().contains("Research file refused: town.yml"),
                "Store 层消息应带文件名，实际: " + failure.getCause().getMessage());
        assertInstanceOf(IllegalStateException.class, failure.getCause().getCause(),
                "不得吃掉版本校验的根因");
        // 4) 失败后缓存已清：删掉坏档后必须重新读盘（返回 null），而不是返回过期缓存
        Files.delete(dir.resolve("town.yml"));
        assertNull(mgr.load("Town", 5), "保存失败后缓存未清除，会返回过期数据");
    }

    @Test
    void storeInterfaceExposesNoYamlFileOrPathTypes() {
        assertTrue(TownDataStore.class.isInterface());
        for (Method m : TownDataStore.class.getDeclaredMethods()) {
            assertClean(m.getReturnType(), m.getName() + " 返回值");
            for (Class<?> p : m.getParameterTypes()) assertClean(p, m.getName() + " 参数");
            for (Type g : m.getGenericParameterTypes()) assertCleanGeneric(g, m.getName() + " 泛型参数");
            assertCleanGeneric(m.getGenericReturnType(), m.getName() + " 泛型返回值");
        }
    }

    /** 递归到叶子：泛型实参若是裸 {@code Class}（如 {@code List<File>}）也必须检查。 */
    private static void assertCleanGeneric(Type type, String where) {
        if (type instanceof Class<?> c) {
            assertClean(c, where);
            return;
        }
        if (type instanceof ParameterizedType pt) {
            assertCleanGeneric(pt.getRawType(), where);
            for (Type arg : pt.getActualTypeArguments()) assertCleanGeneric(arg, where);
            return;
        }
        if (type instanceof WildcardType wt) {
            for (Type bound : wt.getUpperBounds()) assertCleanGeneric(bound, where);
            for (Type bound : wt.getLowerBounds()) assertCleanGeneric(bound, where);
        }
    }

    private static void assertClean(Class<?> type, String where) {
        assertFalse(type.getName().startsWith("org.bukkit.configuration"),
                where + " 不得暴露 YAML 类型: " + type.getName());
        assertNotEquals(File.class, type, where + " 不得暴露 File");
        assertNotEquals(Path.class, type, where + " 不得暴露 Path");
    }
}
