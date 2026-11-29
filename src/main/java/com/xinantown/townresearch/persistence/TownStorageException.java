package com.xinantown.townresearch.persistence;

/**
 * 研究数据读写被拒绝（文件不可读 / 版本不支持 / 写盘失败）。
 * <p>调用方不得据此上报成功，也不得自动重试付费动作。</p>
 * <p>选用 {@link RuntimeException} 而不是 {@code IllegalStateException}：本实现自身的
 * {@code YamlTownDataStore#readStorage} 会捕获 {@code IllegalArgumentException | IllegalStateException}
 * 并二次包装成 "Research file refused"，若继承 {@code IllegalStateException}，
 * 将来 {@code loadFromConfig} 内部抛出的本异常会被该 catch 吞掉原始消息。</p>
 * <p>面向玩家的文案归使用方（{@code TownDataManager.StorageException#playerMessage()}），
 * 持久化层不承担玩家可见文案。</p>
 */
public class TownStorageException extends RuntimeException {

    public TownStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
