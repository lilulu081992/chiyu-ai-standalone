package com.chiyu.assistant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.TenantLlmConfig;
import com.chiyu.repository.TenantLlmConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 门店自带大模型配置服务（BYOK，v25 → v26 多模型）。
 * <p>
 * 硬约束：
 * <ol>
 *   <li>tenantId 一律取 {@link TenantContext}，不接受任何入参；</li>
 *   <li>明文 Key 只在方法栈内存短暂存在，立即加密；数据库只存密文与掩码；</li>
 *   <li>对外接口只返回 {@link KeyStatus} / {@link ActiveConfig} 的非敏感字段，
 *       状态接口<b>永远不返回明文或密文</b>；</li>
 *   <li>一套门店配置供报表助理与 AI 电话共用，用量按场景区分。</li>
 * </ol>
 */
@Service
public class TenantLlmConfigService {

    private static final String DEEPSEEK = "DEEPSEEK";
    private static final String HUNYUAN = "HUNYUAN";
    private static final String CUSTOM = "CUSTOM";

    /** DeepSeek 形如 sk-xxx；其他网关放宽到 ≥12 位，只做基本校验、不回显输入 */
    private static final Pattern DEEPSEEK_KEY = Pattern.compile("^sk-[A-Za-z0-9_-]{16,127}$");
    private static final Pattern GENERIC_KEY = Pattern.compile("^[A-Za-z0-9._\\-]{12,255}$");
    private static final Pattern MODEL_NAME = Pattern.compile("^[A-Za-z0-9._\\-:]{1,100}$");
    /** 只接受绝对 http(s) URL，禁止空白、userinfo 与协议相对地址 */
    private static final Pattern BASE_URL = Pattern.compile(
            "^https?://[^\\s/@]+(?::\\d{1,5})?(?:/[^\\s]*)?$", Pattern.CASE_INSENSITIVE);

    private final TenantLlmConfigMapper mapper;
    private final LlmKeyCipher cipher;

    public TenantLlmConfigService(TenantLlmConfigMapper mapper, LlmKeyCipher cipher) {
        this.mapper = mapper;
        this.cipher = cipher;
    }

    /** 前端提交：API Key 留空表示保留原 Key，便于只改模型/地址 */
    public record ModelConfigCommand(String provider, String model, String baseUrl, String apiKey) {
    }

    /** 对外可见状态：只有掩码与非敏感配置，无任何明文/密文 */
    public record KeyStatus(boolean configured, boolean cipherReady, String provider,
                            String model, String baseUrl, String mask) {
    }

    /** 运行时配置：apiKey 为内存明文，调用方不得打印、不得写入响应或持久化 */
    public record ActiveConfig(String provider, String model, String baseUrl, String apiKey) {
    }

    public KeyStatus status() {
        TenantLlmConfig c = current();
        boolean configured = c != null && Integer.valueOf(1).equals(c.getStatus());
        return new KeyStatus(
                configured,
                cipher.enabled(),
                configured ? c.getProvider() : DEEPSEEK,
                configured ? defaultIfBlank(c.getModel(), defaultModel(DEEPSEEK)) : defaultModel(DEEPSEEK),
                configured ? defaultIfBlank(c.getBaseUrl(), defaultBaseUrl(DEEPSEEK)) : defaultBaseUrl(DEEPSEEK),
                configured ? c.getKeyMask() : "");
    }

    public boolean isConfigured(Long tenantId) {
        if (tenantId == null) {
            return false;
        }
        TenantLlmConfig c = mapper.selectOne(new LambdaQueryWrapper<TenantLlmConfig>()
                .eq(TenantLlmConfig::getTenantId, tenantId)
                .eq(TenantLlmConfig::getStatus, 1)
                .last("LIMIT 1"));
        return c != null;
    }

    /** 取当前租户的运行时配置，仅供大模型客户端内存中使用 */
    public ActiveConfig activeConfig() {
        TenantLlmConfig c = current();
        if (c == null || !Integer.valueOf(1).equals(c.getStatus())) {
            return null;
        }
        String plainKey = cipher.decrypt(c.getKeyCipher());
        if (plainKey == null || plainKey.isBlank()) {
            return null;
        }
        String provider = normalizeProvider(c.getProvider());
        return new ActiveConfig(
                provider,
                defaultIfBlank(c.getModel(), defaultModel(provider)),
                defaultIfBlank(c.getBaseUrl(), defaultBaseUrl(provider)),
                plainKey);
    }

    /** 保存或更新门店配置。明文只在入参停留，落库前立即加密 */
    @Transactional
    public void save(ModelConfigCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "请填写模型配置");
        }
        String provider = normalizeProvider(cmd.provider());
        String model = resolveModel(provider, cmd.model());
        String baseUrl = resolveBaseUrl(provider, cmd.baseUrl());
        String newKey = cmd.apiKey() == null ? "" : cmd.apiKey().trim();

        TenantLlmConfig existing = current();
        if (existing == null && newKey.isEmpty()) {
            throw new BizException(400, "首次配置必须填写 API Key");
        }
        if (!newKey.isEmpty()) {
            validateKey(provider, newKey);
        }

        Long tenantId = TenantContext.require();
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            TenantLlmConfig row = new TenantLlmConfig();
            row.setTenantId(tenantId);
            row.setProvider(provider);
            row.setModel(model);
            row.setBaseUrl(baseUrl);
            row.setKeyCipher(cipher.encrypt(newKey));
            row.setKeyMask(LlmKeyCipher.mask(newKey));
            row.setStatus(1);
            row.setCreatedBy(currentUserId());
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            mapper.insert(row);
        } else {
            existing.setProvider(provider);
            existing.setModel(model);
            existing.setBaseUrl(baseUrl);
            if (!newKey.isEmpty()) {
                // 只在用户真的填了新 Key 时才重加密，否则保留原密文与掩码
                existing.setKeyCipher(cipher.encrypt(newKey));
                existing.setKeyMask(LlmKeyCipher.mask(newKey));
            }
            existing.setStatus(1);
            existing.setUpdatedAt(now);
            mapper.updateById(existing);
        }
    }

    /** 软停用，保留密文以便审计追溯，但不再可用 */
    @Transactional
    public void remove() {
        TenantLlmConfig c = current();
        if (c == null) {
            return;
        }
        c.setStatus(0);
        c.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(c);
    }

    // ---------------------------------------------------------------- 校验

    private String normalizeProvider(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEEPSEEK; // 兼容 v25 老客户端只传 Key 的调用
        }
        String p = raw.trim().toUpperCase(Locale.ROOT);
        return switch (p) {
            case DEEPSEEK, HUNYUAN, CUSTOM -> p;
            default -> throw new BizException(400, "不支持的模型供应商，请选择 DeepSeek / 混元 / 自定义");
        };
    }

    private String resolveModel(String provider, String raw) {
        if (raw == null || raw.isBlank()) {
            return defaultModel(provider);
        }
        String m = raw.trim();
        if (!MODEL_NAME.matcher(m).matches()) {
            throw new BizException(400, "模型名格式不正确：只支持字母、数字、点、下划线、横线与冒号");
        }
        return m;
    }

    private String resolveBaseUrl(String provider, String raw) {
        if (raw == null || raw.isBlank()) {
            return defaultBaseUrl(provider);
        }
        String u = raw.trim();
        if (u.length() > 512 || !BASE_URL.matcher(u).matches()) {
            throw new BizException(400, "接口地址格式不正确：需为完整的 http:// 或 https:// 地址");
        }
        return u.replaceAll("/+$", "");
    }

    private void validateKey(String provider, String key) {
        boolean ok = DEEPSEEK.equals(provider) ? DEEPSEEK_KEY.matcher(key).matches()
                : GENERIC_KEY.matcher(key).matches();
        if (!ok) {
            // 只说规则，绝不回显输入值
            throw new BizException(400, DEEPSEEK.equals(provider)
                    ? "API Key 格式不正确：应为 sk- 开头、至少 16 位的字母数字组合"
                    : "API Key 格式不正确：至少 12 位字母数字，不要包含空格");
        }
    }

    private String defaultModel(String provider) {
        return switch (provider) {
            case HUNYUAN -> "hunyuan";
            case CUSTOM -> "custom-model";
            default -> "deepseek-chat";
        };
    }

    private String defaultBaseUrl(String provider) {
        return switch (provider) {
            case HUNYUAN -> "https://api.hunyuan.cloud.tencent.com/v1";
            case CUSTOM -> "https://api.deepseek.com";
            default -> "https://api.deepseek.com";
        };
    }

    private TenantLlmConfig current() {
        Long tenantId = TenantContext.require();
        return mapper.selectOne(new LambdaQueryWrapper<TenantLlmConfig>()
                .eq(TenantLlmConfig::getTenantId, tenantId)
                .last("LIMIT 1"));
    }

    private Long currentUserId() {
        var user = com.chiyu.auth.AuthContext.get();
        return user == null ? null : user.userId();
    }

    private static String defaultIfBlank(String v, String def) {
        return v == null || v.isBlank() ? def : v;
    }
}
