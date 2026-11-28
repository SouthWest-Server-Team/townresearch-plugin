package com.xinantown.townresearch.persistence;

/**
 * 研究数据读写被拒绝（文件不可读 / 版本不支持 / 写盘失败）。
 * <p>调用方不得据此上报成功，也不得自动重试付费动作。</p>
 */
public class TownStorageException extends IllegalStateException {

    public TownStorageException(String message, Throwable cause) {
        super(message, cause);
    }

    /** 面向玩家的提示文案（与抽取前完全一致）。 */
    public String playerMessage() {
        return "§c研究数据读取或保存失败，本次操作未确认完成。请联系管理员核对，勿重复付费操作。";
    }
}
