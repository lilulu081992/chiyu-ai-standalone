package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MessageRecord;
import com.chiyu.domain.MessageTemplate;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.MessageCommands.SendCommand;
import com.chiyu.dto.MessageCommands.TemplateCommand;
import com.chiyu.message.MessageService;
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
 * v33 消息触达回归测试。
 * <p>
 * 重点验证「发出去没有」这件事说得清：变量替换、手机号脱敏、无号失败、
 * 模板场景渠道必须匹配、重发留新记录、只有站内信能标已读。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class MessageCenterTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private MessageService messageService;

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
    @DisplayName("内置模板按门店初始化，重复值被拒，内置不可停用")
    void templates() {
        var templates = messageService.templates();
        assertThat(templates).extracting(MessageTemplate::getScene)
                .contains("APPOINT_REMIND", "RECALL", "BIRTHDAY");
        assertThat(messageService.templates()).hasSameSizeAs(templates);

        MessageTemplate custom = messageService.addTemplate(
                new TemplateCommand("RECALL", "INAPP", "复查站内信", "{patient}您好，请回院复查。"));
        assertThat(custom.getBuiltin()).isZero();

        assertThatThrownBy(() -> messageService.addTemplate(
                new TemplateCommand("RECALL", "INAPP", "重复", "x")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        messageService.disableTemplate(custom.getId());
        assertThat(messageService.templates()).extracting(MessageTemplate::getId)
                .doesNotContain(custom.getId());

        MessageTemplate builtin = templates.stream()
                .filter(t -> "APPOINT_REMIND".equals(t.getScene()) && "SMS".equals(t.getChannel()))
                .findFirst().orElseThrow();
        assertThatThrownBy(() -> messageService.disableTemplate(builtin.getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("内置模板");
    }

    @Test
    @DisplayName("群发替换患者姓名、脱敏手机号、同一批次号，失败原因如实记录")
    void sendBatch() {
        ClinicPatient a = patient("消息测试甲", "13800001111");
        ClinicPatient b = patient("消息测试乙", null);
        List<MessageRecord> records = messageService.send(
                new SendCommand(List.of(a.getId(), b.getId()), "SMS", "APPOINT_REMIND", null,
                        "预约提醒", "{patient}您好，您的预约在 {date}。"));

        assertThat(records).hasSize(2);
        MessageRecord sent = records.stream().filter(r -> r.getClinicPatientId().equals(a.getId()))
                .findFirst().orElseThrow();
        assertThat(sent.getContent()).contains("消息测试甲").contains(LocalDate.now().toString());
        assertThat(sent.getPhone()).isEqualTo("138****1111");
        assertThat(sent.getStatus()).isEqualTo("SENT");
        assertThat(sent.getRemark()).contains("模拟发送");
        assertThat(sent.getBatchNo()).isNotBlank();

        MessageRecord failed = records.stream().filter(r -> r.getClinicPatientId().equals(b.getId()))
                .findFirst().orElseThrow();
        assertThat(failed.getStatus()).isEqualTo("FAILED");
        assertThat(failed.getRemark()).contains("未登记手机号");
        assertThat(records.get(0).getBatchNo()).isEqualTo(records.get(1).getBatchNo());
    }

    @Test
    @DisplayName("模板发送时场景/渠道必须匹配；参数缺失给出明确提示")
    void sendValidation() {
        ClinicPatient p = patient("消息测试丙", "13900002222");
        MessageTemplate sms = messageService.templates().stream()
                .filter(t -> "SMS".equals(t.getChannel()) && "BIRTHDAY".equals(t.getScene()))
                .findFirst().orElseThrow();

        assertThatThrownBy(() -> messageService.send(new SendCommand(List.of(p.getId()),
                "WECHAT", "BIRTHDAY", sms.getId(), null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不一致");

        assertThatThrownBy(() -> messageService.send(new SendCommand(List.of(), "SMS", "CUSTOM", null,
                "标题", "内容")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("接收患者");

        assertThatThrownBy(() -> messageService.send(new SendCommand(List.of(p.getId()), "SMS", "CUSTOM",
                null, null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能为空");
    }

    @Test
    @DisplayName("重发新增一条记录；站内信可标已读，短信不可")
    void resendAndRead() {
        ClinicPatient p = patient("消息测试丁", "13900003333");
        MessageRecord inapp = messageService.send(new SendCommand(List.of(p.getId()), "INAPP",
                "CUSTOM", null, "通知", "{patient}您好，这是一条站内通知。")).get(0);
        assertThat(inapp.getStatus()).isEqualTo("SENT");

        messageService.markRead(inapp.getId());
        assertThat(messageService.records(p.getId(), "INAPP", "READ", null, null, null)).hasSize(1);
        // 重复标已读是幂等的，不报错
        messageService.markRead(inapp.getId());
        assertThat(messageService.records(p.getId(), "INAPP", "READ", null, null, null)).hasSize(1);

        MessageRecord sms = messageService.send(new SendCommand(List.of(p.getId()), "SMS", "CUSTOM",
                null, "通知", "短信内容")).get(0);
        assertThatThrownBy(() -> messageService.markRead(sms.getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("站内信");

        MessageRecord resent = messageService.resend(sms.getId());
        assertThat(resent.getId()).isNotEqualTo(sms.getId());
        assertThat(resent.getContent()).isEqualTo("短信内容");
        assertThat(messageService.stats().monthSent()).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("按渠道与关键字筛选记录")
    void filterRecords() {
        ClinicPatient p = patient("筛选用例戊", "13900004444");
        messageService.send(new SendCommand(List.of(p.getId()), "WECHAT", "CUSTOM",
                null, "微信通知", "微信通道内容"));
        assertThat(messageService.records(null, "WECHAT", null, "微信通道", null, null)).hasSize(1);
        assertThat(messageService.records(null, "SMS", null, null, null, null)).isEmpty();
        assertThat(messageService.records(p.getId(), null, null, null, null, null))
                .extracting(MessageRecord::getChannel).containsOnly("WECHAT");
    }
}
