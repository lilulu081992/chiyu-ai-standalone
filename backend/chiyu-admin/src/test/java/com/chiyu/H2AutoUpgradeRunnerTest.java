package com.chiyu;

import com.chiyu.config.H2AutoUpgradeRunner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 单机版老库升级验证。
 * <p>
 * 这里模拟的是「用户已经装了 v40 桌面版、库里是旧结构」的场景：先按旧结构建表，
 * 再跑升级器，确认新列、新表、唯一索引、权限种子都补上了，而且第二次启动不重复执行。
 * <p>
 * 为什么值得单独测：这段代码只在「老用户升级」这一条路径上执行，日常开发和 CI
 * 用全新 schema 建库永远走不到它；一旦脚本写错（比如用了 MySQL 独有的
 * {@code ADD COLUMN IF NOT EXISTS} 之外的写法、或 MERGE 语法不对），
 * 表现是老用户双击升级后直接白屏，而不是测试失败。所以必须显式覆盖。
 */
class H2AutoUpgradeRunnerTest {

    private DriverManagerDataSource freshOldDatabase() {
        String url = "jdbc:h2:mem:upg_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        DriverManagerDataSource ds = new DriverManagerDataSource(url, "sa", "");
        ds.setDriverClassName("org.h2.Driver");
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        // ---- 旧结构（v40）：刻意不包含任何 v41 的列与表 ----
        jdbc.execute("CREATE TABLE appointment (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " patient_id BIGINT, doctor_id BIGINT, appoint_date DATE, appoint_time VARCHAR(8),"
                + " status VARCHAR(32), notified TINYINT NOT NULL DEFAULT 0)");
        jdbc.execute("CREATE TABLE doctor_shift (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " doctor_id BIGINT, shift_date DATE, start_time VARCHAR(8), end_time VARCHAR(8),"
                + " slot_minutes INT, status VARCHAR(16))");
        jdbc.execute("CREATE TABLE oral_exam_finding (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " exam_id BIGINT, tooth_code VARCHAR(8), symptom VARCHAR(200))");
        jdbc.execute("CREATE TABLE denture_order (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " order_no VARCHAR(32), status VARCHAR(16))");
        // v42~v45 的升级脚本会给这几张表加列，所以旧结构里必须先有它们的 v40 形状
        jdbc.execute("CREATE TABLE clinic_patient (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " name VARCHAR(64), remark VARCHAR(500), deleted TINYINT NOT NULL DEFAULT 0)");
        jdbc.execute("CREATE TABLE clinic_visit (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " visit_date DATE, clinic_patient_id BIGINT, doctor_id BIGINT, status VARCHAR(20))");
        jdbc.execute("CREATE TABLE bill (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " bill_no VARCHAR(32), clinic_patient_id BIGINT, record_id BIGINT, total_amount DECIMAL(10,2))");
        jdbc.execute("CREATE TABLE bill_item (id BIGINT PRIMARY KEY, bill_id BIGINT NOT NULL,"
                + " quantity DECIMAL(10,2), unit_price DECIMAL(10,2), amount DECIMAL(10,2))");
        jdbc.execute("CREATE TABLE charge_item (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " name VARCHAR(128), outpatient_price DECIMAL(12,2))");
        jdbc.execute("CREATE TABLE consent_document (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,"
                + " content TEXT, signer VARCHAR(64), sign_method VARCHAR(16), signed_at DATETIME,"
                + " status VARCHAR(16))");
        jdbc.execute("CREATE TABLE sys_permission (id BIGINT PRIMARY KEY, code VARCHAR(64), name VARCHAR(64),"
                + " type VARCHAR(16), parent_code VARCHAR(64), path VARCHAR(64), icon VARCHAR(32),"
                + " sort INT, status TINYINT)");
        jdbc.execute("CREATE TABLE sys_role_permission (id BIGINT PRIMARY KEY,"
                + " role_code VARCHAR(32), perm_code VARCHAR(64))");
        return ds;
    }

    @Test
    @DisplayName("老库启动升级：补列、建表、建索引、灌权限，且重复执行无副作用")
    void upgradesOldStandaloneDatabase() {
        DriverManagerDataSource ds = freshOldDatabase();
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        H2AutoUpgradeRunner runner = new H2AutoUpgradeRunner(jdbc, ds);

        // 升级前先落一条「旧行」：v40 的 appointment 没有 visit_type 列。
        // 计划 §10 要求「旧行 visit_type 读出为 FIRST」，靠的是 ALTER 时的 DEFAULT
        // 是否回填存量行——这一点只在真升级路径上才暴露，必须在这里钉住。
        jdbc.update("INSERT INTO appointment (id, tenant_id, appoint_date) VALUES (99, 1001, DATE '2026-12-13')");

        assertDoesNotThrow(() -> runner.run(null));

        assertThat(jdbc.queryForObject(
                "SELECT visit_type FROM appointment WHERE id = 99", String.class))
                .isEqualTo("FIRST");

        // 1) 预约新列可读（能 SELECT 就说明列存在且类型可映射），
        //    且升级前就存在的那条旧行必须被默认值回填为 FIRST（计划 §10 兼容性要求）
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(
                "SELECT visit_type, est_minutes, chair_id, queue_no FROM appointment WHERE id = 99");
        assertEquals(1, rows.size());
        assertEquals("FIRST", rows.get(0).get("visit_type"));

        // 2) 排班、牙周、技工单的新列
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT chair_id, template_id FROM doctor_shift"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT pocket_depth, mobility, bleeding, attachment_loss, furcation FROM oral_exam_finding"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT sla_due, stage, cost_material, cost_labor FROM denture_order"));

        // 3) 三张新表
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, code, status, sort_no FROM chair"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, weekday, start_time FROM shift_template"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT id, appointment_id, notice_type, status FROM appointment_notice"));

        // 4) 排队号唯一索引真的生效（并发重号靠它兜底，只建表不建索引等于没防住）
        jdbc.update("INSERT INTO appointment (id, tenant_id, appoint_date, queue_no) VALUES (1, 1001, DATE '2026-12-14', 1)");
        assertThrows(DataAccessException.class, () -> jdbc.update(
                "INSERT INTO appointment (id, tenant_id, appoint_date, queue_no) VALUES (2, 1001, DATE '2026-12-14', 1)"),
                "同店同日同号应被唯一索引拒绝");
        // NULL 不参与唯一性：存量预约（未叫号）可以有多条
        assertDoesNotThrow(() -> jdbc.update(
                "INSERT INTO appointment (id, tenant_id, appoint_date) VALUES (3, 1001, DATE '2026-12-14')"));
        assertDoesNotThrow(() -> jdbc.update(
                "INSERT INTO appointment (id, tenant_id, appoint_date) VALUES (4, 1001, DATE '2026-12-14')"));

        // 5) v42~v51 的新列与新表（老库没有这些，升级后必须能直接 SELECT）
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT order_id FROM bill"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT item_kind, tech_fee, material_fee FROM bill_item"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT item_kind, tech_fee, material_fee FROM charge_item"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT queue_no, priority, called_at, called_by, skip_count FROM clinic_visit"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT member_level, member_since, total_spent FROM clinic_patient"));
        assertDoesNotThrow(() -> jdbc.queryForList(
                "SELECT signature_url, void_at FROM consent_document"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, order_no FROM treatment_order"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, order_id, seq FROM treatment_record"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, level_code FROM membership_rule"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, model_code FROM imaging_model"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, study_id FROM imaging_ai_inference"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, inference_id FROM imaging_correction"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, inference_id FROM imaging_train_sample"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT user_id, prefs_json FROM ui_pref"));
        assertDoesNotThrow(() -> jdbc.queryForList("SELECT id, report_date FROM daily_report_archive"));

        // 6) 权限种子：老用户不重跑 data.sql，只能靠升级脚本补
        Integer perms = jdbc.queryForObject(
                "SELECT COUNT(1) FROM sys_permission WHERE code IN"
                        + " ('ops:schedule:chair','ops:schedule:template','clinic:oralexam:perio',"
                        + " 'clinic:treatment:view','clinic:triage:view','clinic:member:view',"
                        + " 'clinic:imaging:ai:export')",
                Integer.class);
        assertEquals(7, perms, "v41~v46 的权限点必须逐个补上，否则新按钮点了就 403");
        Integer granted = jdbc.queryForObject(
                "SELECT COUNT(1) FROM sys_role_permission WHERE perm_code = 'ops:schedule:chair'",
                Integer.class);
        assertEquals(3, granted, "三个内置角色都应默认拿到椅位管理权限");

        // 7) 幂等：第二次启动不再执行（标记行数不变，且不抛异常）
        Integer markersBefore = jdbc.queryForObject("SELECT COUNT(1) FROM schema_upgrade", Integer.class);
        assertTrue(markersBefore >= 1, "首次升级必须留下版本标记");
        assertDoesNotThrow(() -> runner.run(null));
        assertEquals(markersBefore, jdbc.queryForObject("SELECT COUNT(1) FROM schema_upgrade", Integer.class),
                "升级记录不应被重复写入");
    }

    @Test
    @DisplayName("非 H2 数据库即使误开开关也不执行 DDL")
    void skipsNonH2Database() {
        // 用一个 H2 之外的连接太麻烦，这里直接验证「判定逻辑走了跳过分支」：
        // 把 DataSource 伪装成产品名不含 H2 的实现，run 应静默返回且不建标记表
        DriverManagerDataSource ds = freshOldDatabase();
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        H2AutoUpgradeRunner runner = new H2AutoUpgradeRunner(jdbc, ds) {
            @Override
            protected String databaseProduct() {
                return "MySQL";
            }
        };
        assertDoesNotThrow(() -> runner.run(null));

        Integer markers = jdbc.queryForObject(
                "SELECT COUNT(1) FROM information_schema.tables WHERE LOWER(table_name) = 'schema_upgrade'",
                Integer.class);
        assertEquals(0, markers, "非 H2 环境不应建标记表，更不应改结构");
    }
}
