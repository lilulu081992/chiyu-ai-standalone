package com.chiyu.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;

/**
 * 存储装配。
 * <p>
 * {@code chiyu.storage.type} 决定新文件写哪儿：local（默认，单机磁盘）
 * 或 oss（阿里云）。本机磁盘实现始终注册，因为从磁盘切到 OSS 之后，
 * 历史片子还躺在卷里，读取要能回退过去，不能让老病历「图片打不开」。
 */
@Configuration
public class StorageConfig {

    @Bean
    public LocalObjectStorage localObjectStorage(
            @Value("${chiyu.storage.root:./uploads}") String root) {
        return new LocalObjectStorage(root);
    }

    @Bean
    @Primary
    public ObjectStorage primaryObjectStorage(
            LocalObjectStorage local,
            @Value("${chiyu.storage.type:local}") String type,
            @Value("${chiyu.storage.oss.endpoint:}") String endpoint,
            @Value("${chiyu.storage.oss.bucket:}") String bucket,
            @Value("${chiyu.storage.oss.access-key-id:}") String accessKeyId,
            @Value("${chiyu.storage.oss.access-key-secret:}") String accessKeySecret,
            @Value("${chiyu.storage.oss.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${chiyu.storage.oss.request-timeout-ms:120000}") long requestTimeoutMs) {
        if ("oss".equalsIgnoreCase(type)) {
            return new AliyunOssStorage(endpoint, bucket, accessKeyId, accessKeySecret,
                    Duration.ofMillis(connectTimeoutMs), Duration.ofMillis(requestTimeoutMs));
        }
        return local;
    }
}
