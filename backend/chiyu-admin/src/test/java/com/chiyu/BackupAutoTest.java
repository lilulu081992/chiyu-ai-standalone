package com.chiyu;

import com.chiyu.backup.BackupService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.BackupCommands.ConfigCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/** v39 每日自动备份：开启后能落 AUTO 记录，同一天重复执行不重复刷文件。 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class BackupAutoTest {

    @Autowired private BackupService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("自动备份开关生效且当天幂等")
    void dailyAutoBackup() {
        service.updateConfig(new ConfigCommand(true, 30, null, true));
        int first = service.runAutoBackups();
        assertThat(first).isGreaterThanOrEqualTo(1);
        assertThat(service.records().stream().anyMatch(r -> "AUTO".equals(r.getMode())
                && "SUCCESS".equals(r.getStatus()))).isTrue();

        int second = service.runAutoBackups();
        assertThat(second).isZero();

        service.updateConfig(new ConfigCommand(null, null, null, false));
        assertThat(service.stats().autoBackup()).isFalse();
    }
}
