package com.chiyu.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 单机版（H2 文件库）启动期增量升级。
 * <p>
 * 为什么需要它：桌面版老用户是「双击升级」，没有人会去手工执行 {@code sql/schema-*.sql}；
 * 而 standalone profile 的 {@code spring.sql.init.mode} 默认是 {@code never}（因为
 * {@code data.sql} 是全量 DELETE+INSERT，日常重跑会清库），所以老库永远拿不到新列。
 * 不加这一步，v41 之后老用户一开程序就会因为 {@code chair_id} 等列不存在而全线报错。
 * <p>
 * 只做三件事：按文件名顺序执行 {@code classpath:db/h2/*.sql}、把执行过的版本号写进
 * {@code schema_upgrade}、已执行过的直接跳过。脚本本身必须写成幂等 DDL（见脚本头注释），
 * 这样即使标记表被误删、或某次执行到一半断电，重跑也不会把库改坏。
 * <p>
 * 刻意只认 H2：MySQL 私有化部署的迁移仍按 README 的约定手动执行（DBA 需要先备份、
 * 自己挑时间窗口），程序启动时偷偷 DDL 在生产环境是危险行为。因此本组件默认关闭，
 * 只在 standalone profile 里用 {@code chiyu.db.auto-upgrade=true} 打开。
 */
@Component
@ConditionalOnProperty(name = "chiyu.db.auto-upgrade", havingValue = "true")
public class H2AutoUpgradeRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(H2AutoUpgradeRunner.class);

    private static final String SCRIPT_PATTERN = "classpath*:db/h2/*.sql";
    private static final String MARKER_TABLE = "schema_upgrade";

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;

    public H2AutoUpgradeRunner(JdbcTemplate jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        String product = databaseProduct();
        if (product == null || !product.toUpperCase().contains("H2")) {
            // 有人把开关抄到 MySQL 环境时，宁可不升级也不要盲改生产库结构
            log.warn("启动升级：当前数据库是 {}，本组件只处理 H2 单机库，已跳过", product);
            return;
        }

        List<Resource> scripts = discoverScripts();
        if (scripts.isEmpty()) {
            log.info("启动升级：未发现 db/h2 升级脚本，跳过");
            return;
        }

        ensureMarkerTable();
        int applied = 0;
        for (Resource script : scripts) {
            String version = versionOf(script);
            if (version == null) {
                continue;
            }
            if (alreadyApplied(version)) {
                continue;
            }
            apply(version, script);
            applied++;
        }
        if (applied == 0) {
            log.info("启动升级：数据库结构已是最新（共 {} 个脚本）", scripts.size());
        } else {
            log.info("启动升级：本次执行 {} 个脚本，数据库结构已更新", applied);
        }
    }

    /**
     * 数据库产品名。protected 是为了让测试能模拟「开关被抄到 MySQL 环境」的分支，
     * 而不必真的起一个 MySQL。
     */
    protected String databaseProduct() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.getMetaData().getDatabaseProductName();
        } catch (SQLException e) {
            log.warn("启动升级：读取数据库类型失败，跳过升级：{}", e.getMessage());
            return null;
        }
    }

    private List<Resource> discoverScripts() {
        try {
            Resource[] found = new PathMatchingResourcePatternResolver()
                    .getResources(SCRIPT_PATTERN);
            List<Resource> list = new ArrayList<>(Arrays.asList(found));
            // 按文件名排序即为版本顺序（V41__xxx.sql 的字典序与版本号一致）；
            // 文件名前缀统一大写 V + 数字，不要用两位数以下不补零的写法
            list.sort(Comparator.comparing(r -> String.valueOf(r.getFilename())));
            return list;
        } catch (IOException e) {
            throw new IllegalStateException("启动升级：扫描 db/h2 脚本失败", e);
        }
    }

    private String versionOf(Resource script) {
        String name = script.getFilename();
        if (name == null || !name.toLowerCase().endsWith(".sql")) {
            return null;
        }
        return name.substring(0, name.length() - 4);
    }

    private void ensureMarkerTable() {
        // 标记表本身也必须幂等：老库首次升级时它并不存在
        jdbc.execute("CREATE TABLE IF NOT EXISTS " + MARKER_TABLE
                + " (version VARCHAR(128) NOT NULL, applied_at TIMESTAMP NOT NULL,"
                + " PRIMARY KEY (version))");
    }

    private boolean alreadyApplied(String version) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM " + MARKER_TABLE + " WHERE version = ?",
                Integer.class, version);
        return n != null && n > 0;
    }

    private void apply(String version, Resource script) {
        String sql;
        try {
            sql = new String(script.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("启动升级：读取脚本 " + version + " 失败", e);
        }

        List<String> statements = split(sql);
        log.info("启动升级：开始执行 {}（{} 条语句）", version, statements.size());
        for (String statement : statements) {
            try {
                jdbc.execute(statement);
            } catch (RuntimeException e) {
                // 不吞异常：结构没升级成功就继续启动，只会把问题推迟到用户点按钮时炸，
                // 那时候更难定位。这里直接抛出并带上具体语句，日志里能一眼看到哪句失败。
                throw new IllegalStateException("启动升级失败：" + version
                        + "，语句：" + brief(statement) + "，原因：" + e.getMessage(), e);
            }
        }
        jdbc.update("INSERT INTO " + MARKER_TABLE + " (version, applied_at) VALUES (?, CURRENT_TIMESTAMP)",
                version);
        log.info("启动升级：{} 执行完成", version);
    }

    /**
     * 按分号切句，并丢掉整行注释。
     * <p>
     * 只支持纯 DDL/简单 DML——升级脚本里没有存储过程、没有字符串内含分号的场景，
     * 所以不需要完整的 SQL 词法分析；一旦将来需要写过程式脚本，应该换真正的迁移工具，
     * 而不是在这里堆正则。
     */
    private List<String> split(String sql) {
        StringBuilder cleaned = new StringBuilder(sql.length());
        for (String line : sql.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            cleaned.append(line).append('\n');
        }
        List<String> out = new ArrayList<>();
        for (String part : cleaned.toString().split(";")) {
            String statement = part.trim();
            if (!statement.isEmpty()) {
                out.add(statement);
            }
        }
        return out;
    }

    private String brief(String statement) {
        String oneLine = statement.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 120 ? oneLine.substring(0, 120) + "…" : oneLine;
    }
}
