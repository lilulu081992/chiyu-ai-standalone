package com.chiyu.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 公开探针。不带认证，供容器健康检查、负载均衡与外部监控使用。
 * <p>
 * 为什么单独做而不复用 {@code /ops/health}：那个接口需要登录且有权限点，
 * 容器编排与监控系统拿不到令牌。探针必须无认证、无副作用、极轻量。
 * <p>
 * 两个原则：
 * <ul>
 *   <li><b>不泄露内部信息</b>：只给 up/down，不返回数据库地址、版本号细节、堆栈</li>
 *   <li><b>不因依赖不可用而 500</b>：数据库挂了要能看出"进程活着但依赖挂了"，
 *       直接 500 会让排查变成猜谜</li>
 * </ul>
 */
@Tag(name = "公开探针", description = "无需认证的健康检查")
@RestController
@RequestMapping("/api/v1/public")
public class PublicController {

    private static final Logger log = LoggerFactory.getLogger(PublicController.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcTemplate jdbcTemplate;

    public PublicController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Operation(summary = "健康检查", description = "进程存活返回 200；数据库状态在 body 里体现，不因数据库故障返回 5xx")
    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "chiyu-ai");
        body.put("time", LocalDateTime.now().format(TS));
        body.put("db", dbState());
        return body;
    }

    private String dbState() {
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return one != null && one == 1 ? "UP" : "DOWN";
        } catch (RuntimeException e) {
            // 只记录异常类型，避免把连接串之类的信息写进日志
            log.warn("健康探针：数据库不可用（{}）", e.getClass().getSimpleName());
            return "DOWN";
        }
    }
}
