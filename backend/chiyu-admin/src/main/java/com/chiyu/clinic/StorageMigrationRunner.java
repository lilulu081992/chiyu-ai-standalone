package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.RecordAttachment;
import com.chiyu.repository.RecordAttachmentMapper;
import com.chiyu.storage.LocalObjectStorage;
import com.chiyu.storage.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.List;

/**
 * 一次性把本机卷里的历史影像搬进 OSS。
 * <p>
 * 只在显式打开 {@code chiyu.storage.migrate-on-start=true} 时执行，跑完就该关掉：
 * 每条记录都要向 OSS 发一次 HEAD，全量跑一遍在几千张片子时要几十秒，不适合常驻。
 * <p>
 * 这里是启动线程、没有租户上下文，MyBatis 租户插件会跳过追加 tenant_id，
 * 因此可以一次遍历全部门店。
 */
@Component
@ConditionalOnProperty(name = "chiyu.storage.migrate-on-start", havingValue = "true")
public class StorageMigrationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StorageMigrationRunner.class);

    private final RecordAttachmentMapper mapper;
    private final ObjectStorage primary;
    private final LocalObjectStorage local;

    public StorageMigrationRunner(RecordAttachmentMapper mapper,
                                  ObjectStorage primary,
                                  LocalObjectStorage local) {
        this.mapper = mapper;
        this.primary = primary;
        this.local = local;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (primary == local) {
            log.warn("影像迁移：当前仍为本机存储（chiyu.storage.type=local），无需迁移");
            return;
        }
        List<RecordAttachment> all = mapper.selectList(new LambdaQueryWrapper<RecordAttachment>()
                .select(RecordAttachment::getId, RecordAttachment::getStorageKey, RecordAttachment::getContentType));

        int migrated = 0;
        int skipped = 0;
        int missing = 0;
        int failed = 0;
        for (RecordAttachment a : all) {
            String key = a.getStorageKey();
            if (key == null || key.isBlank()) {
                continue;
            }
            try {
                if (primary.exists(key)) {
                    skipped++;
                    continue;
                }
                try (InputStream in = local.openStream(key)) {
                    if (in == null) {
                        missing++;
                        log.warn("影像迁移：本机也找不到 {}（记录 {}）", key, a.getId());
                        continue;
                    }
                    primary.put(key, in.readAllBytes(), a.getContentType());
                    migrated++;
                }
            } catch (Exception e) {
                failed++;
                log.error("影像迁移失败 id={} key={}：{}", a.getId(), key, e.getMessage());
            }
        }
        log.info("影像迁移完成：共 {} 条，迁移 {}，已存在 {}，本机缺失 {}，失败 {}",
                all.size(), migrated, skipped, missing, failed);
        if (failed > 0) {
            log.warn("影像迁移有失败项，可保持开关再跑一次（已迁移的会自动跳过）");
        } else {
            log.warn("影像迁移已结束，请从 .env 移除 CHIYU_STORAGE_MIGRATE_ON_START 并重启，避免每次启动空跑");
        }
    }
}
