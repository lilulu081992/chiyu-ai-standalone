package com.chiyu;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Doctor;
import com.chiyu.dto.OpsCommands.DoctorCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.ops.DoctorAdminService;
import com.chiyu.ops.ScheduleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 医生档案维护（门店内）。
 * <p>
 * 这里守三条线：
 * <ol>
 *   <li>门店隔离 —— 1001 的店长看不到也动不了 1002 的医生；</li>
 *   <li>编号唯一且可读 —— 前台记 D001，不记 19 位雪花 ID；</li>
 *   <li>停用与删除要拦住"人走了但还挂着排班/预约"的坑。</li>
 * </ol>
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class DoctorAdminTest {

    @Autowired private DoctorAdminService doctorService;
    @Autowired private ScheduleService scheduleService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private DoctorCommand cmd(String code, String name) {
        return new DoctorCommand(code, name, "主治医师", "综合治疗", "1,2,3", "09:00,14:00", 1);
    }

    @Test
    @DisplayName("列表只返回本门店医生，并按编号排序")
    void listIsTenantScoped() {
        List<Doctor> doctors = doctorService.list(null, null);

        assertThat(doctors).extracting(Doctor::getCode).containsExactly("D001", "D002", "D003", "D004");
        assertThat(doctors).extracting(Doctor::getName)
                .containsExactly("李主任", "陈医生", "周医生", "吴医生");
    }

    @Test
    @DisplayName("关键词按编号或姓名都能搜到")
    void listSupportsKeyword() {
        assertThat(doctorService.list("D002", null)).extracting(Doctor::getName).containsExactly("陈医生");
        assertThat(doctorService.list("周", null)).extracting(Doctor::getCode).containsExactly("D003");
    }

    @Test
    @DisplayName("新增医生留空编号时自动生成下一个流水号")
    void createGeneratesCode() {
        Doctor created = doctorService.create(cmd(null, "孙医生"));

        assertThat(created.getCode()).isEqualTo("D005");
        assertThat(created.getTenantId()).isEqualTo(1001L);
        assertThat(created.getStatus()).isEqualTo(1);
        assertThat(created.getScheduleDays()).isEqualTo("1,2,3");
    }

    @Test
    @DisplayName("编号重复被拒，且唯一性只在本门店内成立")
    void createRejectsDuplicateCodeInSameStore() {
        assertThatThrownBy(() -> doctorService.create(cmd("D001", "冒名医生")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        // 同一个编号在另一家门店是合法的：两家店各有一个 D010，互不影响
        TenantContext.set(1002L);
        Doctor other = doctorService.create(cmd("D010", "二店的 D010"));
        assertThat(other.getCode()).isEqualTo("D010");

        TenantContext.set(1001L);
        Doctor mine = doctorService.create(cmd("D010", "一店的 D010"));
        assertThat(mine.getCode()).isEqualTo("D010");
    }

    @Test
    @DisplayName("出诊星期与时段池会被规范化：去重、排序、校验格式")
    void normalizesSchedule() {
        Doctor d = doctorService.create(new DoctorCommand(null, "规范化医生", null, null,
                "3,1,2,1", "14:00,09:00", null));

        assertThat(d.getScheduleDays()).isEqualTo("1,2,3");
        assertThat(d.getScheduleSlots()).isEqualTo("09:00,14:00");

        assertThatThrownBy(() -> doctorService.create(new DoctorCommand(null, "坏星期", null, null,
                "8", null, null))).isInstanceOf(BizException.class).hasMessageContaining("1-7");
        assertThatThrownBy(() -> doctorService.create(new DoctorCommand(null, "坏时段", null, null,
                null, "9:00", null))).isInstanceOf(BizException.class).hasMessageContaining("HH:mm");
    }

    @Test
    @DisplayName("有今日及以后排班的医生不能被停用")
    void cannotDisableDoctorWithUpcomingShift() {
        scheduleService.saveShift(new ShiftCommand(3002L, null, LocalDate.now().plusDays(3),
                "09:00", "12:00", 30, "NORMAL", null));

        assertThatThrownBy(() -> doctorService.setStatus(3002L, 0))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("排班");
    }

    @Test
    @DisplayName("没有排班与预约的医生可以停用，停用后不能再排班")
    void disableThenShiftRejected() {
        Doctor d = doctorService.setStatus(3003L, 0);
        assertThat(d.getStatus()).isZero();

        assertThatThrownBy(() -> scheduleService.saveShift(new ShiftCommand(3003L, null,
                LocalDate.now().plusDays(1), "09:00", "12:00", 30, "NORMAL", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已停用");
    }

    @Test
    @DisplayName("有排班引用的医生不能物理删除，无引用才能删")
    void deleteBlockedByReferences() {
        scheduleService.saveShift(new ShiftCommand(3004L, null, LocalDate.now().plusDays(2),
                "09:00", "12:00", 30, "NORMAL", null));

        assertThatThrownBy(() -> doctorService.delete(3004L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能删除");

        Doctor fresh = doctorService.create(cmd(null, "待删医生"));
        doctorService.delete(fresh.getId());
        assertThat(doctorService.list("待删医生", null)).isEmpty();
    }

    @Test
    @DisplayName("跨门店改不到别人的医生")
    void cannotTouchOtherTenantDoctor() {
        TenantContext.set(1002L);

        assertThatThrownBy(() -> doctorService.setStatus(3001L, 0))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("医生不存在");
    }
}
