package com.xinantown.townresearch.persistence;

import com.xinantown.townresearch.model.TownResearch;

import java.util.Map;

/**
 * 城邦研究数据持久化端口：每城一档（当前为 data/&lt;城邦名小写&gt;.yml）。
 * <p>接口签名只出现领域类型；实现方负责文件路径、版本校验与异常包装。</p>
 *
 * <h2>换实现（如 SQLite）时怎么处理</h2>
 * <ul>
 *   <li>存主键天然是城邦名（{@code town_name}），{@code load/save/loadAll} 一一对应
 *       {@code findById / upsert / findAll}，形状良好。</li>
 *   <li>{@link #validateReadable} 是 YAML 特有的「文件可能被外部替换」语义，SQLite 无对应概念。
 *       换实现时应实现为空操作（或 {@code SELECT 1} 探测），<b>不要</b>伪造「文件不可读」；
 *       但必须保留「缓存命中时仍能发现库被外部破坏/降级」的等价能力（例如 schema 版本探测）。</li>
 * </ul>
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

    /**
     * 读取目录下全部城邦数据。
     * <p><b>契约例外（历史行为，未改）</b>：文件本身不可读时抛裸
     * {@link IllegalStateException}（见 {@code YamlTownDataStore#readConfig}），
     * 而不是 {@link TownStorageException}；单条记录内容非法时仍由
     * {@code readStorage} 包装成 {@link TownStorageException}。
     * 与 {@link #load}/{@link #save} 的例外不一致属已知遗留，换实现时可按
     * {@link TownStorageException} 统一（调用方目前两者都未捕获）。</p>
     */
    Map<String, TownResearch> loadAll(int defaultMaxLabs);

    /**
     * 校验某城邦的落盘文件当前仍可读（缓存命中时防止绕过被替换的坏文件）。
     *
     * @throws TownStorageException 文件存在但不可读/版本不支持
     */
    void validateReadable(String townName);
}
