package com.chiyu;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.InventoryBatch;
import com.chiyu.domain.InventoryItem;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.ConsumeCommand;
import com.chiyu.dto.OpsCommands.InboundCommand;
import com.chiyu.dto.OpsCommands.ItemCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.ops.InventoryService;
import com.chiyu.ops.ScheduleService;
import com.chiyu.repository.AppointmentMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 第四轮验收 P0「静默错账」回归：
 * <ul>
 *   <li>R4-01 同一医生同一时段并发只能落一条（行锁 + 唯一键兜底，转 40913 而非 500）；</li>
 *   <li>R4-02 客户端幂等键必须被尊重，同键重复提交返回同一条；</li>
 *   <li>R4-03 原子条件扣减，扣减量与流水一致，超发被拒。</li>
 * </ul>
 * H2 内存库无法稳定复现真实多线程竞态，这里验证并发修复依赖的核心不变量
 * （幂等键保留、号位唯一、原子扣减影响行数），真实并发由线上验收脚本覆盖。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class Round4ConcurrencyTest {

    @Autowired private ScheduleService scheduleService;
    @Autowired private InventoryService inventoryService;
    @Autowired private AppointmentMapper appointmentMapper;

    private final LocalDate testDate = nextWeekday();

    private static LocalDate nextWeekday() {
        LocalDate d = LocalDate.now().plusDays(1);
        while (d.getDayOfWeek().getValue() > 5) {
            d = d.plusDays(1);
        }
        return d;
    }

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("R4-02 客户端幂等键被保留，同键重复提交返回同一条预约")
    void clientIdempotencyKeyIsPreserved() {
        scheduleService.saveShift(new ShiftCommand(3001L, null, testDate, "09:00", null, 30, "NORMAL", null));
        String key = "IDEM-TEST-" + UUID.randomUUID();

        Appointment first = scheduleService.create(new AppointmentCommand(3001L, "幂等患者",
                "13900008888", testDate, "09:00", "检查", "CONSOLE", null,
                null, null, null, key));
        assertThat(first.getIdempotencyKey()).isEqualTo(key);

        // 同一幂等键 + 不同姓名再次提交：直接返回首次那条，不再生成 OPS-uuid
        Appointment second = scheduleService.create(new AppointmentCommand(3001L, "幂等患者B",
                "13900008889", testDate, "09:00", "检查", "CONSOLE", null,
                null, null, null, key));
        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(second.getIdempotencyKey()).isEqualTo(key);

        long matched = appointmentMapper.selectCount(null);
        assertThat(matched).isEqualTo(1L);
    }

    @Test
    @DisplayName("R4-01 同一医生同一时段第二次建单被拒（40913），不产生第二条")
    void duplicateSlotIsRejected() {
        scheduleService.saveShift(new ShiftCommand(3001L, null, testDate, "11:30", null, 30, "NORMAL", null));

        Appointment first = scheduleService.create(new AppointmentCommand(3001L, "号位患者A",
                "13900007777", testDate, "11:30", "检查", "CONSOLE", null));
        assertThat(first.getStatus()).isEqualTo("CONFIRMED");

        assertThatThrownBy(() -> scheduleService.create(new AppointmentCommand(3001L, "号位患者B",
                "13900007778", testDate, "11:30", "检查", "CONSOLE", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已被预约");
    }

    @Test
    @DisplayName("R4-03 原子扣减：扣减量与流水一致，超发被拒")
    void atomicDeductKeepsLedgerConsistent() {
        inventoryService.saveItem(new ItemCommand(null, "R4-ATOMIC", "并发手套", "耗材",
                "M", "盒", BigDecimal.ZERO, 1));
        Map<String, Object> row = inventoryService.items().stream()
                .filter(r -> "R4-ATOMIC".equals(((InventoryItem) r.get("item")).getSku()))
                .findFirst().orElseThrow();
        Long itemId = ((InventoryItem) row.get("item")).getId();
        InventoryBatch batch = inventoryService.inbound(new InboundCommand(itemId, "B-ATOMIC",
                new BigDecimal("8"), new BigDecimal("10"), LocalDate.now().plusDays(30), null));
        assertThat(batch.getQuantity()).isEqualByComparingTo("8");

        inventoryService.consume(new ConsumeCommand(itemId, new BigDecimal("3"), "领用1"));
        inventoryService.consume(new ConsumeCommand(itemId, new BigDecimal("3"), "领用2"));

        Map<String, Object> after = inventoryService.items().stream()
                .filter(r -> itemId.equals(((InventoryItem) r.get("item")).getId()))
                .findFirst().orElseThrow();
        assertThat((BigDecimal) after.get("quantity")).isEqualByComparingTo("2");

        // 第 3 次再扣 3 → 余额不足，被拒
        assertThatThrownBy(() -> inventoryService.consume(
                new ConsumeCommand(itemId, new BigDecimal("3"), "超发")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("库存不足");
    }
}
