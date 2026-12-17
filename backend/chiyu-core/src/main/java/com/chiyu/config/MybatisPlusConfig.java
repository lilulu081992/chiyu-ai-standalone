package com.chiyu.config;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.chiyu.common.tenant.TenantContext;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

/**
 * MyBatis-Plus 插件配置。
 * <p>
 * 租户插件为本项目最重要的安全边界：所有带 tenant_id 的表，SQL 都会自动追加
 * {@code tenant_id = ?}，从机制上杜绝"忘了写 where"导致的跨租户串数据。
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * 不带 tenant_id 列的全局表，不参与租户隔离。
     * <p>
     * 这些表必须靠代码显式带条件查询。其中 sys_user_tenant 虽然含 tenant_id 列，
     * 但它的用途正是"跨门店查询某人被授权了哪些门店"，若被插件过滤就查不出来，
     * 所以同样排除；写入与读取都由 {@code AccountService} 显式控制。
     */
    private static final Set<String> GLOBAL_TABLES = Set.of(
            "tenant", "merchant", "sys_user", "sys_user_tenant", "sys_role", "sys_role_permission",
            // v4 新增：菜单全局共享；审计日志的 tenant_id 可空（平台级动作），查询显式带条件
            "sys_permission", "audit_log",
            // v5 新增：患者是跨门店的全局身份，不带 tenant_id
            "patient",
            // v12 新增：订阅与 AI 计量按门店存储，但平台要跨门店汇总，
            // 且所有读写都已显式带 tenant_id，交给插件反而会串店
            "tenant_subscription", "tenant_module",
            "ai_usage_ledger", "ai_usage_monthly", "subscription_invoice",
            // v28 新增：公众号绑定与日报流水。微信回调只有 openid、没有租户上下文，
            // 定时任务要跨门店遍历；放行插件后每条 SQL 都显式带 tenant_id，反而更可控
            "wx_mp_follower", "wx_mp_bind_code", "report_push_log",
            // v50 新增：账号级界面偏好。按登录账号 user_id 一人一条、跨门店跟随账号，
            // 存取都只按当前 AuthContext 的 userId 走主键，不参与门店隔离
            "ui_pref");

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                return new LongValue(TenantContext.require());
            }

            @Override
            public String getTenantIdColumn() {
                return "tenant_id";
            }

            @Override
            public boolean ignoreTable(String tableName) {
                // 无租户上下文（启动初始化、健康检查）时不做隔离
                if (TenantContext.get() == null) {
                    return true;
                }
                return GLOBAL_TABLES.contains(tableName.toLowerCase());
            }
        }));

        interceptor.addInnerInterceptor(new PaginationInnerInterceptor());
        return interceptor;
    }
}
