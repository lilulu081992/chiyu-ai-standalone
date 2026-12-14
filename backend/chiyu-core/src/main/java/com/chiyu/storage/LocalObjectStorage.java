package com.chiyu.storage;

import com.chiyu.common.BizException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 本机磁盘存储。容器内挂卷（/app/uploads），库里只存相对 key。
 * <p>
 * 目录按 门店/患者/年月 分层，避免单目录堆积几十万文件拖慢 inode 查找。
 */
public class LocalObjectStorage implements ObjectStorage {

    private final Path root;

    public LocalObjectStorage(String root) {
        this.root = Paths.get(root).toAbsolutePath().normalize();
    }

    @Override
    public String kind() {
        return "local";
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new BizException(500, "影像写入磁盘失败：" + e.getMessage());
        }
    }

    @Override
    public InputStream openStream(String key) {
        Path path = resolve(key);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return Files.newInputStream(path);
        } catch (IOException e) {
            throw new BizException(500, "影像读取失败：" + e.getMessage());
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new BizException(500, "影像删除失败：" + e.getMessage());
        }
    }

    @Override
    public boolean exists(String key) {
        return Files.exists(resolve(key));
    }

    /** 供存量迁移使用：把 key 还原成本机绝对路径。 */
    public Path pathOf(String key) {
        return resolve(key);
    }

    public Path root() {
        return root;
    }

    /** 存储根之外的路径一律拒绝（key 由服务端生成，这里是纵深防御）。 */
    private Path resolve(String key) {
        String k = key == null ? "" : key.replace('\\', '/');
        Path p = root.resolve(k).normalize();
        if (!p.startsWith(root)) {
            throw new BizException(400, "非法的影像路径");
        }
        return p;
    }
}
