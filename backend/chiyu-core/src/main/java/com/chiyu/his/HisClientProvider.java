package com.chiyu.his;

import com.chiyu.common.BizException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * HIS 实现路由。按 his_type 选择具体适配器。
 * <p>
 * 新增一家 HIS：写一个 {@link HisClient} 实现并标注为 Spring Bean，此处自动可见。
 */
@Component
public class HisClientProvider {

    private final Map<String, HisClient> clients;

    public HisClientProvider(List<HisClient> clientList) {
        this.clients = clientList.stream()
                .collect(Collectors.toMap(c -> c.type().toUpperCase(), Function.identity()));
    }

    public HisClient get(String hisType) {
        String key = (hisType == null || hisType.isBlank()) ? "MOCK" : hisType.toUpperCase();
        HisClient client = clients.get(key);
        if (client == null) {
            throw new BizException("未支持的 HIS 类型: " + hisType);
        }
        return client;
    }

    public HisClient defaultClient() {
        return get("MOCK");
    }
}
