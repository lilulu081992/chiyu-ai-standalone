package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.consult.ConsultService;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ConsultMessage;
import com.chiyu.domain.ConsultSession;
import com.chiyu.domain.PatientReferral;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ConsultCommands.ConvertCommand;
import com.chiyu.dto.ConsultCommands.ReferralCommand;
import com.chiyu.dto.ConsultCommands.ReferralStatusCommand;
import com.chiyu.dto.ConsultCommands.SessionCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v35 咨询与转介回归测试。
 * <p>
 * 重点：咨询能一路走到「有档案的到店」、结束态不可再改；
 * 转介成交通知奖励，发不出去时留待发放而不是丢奖励。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class ConsultReferralTest {

    @Autowired private ConsultService consultService;
    @Autowired private ClinicPatientService patientService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 1, 1), null, null, null, null, null,
                "自然到店", null, null, "成人", null));
    }

    @Test
    @DisplayName("咨询：接待→回复→转化，未建档患者按手机号自动建档，结束后不能再改")
    void consultFlow() {
        ConsultSession s = consultService.createSession(new SessionCommand(null, "咨询甲",
                "13600001111", "WECHAT", "小程序", "种植", "种植牙多少钱？", null), "客服A");
        assertThat(s.getStatus()).isEqualTo("NEW");
        assertThat(s.getSessionNo()).startsWith("CS");
        assertThat(consultService.stats().newCount()).isEqualTo(1);

        ConsultSession claimed = consultService.claim(s.getId(), "客服B");
        assertThat(claimed.getStatus()).isEqualTo("CLAIMED");
        assertThat(claimed.getAssignedTo()).isEqualTo("客服B");

        consultService.reply(s.getId(), "您好，种植按颗计价，建议到店拍 CBCT 评估。", "客服B");
        ConsultSession replied = consultService.sessions(null, "咨询甲").get(0);
        assertThat(replied.getFirstReplyAt()).isNotNull();

        ConsultSession converted = consultService.convert(s.getId(), new ConvertCommand(null, "已约初诊"),
                "客服B");
        assertThat(converted.getStatus()).isEqualTo("CONVERTED");
        assertThat(converted.getConvertedPatientId()).isNotNull();

        // 自动建档：手机号能回查到档案，且来源标记为在线咨询
        ClinicPatient created = patientService.list("咨询甲", null, null, false).get(0);
        assertThat(created.getPhone()).isEqualTo("13600001111");
        assertThat(created.getSource()).isEqualTo("在线咨询");

        assertThat(consultService.messages(s.getId())).extracting(ConsultMessage::getSenderRole)
                .contains("PATIENT", "STAFF", "SYSTEM");
        assertThatThrownBy(() -> consultService.convert(s.getId(), null, "客服B"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已结束");
        assertThatThrownBy(() -> consultService.reply(s.getId(), "再补一句", "客服B"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已结束");
    }

    @Test
    @DisplayName("咨询：关闭与无效都要留原因，且不能再接待")
    void consultCloseAndInvalid() {
        ConsultSession a = consultService.createSession(new SessionCommand(null, "咨询乙",
                "13600002222", "WEB", "网页", null, "洗牙多少钱", null), "客服A");
        consultService.close(a.getId(), "已答复，暂不到店", "客服A");
        ConsultSession closed = consultService.sessions("CLOSED", "咨询乙").get(0);
        assertThat(closed.getRemark()).contains("已答复");
        assertThatThrownBy(() -> consultService.claim(a.getId(), "客服B"))
                .isInstanceOf(BizException.class);

        ConsultSession b = consultService.createSession(new SessionCommand(null, "咨询丙",
                null, "INAPP", null, null, "加微信领资料", null), "客服A");
        consultService.invalid(b.getId(), "广告", "客服A");
        assertThat(consultService.sessions("INVALID", "咨询丙")).hasSize(1);
        assertThatThrownBy(() -> consultService.invalid(b.getId(), "再标一次", "客服A"))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("转介：成交自动发奖励，介绍人未关联小程序时置待发放，状态机不可倒退")
    void referralFlow() {
        ClinicPatient referrer = patient("介绍人甲", "13600003333");
        PatientReferral r = consultService.createReferral(new ReferralCommand(
                referrer.getId(), null, null, "被介绍人甲", "13600004444",
                "NEW", 100, "朋友推荐"), "前台A");
        assertThat(r.getStatus()).isEqualTo("PENDING");
        assertThat(r.getReferrerPatientId()).isEqualTo(referrer.getId());
        assertThat(r.getReferralNo()).startsWith("RF");

        consultService.updateReferral(r.getId(), new ReferralStatusCommand("ARRIVED", null, null, null),
                "前台A");
        PatientReferral converted = consultService.updateReferral(r.getId(),
                new ReferralStatusCommand("CONVERTED", null, null, "已成交种植"), "前台A");
        assertThat(converted.getStatus()).isEqualTo("CONVERTED");
        // 该档案未关联小程序患者，积分发不出去 → 待发放并写原因，而不是丢奖励
        assertThat(converted.getRewardStatus()).isEqualTo("PENDING");
        assertThat(converted.getRewardRemark()).isNotBlank();

        assertThatThrownBy(() -> consultService.updateReferral(r.getId(),
                new ReferralStatusCommand("PENDING", null, null, null), "前台A"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能从");

        assertThat(consultService.stats().rewardPending()).isGreaterThanOrEqualTo(1);
        assertThat(consultService.stats().referralPending()).isZero();
    }

    @Test
    @DisplayName("转介：必填与状态参数校验")
    void referralValidation() {
        assertThatThrownBy(() -> consultService.createReferral(new ReferralCommand(null, null, null,
                " ", null, "NEW", 0, null), "前台A"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("被介绍人姓名");

        assertThatThrownBy(() -> consultService.createReferral(new ReferralCommand(null, null, null,
                "被介绍人乙", null, "OTHER", 0, null), "前台A"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("类型");

        PatientReferral r = consultService.createReferral(new ReferralCommand(null, null, null,
                "被介绍人丙", "13600005555", "BRANCH", 0, null), "前台A");
        assertThat(r.getReferralType()).isEqualTo("BRANCH");
        assertThatThrownBy(() -> consultService.updateReferral(r.getId(),
                new ReferralStatusCommand("DONE", null, null, null), "前台A"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不合法");
    }
}
