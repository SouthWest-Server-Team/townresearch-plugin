package com.xinantown.townresearch.persistence;

import com.xinantown.townresearch.model.TownResearch;

import java.util.Map;

/**
 * 城邦研究数据持久化端口：每城一档（当前为 data/&lt;城邦名小写&gt;.yml）。
 * <p>接口签名只出现领域类型；实现方负责文件路径、版本校验与异常包装。</p>
 */
public interface TownDataStore {

    /**
     * 读取单个城邦数据。
     *
     * @param townName 城邦名（大小写由实现方规范化）
     * @param maxLabs  研究所数量上限（构造领域对象时使用）
     * @return 城邦数据；无落盘记录时返回 {@code null}
     * @throws TownStorageException 文件不可读、版本不支持或内容非法
     */
    TownResearch load(String townName, int maxLabs);

    /**
     * 覆盖写入单个城邦数据。
     *
     * @throws TownStorageException 写盘失败，或原文件不可读/版本不支持（此时不得覆盖原文件）
     */
    void save(String townName, TownResearch data);

    /** 读取目录下全部城邦数据。 */
    Map<String, TownResearch> loadAll(int defaultMaxLabs);

    /**
     * 校验某城邦的落盘文件当前仍可读（缓存命中时防止绕过被替换的坏文件）。
     *
     * @throws TownStorageException 文件存在但不可读/版本不支持
     */
    void validateReadable(String townName);
}
