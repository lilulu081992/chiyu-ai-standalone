package com.chiyu.api;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.BizException;
import com.chiyu.common.R;
import com.chiyu.domain.UiPref;
import com.chiyu.repository.UiPrefMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 账号级界面偏好（v50）：教程进度、常用收藏、最近访问、导航折叠、主题/密度。
 * 无独立权限点（登录账号只能读写自己的），换设备同步。
 */
@Tag(name = "界面偏好")
@TenantOptional
@RestController
@RequestMapping("/api/v1/ui-prefs")
public class UiPrefController {

    private static final int MAX_BYTES = 65536;

    private final UiPrefMapper mapper;
    private final ObjectMapper json;

    public UiPrefController(UiPrefMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    @Operation(summary = "读取当前账号界面偏好")
    @GetMapping
    public R<Map<String, Object>> get() {
        Long userId = AuthContext.require().userId();
        UiPref row = mapper.selectById(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("prefs", read(row == null ? null : row.getPrefsJson()));
        result.put("updatedAt", row == null ? null : row.getUpdatedAt());
        return R.ok(result);
    }

    @Operation(summary = "保存当前账号界面偏好", description = "整包覆盖式保存，大小上限 64KB")
    @PutMapping
    public R<Map<String, Object>> save(@RequestBody Map<String, Object> prefs) {
        Long userId = AuthContext.require().userId();
        Map<String, Object> safe = prefs == null ? Map.of() : prefs;
        String text;
        try {
            text = json.writeValueAsString(safe);
        } catch (Exception e) {
            throw new BizException(400, "偏好内容无法序列化");
        }
        if (text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BizException(400, "界面偏好内容过大（上限 64KB）");
        }
        LocalDateTime now = LocalDateTime.now();
        if (mapper.selectById(userId) == null) {
            mapper.insert(new UiPref(userId, text, now));
        } else {
            UiPref row = new UiPref();
            row.setUserId(userId);
            row.setPrefsJson(text);
            row.setUpdatedAt(now);
            mapper.updateById(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("saved", true);
        result.put("updatedAt", now.withNano(0));
        return R.ok(result);
    }

    private Map<String, Object> read(String text) {
        if (text == null || text.isBlank()) {
            return Map.of();
        }
        try {
            return json.readValue(text, new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return Map.of();
        }
    }
}
