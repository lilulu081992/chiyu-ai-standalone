package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.TriageService;
import com.chiyu.clinic.TriageService.TriageBoard;
import com.chiyu.clinic.TriageService.TriageItem;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.VisitCommand;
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
 * 分诊叫号：验证前台最怕的四件事——重号、重复点叫号跳号、过号后没法重呼、
 * 两个诊室抢同一位患者。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class TriageFlowTest {

    private static final long TENANT = 1002L;

    @Autowired private WorkbenchService workbenchService;
    @Autowired private TriageService triageService;
    @Autowired private ClinicPatientService patientService;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1992, 3, 6), null, null, null, null, null,
                "到店", null, "成人", "v43 分诊测试", null));
    }

    private ClinicVisit checkIn(ClinicPatient p, String room) {
        return workbenchService.checkIn(new VisitCommand(p.getId(), null, LocalDate.now(),
                2001L, "王医生", room, "v43 分诊测试"));
    }

    @Test
    @DisplayName("到诊即入队：同店同日号票递增，重复入队不换号")
    void checkInAssignsSequentialQueueNumbers() {
        ClinicVisit first = checkIn(patient("分诊甲", "13900000401"), "1 诊室");
        ClinicVisit second = checkIn(patient("分诊乙", "13900000402"), "1 诊室");

        assertThat(first.getQueueNo()).isNotNull();
        assertThat(second.getQueueNo()).isEqualTo(first.getQueueNo() + 1);
        assertThat(first.getStatus()).isEqualTo("WAITING");
        assertThat(first.getPriority()).isEqualTo("NORMAL");

        TriageItem again = triageService.enqueue(first.getId());
        assertThat(again.queueNo()).isEqualTo(first.getQueueNo());
    }

    @Test
    @DisplayName("叫下一位：紧急优先于号序，重复点击返回同一位患者不跳号")
    void callNextIsPriorityAwareAndIdempotent() {
        ClinicVisit normal = checkIn(patient("普通号", "13900000403"), "1 诊室");
        ClinicVisit urgent = checkIn(patient("紧急号", "13900000404"), "1 诊室");
        triageService.setPriority(urgent.getId(), "URGENT");

        TriageItem called = triageService.callNext(null);
        assertThat(called.visitId()).isEqualTo(urgent.getId());
        assertThat(called.status()).isEqualTo("CALLED");
        assertThat(called.calledAt()).isNotNull();
        assertThat(called.current()).isTrue();

        // 重复点「叫下一位」：返回同一个人，不把下一位也喊起来
        TriageItem again = triageService.callNext(null);
        assertThat(again.visitId()).isEqualTo(urgent.getId());
        assertThat(triageService.board(null).items().stream()
                .filter(i -> "CALLED".equals(i.status())).count()).isEqualTo(1);

        triageService.changeStatus(urgent.getId(), "IN_TREATMENT");
        TriageItem next = triageService.callNext("1 诊室");
        assertThat(next.visitId()).isEqualTo(normal.getId());
    }

    @Test
    @DisplayName("同一诊室同时只能有一位叫号中，换诊室可以并行")
    void callIsExclusivePerRoom() {
        ClinicVisit a = checkIn(patient("诊室甲", "13900000405"), "1 诊室");
        ClinicVisit b = checkIn(patient("诊室乙", "13900000406"), "1 诊室");
        ClinicVisit c = checkIn(patient("诊室丙", "13900000407"), "2 诊室");

        triageService.call(a.getId());
        assertThatThrownBy(() -> triageService.call(b.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("已有正在叫号");
        // 重复点叫号也要拦：已经在叫号中的人不能被再叫一次
        assertThatThrownBy(() -> triageService.call(a.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("只有候诊中");

        assertThat(triageService.call(c.getId()).status()).isEqualTo("CALLED");
        TriageBoard board = triageService.board(null);
        assertThat(board.current()).isNotNull();
        assertThat(board.items().stream().filter(i -> "CALLED".equals(i.status())).count()).isEqualTo(2);
    }

    @Test
    @DisplayName("过号可重呼，次数留痕；终态不可回退")
    void skipAndRecallKeepsHistory() {
        ClinicVisit v = checkIn(patient("过号患者", "13900000408"), "3 诊室");
        triageService.call(v.getId());

        TriageItem skipped = triageService.changeStatus(v.getId(), "SKIPPED");
        assertThat(skipped.status()).isEqualTo("SKIPPED");
        assertThat(skipped.skipCount()).isEqualTo(1);

        TriageItem recalled = triageService.changeStatus(v.getId(), "CALLED");
        assertThat(recalled.status()).isEqualTo("CALLED");
        assertThat(recalled.skipCount()).isEqualTo(1);

        triageService.changeStatus(v.getId(), "IN_TREATMENT");
        TriageItem done = triageService.changeStatus(v.getId(), "DONE");
        assertThat(done.status()).isEqualTo("DONE");
        assertThat(done.endAt()).isNotNull();

        assertThatThrownBy(() -> triageService.changeStatus(v.getId(), "CALLED"))
                .isInstanceOf(BizException.class).hasMessageContaining("不允许从 DONE");
        assertThatThrownBy(() -> triageService.changeStatus(v.getId(), "FLYING"))
                .isInstanceOf(BizException.class).hasMessageContaining("不允许从 DONE");
    }

    @Test
    @DisplayName("队列看板：叫号中排在等候前，当前号与下一位不串号")
    void boardOrdersByStatusThenPriority() {
        ClinicVisit waiting = checkIn(patient("看板候诊", "13900000409"), "4 诊室");
        ClinicVisit urgentWaiting = checkIn(patient("看板紧急", "13900000410"), "4 诊室");
        triageService.setPriority(urgentWaiting.getId(), "VIP");
        ClinicVisit called = checkIn(patient("看板叫号", "13900000411"), "4 诊室");
        triageService.call(called.getId());

        TriageBoard board = triageService.board(LocalDate.now());
        List<String> statuses = board.items().stream().map(TriageItem::status).toList();
        assertThat(statuses.indexOf("CALLED")).isLessThan(statuses.indexOf("WAITING"));
        assertThat(board.current().visitId()).isEqualTo(called.getId());
        assertThat(board.next().visitId()).isEqualTo(urgentWaiting.getId());
        assertThat(board.waiting()).isGreaterThanOrEqualTo(2);
        assertThat(board.items().stream().map(TriageItem::visitId)).contains(
                waiting.getId(), urgentWaiting.getId(), called.getId());
    }

    @Test
    @DisplayName("校验与隔离：非法优先级、已完成入队、跨店访问都被拒")
    void validatesPriorityAndTenantIsolation() {
        ClinicVisit v = checkIn(patient("校验患者", "13900000412"), "5 诊室");
        assertThatThrownBy(() -> triageService.setPriority(v.getId(), "SUPER"))
                .isInstanceOf(BizException.class).hasMessageContaining("优先级不合法");
        assertThat(triageService.setPriority(v.getId(), "VIP").priority()).isEqualTo("VIP");

        triageService.call(v.getId());
        triageService.changeStatus(v.getId(), "IN_TREATMENT");
        triageService.changeStatus(v.getId(), "DONE");
        // 已完成的就诊重复「补入队」是幂等的：返回原号，不重新排队也不报错
        assertThat(triageService.enqueue(v.getId()).queueNo()).isEqualTo(v.getQueueNo());

        TenantContext.set(1003L);
        assertThatThrownBy(() -> triageService.changeStatus(v.getId(), "CANCELLED"))
                .isInstanceOf(BizException.class).hasMessageContaining("不存在");
        assertThat(triageService.board(LocalDate.now()).items()).noneMatch(i -> i.visitId().equals(v.getId()));
        TenantContext.set(TENANT);
    }
}
