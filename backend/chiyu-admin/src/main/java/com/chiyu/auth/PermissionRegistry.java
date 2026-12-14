package com.chiyu.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.SysRolePermission;
import com.chiyu.repository.SysRolePermissionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 角色 → 权限点缓存。
 * <p>
 * 角色和授权是低频变更的配置数据，每次请求查库没必要。这里首次使用时加载，
 * 之后常驻内存，提供 {@link #reload()} 供运营在后台调整授权后手动刷新。
 * <p>
 * 延迟加载（而不是 {@code @PostConstruct}）是有意的：Spring Boot 的 SQL 初始化
 * 与 Bean 初始化的先后顺序不建议依赖，懒加载能彻底避开这个时序问题。
 */
@Component
public class PermissionRegistry {

    private static final Logger log = LoggerFactory.getLogger(PermissionRegistry.class);

    private final SysRolePermissionMapper rolePermissionMapper;

    private volatile Map<String, Set<String>> cache = Collections.emptyMap();

    public PermissionRegistry(SysRolePermissionMapper rolePermissionMapper) {
        this.rolePermissionMapper = rolePermissionMapper;
    }

    public Set<String> permsOf(String roleCode) {
        if (roleCode == null) {
            return Set.of();
        }
        Map<String, Set<String>> snapshot = cache;
        if (snapshot.isEmpty()) {
            snapshot = reload();
        }
        return snapshot.getOrDefault(roleCode, Set.of());
    }

    /** 重新加载授权表；返回新快照，便于调用方判断是否为空配置 */
    public synchronized Map<String, Set<String>> reload() {
        Map<String, Set<String>> next = new HashMap<>();
        for (SysRolePermission rp : rolePermissionMapper.selectList(new LambdaQueryWrapper<>())) {
            next.computeIfAbsent(rp.getRoleCode(), k -> new HashSet<>()).add(rp.getPermCode());
        }
        this.cache = Collections.unmodifiableMap(next);
        log.info("权限缓存加载完成，角色数 {}，明细 {} 条", next.size(),
                next.values().stream().mapToInt(Set::size).sum());
        return this.cache;
    }
}
