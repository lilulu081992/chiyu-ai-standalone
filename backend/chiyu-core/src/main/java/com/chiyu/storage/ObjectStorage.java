package com.chiyu.storage;

import java.io.InputStream;

/**
 * 对象存储抽象。病历影像既可以落本机磁盘（小诊所单机部署），
 * 也可以落阿里云 OSS（多实例、免运维、不怕容器重建丢文件）。
 * <p>
 * 约定：key 一律由服务端生成，形如 {@code 1001/9601/202612/<uuid>.png}，
 * 不含前导斜杠、不含 {@code ..}。实现方不得信任外部传入的 key 形态。
 */
public interface ObjectStorage {

    /** 存储类型标识，用于日志与新文件写入位置判定：local / oss。 */
    String kind();

    /**
     * 写入对象。已存在则覆盖。实现方在失败时应抛出运行时异常，
     * 由调用方决定是否回滚数据库记录。
     */
    void put(String key, byte[] bytes, String contentType);

    /**
     * 打开读取流。对象不存在返回 {@code null}（便于上层回退到另一种存储），
     * 其余故障照常抛异常。调用方负责关闭。
     */
    InputStream openStream(String key);

    /** 删除对象。不存在视为成功。 */
    void delete(String key);

    /** 对象是否存在。仅用于运维排查，业务判断请以数据库记录为准。 */
    boolean exists(String key);
}
