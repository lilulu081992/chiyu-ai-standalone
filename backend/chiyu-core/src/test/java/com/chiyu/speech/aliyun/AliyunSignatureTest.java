package com.chiyu.speech.aliyun;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 阿里云 POP 签名的编码与拼接规则验证。
 * <p>
 * 这里不验真实 token（需要 AccessKey，且会产生网络请求），只守两件最容易写错的事：
 * 编码必须符合 RFC3986（空格不能是 +，星号必须转义），参数必须按字典序拼接。
 * 这两点错了，线上表现是"签名不匹配"，但本地看不出任何异常。
 */
class AliyunSignatureTest {

    @Test
    @DisplayName("RFC3986 编码：空格转 %20、星号转 %2A、波浪线保留")
    void percentEncodingFollowsRfc3986() {
        assertThat(AliyunTokenService.percentEncode("a b")).isEqualTo("a%20b");
        assertThat(AliyunTokenService.percentEncode("a*b")).isEqualTo("a%2Ab");
        assertThat(AliyunTokenService.percentEncode("~")).isEqualTo("~");
        assertThat(AliyunTokenService.percentEncode("你好")).isEqualTo("%E4%BD%A0%E5%A5%BD");
        assertThat(AliyunTokenService.percentEncode(null)).isEmpty();
    }

    @Test
    @DisplayName("规范化查询串按 key 字典序拼接，与插入顺序无关")
    void canonicalQueryIsSorted() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("Version", "2019-02-28");
        params.put("Action", "CreateToken");
        params.put("RegionId", "cn-shanghai");

        assertThat(AliyunTokenService.canonicalQuery(params))
                .isEqualTo("Action=CreateToken&RegionId=cn-shanghai&Version=2019-02-28");
    }

    @Test
    @DisplayName("签名结果稳定：同样的参数与密钥得到同样的 Base64")
    void signatureIsDeterministic() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("Action", "CreateToken");
        params.put("AccessKeyId", "test-key");
        params.put("Version", "2019-02-28");

        String first = AliyunTokenService.sign("POST", params, "test-secret");
        String second = AliyunTokenService.sign("POST", params, "test-secret");

        assertThat(first).isEqualTo(second).isNotBlank();
        // HMAC-SHA1 为 20 字节，Base64 固定 28 个字符
        assertThat(first).hasSize(28);
    }
}
