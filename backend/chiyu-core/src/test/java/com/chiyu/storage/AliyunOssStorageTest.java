package com.chiyu.storage;

import com.chiyu.common.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OSS 接入里最容易错的是签名串格式：换行数量、空头是否占位、资源路径是否带桶名。
 * 这三点错了，表现都是 403 SignatureDoesNotMatch，且在本地完全看不出来，
 * 只有真连 OSS 才暴露。所以这里把拼装规则钉死。
 */
@DisplayName("阿里云 OSS 存储：签名串与路径拼装")
class AliyunOssStorageTest {

    private static final String DATE = "Wed, 09 Dec 2026 14:40:00 GMT";

    private AliyunOssStorage oss(String endpoint) {
        return new AliyunOssStorage(endpoint, "chiyu-medical", "AKID", "SECRET",
                Duration.ofSeconds(3), Duration.ofSeconds(30));
    }

    @Test
    @DisplayName("PUT 签名串：空 Content-MD5 必须占位，x-oss 头必须进规范化头")
    void stringToSignForPut() {
        String s = oss("oss-cn-hangzhou.aliyuncs.com")
                .stringToSign("PUT", "1001/9601/202612/abc.jpg", "image/jpeg", DATE);

        assertThat(s.split("\n", -1)).containsExactly(
                "PUT",
                "",
                "image/jpeg",
                DATE,
                "x-oss-object-acl:private",
                "/chiyu-medical/1001/9601/202612/abc.jpg");
    }

    @Test
    @DisplayName("GET 签名串：无 Content-Type 时该行留空")
    void stringToSignForGet() {
        String s = oss("oss-cn-hangzhou.aliyuncs.com")
                .stringToSign("GET", "1001/9601/202612/abc.jpg", null, DATE);

        assertThat(s.split("\n", -1)).containsExactly(
                "GET",
                "",
                "",
                DATE,
                "x-oss-object-acl:private",
                "/chiyu-medical/1001/9601/202612/abc.jpg");
    }

    @Test
    @DisplayName("资源路径出现在签名里的是桶名，不是 endpoint")
    void resourceUsesBucketNotEndpoint() {
        String s = oss("oss-cn-shanghai.aliyuncs.com")
                .stringToSign("HEAD", "a/b.png", null, DATE);

        assertThat(s).endsWith("/chiyu-medical/a/b.png");
        assertThat(s).doesNotContain("aliyuncs.com");
    }

    @Test
    @DisplayName("对象 URL：自动拼桶前缀，默认 https，内网 endpoint 原样保留")
    void objectUrl() {
        assertThat(oss("oss-cn-hangzhou.aliyuncs.com").objectUrl("a/b.png"))
                .isEqualTo("https://chiyu-medical.oss-cn-hangzhou.aliyuncs.com/a/b.png");

        // ECS 内网端点：不走公网、不计流出流量
        assertThat(oss("http://oss-cn-hangzhou-internal.aliyuncs.com").objectUrl("a/b.png"))
                .isEqualTo("http://chiyu-medical.oss-cn-hangzhou-internal.aliyuncs.com/a/b.png");

        // endpoint 已经写成桶域名时不能重复拼成 bucket.bucket.
        assertThat(oss("https://chiyu-medical.oss-cn-beijing.aliyuncs.com").objectUrl("a/b.png"))
                .isEqualTo("https://chiyu-medical.oss-cn-beijing.aliyuncs.com/a/b.png");
    }

    @Test
    @DisplayName("对象 URL：中文与空格按 RFC3986 编码，斜杠保留")
    void objectUrlEncodesNonAscii() {
        String url = oss("oss-cn-hangzhou.aliyuncs.com").objectUrl("1001/全景片 1.png");
        assertThat(url).endsWith("/1001/%E5%85%A8%E6%99%AF%E7%89%87%201.png");
        assertThat(url).doesNotContain(" ");
    }

    @Test
    @DisplayName("路径穿越与空 key 一律拒绝")
    void rejectsUnsafeKeys() {
        assertThat(AliyunOssStorage.normalizeKey("/1001/a.png")).isEqualTo("1001/a.png");
        assertThatThrownBy(() -> AliyunOssStorage.normalizeKey("../etc/passwd"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> AliyunOssStorage.normalizeKey(""))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("选了 OSS 但凭证没配齐：启动即失败，不能带病上线")
    void missingCredentialsFailFast() {
        assertThatThrownBy(() -> new AliyunOssStorage("", "b", "ak", "sk",
                Duration.ofSeconds(1), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("endpoint");
        assertThatThrownBy(() -> new AliyunOssStorage("oss-cn-hangzhou.aliyuncs.com", "b", "ak", "",
                Duration.ofSeconds(1), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalStateException.class);
    }
}
