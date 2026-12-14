package com.chiyu;

import com.chiyu.backup.BackupService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.BackupRecord;
import com.chiyu.dto.BackupCommands.ConfigCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v34 备份中心回归测试。
 * <p>
 * 覆盖：配置校验、快照落盘、还原前后数据变化、还原口令与格式防线。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class BackupCenterTest {

    @Autowired private BackupService backupService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private JdbcTemplate jdbc;

    private Path dir;

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.set(1001L);
        dir = Paths.get("target", "backup-test").toAbsolutePath();
        Files.createDirectories(dir);
        backupService.updateConfig(new ConfigCommand(true, 30, dir.toString()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void patient(String name, String phone) {
        patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 1, 1), null, null, null, null, null,
                "自然到店", null, null, "成人", null));
    }

    private int countPatient(String name) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM clinic_patient WHERE tenant_id = 1001 AND name = ?",
                Integer.class, name);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("配置默认值可读，非法保留天数与相对路径被拒")
    void configValidation() {
        assertThat(backupService.config().getKeepDays()).isEqualTo(30);
        assertThat(backupService.config().getAutoBeforeRestore()).isEqualTo(1);

        assertThatThrownBy(() -> backupService.updateConfig(new ConfigCommand(null, 5000, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("保留天数");

        assertThatThrownBy(() -> backupService.updateConfig(new ConfigCommand(null, 7, "relative/dir")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("绝对路径");

        assertThat(backupService.updateConfig(new ConfigCommand(false, 7, null)).getKeepDays())
                .isEqualTo(7);
        assertThat(backupService.stats().keepDays()).isEqualTo(7);
    }

    @Test
    @DisplayName("快照落盘后，用快照还原能把删除前后的差异整回来")
    void backupThenRestore() throws Exception {
        patient("备份甲", "13700001111");
        BackupRecord rec = backupService.backup("测试员");
        assertThat(rec.getStatus()).isEqualTo("SUCCESS");
        assertThat(rec.getTableCount()).isPositive();
        assertThat(rec.getRowCount()).isPositive();
        assertThat(rec.getSizeBytes()).isPositive();
        Path file = Paths.get(rec.getDir(), rec.getFileName());
        assertThat(file).exists();
        assertThat(countPatient("备份甲")).isEqualTo(1);

        patient("备份乙", "13700002222");
        assertThat(countPatient("备份乙")).isEqualTo(1);

        byte[] bytes = Files.readAllBytes(file);
        MockMultipartFile upload = new MockMultipartFile(
                "file", rec.getFileName(), "application/json", bytes);
        BackupService.RestoreResult result = backupService.restore(upload, "RESTORE", "测试员");

        assertThat(result.rowCount()).isPositive();
        assertThat(result.skippedTables()).noneMatch(s -> s.startsWith("clinic_patient"));
        // 还原后：快照里没有的「备份乙」被清掉，快照里有的一直在
        assertThat(countPatient("备份乙")).isZero();
        assertThat(countPatient("备份甲")).isEqualTo(1);
        // 还原前自动备份留痕
        assertThat(backupService.records()).extracting(BackupRecord::getMode)
                .contains("PRE_RESTORE");
        assertThat(backupService.stats().lastBackupNo()).isNotBlank();
    }

    @Test
    @DisplayName("还原口令、JSON 合法性、格式与门店归属都有防线")
    void restoreGuards() {
        patient("防线甲", "13700003333");
        BackupRecord rec = backupService.backup("测试员");
        MockMultipartFile okFile = new MockMultipartFile("file", "b.json",
                "application/json", "{}".getBytes());

        assertThatThrownBy(() -> backupService.restore(okFile, "restore", "测试员"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("RESTORE");

        MockMultipartFile broken = new MockMultipartFile("file", "b.json",
                "application/json", "not-json".getBytes());
        assertThatThrownBy(() -> backupService.restore(broken, "RESTORE", "测试员"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("JSON");

        MockMultipartFile wrongFormat = new MockMultipartFile("file", "b.json",
                "application/json", "{\"format\":\"other\",\"tenantId\":1001,\"tables\":{}}".getBytes());
        assertThatThrownBy(() -> backupService.restore(wrongFormat, "RESTORE", "测试员"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("格式");

        String otherTenant = "{\"format\":\"chiyu-backup-v1\",\"tenantId\":9999,\"tables\":{\"t\":{}}}";
        MockMultipartFile wrongTenant = new MockMultipartFile("file", "b.json",
                "application/json", otherTenant.getBytes());
        assertThatThrownBy(() -> backupService.restore(wrongTenant, "RESTORE", "测试员"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("其他门店");

        assertThat(rec.getId()).isNotNull();
    }
}
