package com.xinantown.townresearch;

import com.xinantown.townresearch.model.TownResearch;
import com.xinantown.townresearch.persistence.TownDataStore;
import com.xinantown.townresearch.persistence.TownStorageException;
import com.xinantown.townresearch.persistence.YamlTownDataStore;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * YAML persistence for town research data. One file per town under data/.
 * <p>落盘细节由 {@link TownDataStore} 承担；本类只保留缓存与异常转译。</p>
 */
public class TownDataManager {

    /** A refused read/write; callers must not report success or automatically retry payment. */
    public static final class StorageException extends IllegalStateException {
        private StorageException(String message, Throwable cause) { super(message, cause); }

        public String playerMessage() {
            return "§c研究数据读取或保存失败，本次操作未确认完成。请联系管理员核对，勿重复付费操作。";
        }
    }

    private final TownDataStore store;
    private final Map<String, TownResearch> cache = new LinkedHashMap<>();

    public TownDataManager(File dataFolder, java.util.logging.Logger logger) {
        this(new YamlTownDataStore(dataFolder, logger));
    }

    /** 注入口：直接指定持久化实现（测试注入 InMemory，生产由上面的构造器装配 YAML 实现）。包内可见，不对外暴露装配缝隙。 */
    TownDataManager(TownDataStore store) {
        this.store = store;
    }

    /** Load with caching — subsequent calls within same tick return cached instance. */
    public TownResearch load(String townName, int maxLabs) {
        String key = townName.toLowerCase();
        TownResearch cached = cache.get(key);
        if (cached != null) {
            // A cached object must not bypass a file replaced with an unreadable/future version.
            translateVoid(() -> store.validateReadable(townName));
            return cached;
        }

        TownResearch tr = translate(() -> store.load(townName, maxLabs));
        if (tr != null) cache.put(key, tr);
        return tr;
    }

    public void save(String townName, TownResearch tr) {
        try {
            translateVoid(() -> store.save(townName, tr));
        } catch (StorageException e) {
            cache.remove(townName.toLowerCase());
            throw e;
        }
        cache.put(townName.toLowerCase(), tr);
    }

    public Map<String, TownResearch> loadAll(int defaultMaxLabs) {
        return translate(() -> store.loadAll(defaultMaxLabs));
    }

    /** 把 Store 层的存储异常转译为本类对外暴露的 {@link StorageException}。 */
    private <T> T translate(Supplier<T> action) {
        try {
            return action.get();
        } catch (TownStorageException e) {
            throw new StorageException(e.getMessage(), e);
        }
    }

    private void translateVoid(Runnable action) {
        try {
            action.run();
        } catch (TownStorageException e) {
            throw new StorageException(e.getMessage(), e);
        }
    }
}
