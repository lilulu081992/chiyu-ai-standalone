package com.chiyu;

import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dialogue.DialogueEngine;
import com.chiyu.dialogue.DialogueReply;
import com.chiyu.dialogue.DialogueState;
import com.chiyu.dialogue.Intent;
import com.chiyu.domain.CallSession;
import com.chiyu.domain.Doctor;
import com.chiyu.repository.CallSessionMapper;
import com.chiyu.repository.DoctorMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 对话主流程集成测试。
 * <p>
 * 覆盖 v2 方案里几条不能出错的行为：
 * <ul>
 *   <li>急诊必须立刻转人工，且不能被其他意图抢走</li>
 *   <li>价格只能来自 service_item，未知项目不编造</li>
 *   <li>手机号必须逐位复述确认后才允许落单</li>
 *   <li>完整预约链路能从开场走到预约成功</li>
 * </ul>
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class DialogueFlowTest {

    @Autowired
    private DialogueEngine dialogueEngine;

    @Autowired
    private CallSessionMapper sessionMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    private Long sessionId;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);

        // 注入一位每天都出诊的测试医生，让流程测试不再依赖"今天星期几"
        Doctor testDoctor = new Doctor();
        testDoctor.setId(9999L);
        testDoctor.setTenantId(1001L);
        testDoctor.setName("测试医生");
        testDoctor.setTitle("主治医师");
        testDoctor.setSpecialty("全科");
        testDoctor.setScheduleDays("1,2,3,4,5,6,7");
        testDoctor.setScheduleSlots("09:00,10:00,11:00,14:00,15:00,16:00");
        testDoctor.setStatus(1);
        doctorMapper.insert(testDoctor);

        CallSession session = new CallSession();
        session.setTenantId(1001L);
        session.setCallId("TEST-" + UUID.randomUUID().toString().substring(0, 8));
        session.setCallerMasked("139****5678");
        session.setDirection(1);
        session.setStatus("GREETING");
        session.setFallbackLevel("L1");
        session.setStartTime(LocalDateTime.now());
        session.setCreatedAt(LocalDateTime.now());
        sessionMapper.insert(session);
        sessionId = session.getId();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private DialogueReply say(String text) {
        return dialogueEngine.handle(sessionId, text);
    }

    // ------------------------------------------------------------------ 开场

    @Test
    @DisplayName("开场白包含录音告知与出口，缺一不可")
    void openingMustTellRecordingAndExit() {
        DialogueReply welcome = dialogueEngine.welcome(sessionMapper.selectById(sessionId));
        assertThat(welcome.reply()).contains("录音");
        assertThat(welcome.reply()).contains("转人工");
        assertThat(welcome.state()).isEqualTo(DialogueState.INTENT_DETECT);
    }

    // ------------------------------------------------------------------ 急诊

    @Test
    @DisplayName("急诊立刻转人工，且不做诊断性表述")
    void emergencyMustTransferImmediately() {
        DialogueReply reply = say("我牙疼得厉害，脸都肿了");

        assertThat(reply.intent()).isEqualTo(Intent.EMERGENCY);
        assertThat(reply.state()).isEqualTo(DialogueState.TRANSFERRED);
        assertThat(reply.needTransfer()).isTrue();
        // 不能给出任何诊断结论
        assertThat(reply.reply()).doesNotContain("应该是");
        assertThat(reply.reply()).doesNotContain("大概是");
        assertThat(reply.reply()).contains("转接");

        CallSession session = sessionMapper.selectById(sessionId);
        assertThat(session.getStatus()).isEqualTo("TRANSFERRED");
        assertThat(session.getTransferReason()).contains("急诊");
        assertThat(session.getSummary()).isNotNull();
    }

    @Test
    @DisplayName("急诊优先级高于预约，不会被预约流程吞掉")
    void emergencyBeatsBooking() {
        DialogueReply reply = say("我牙疼想预约一下");
        assertThat(reply.intent()).isEqualTo(Intent.EMERGENCY);
        assertThat(reply.needTransfer()).isTrue();
    }

    // ------------------------------------------------------------------ 价格

    @Test
    @DisplayName("价格必须来自结构化数据，且带面诊免责")
    void priceMustBeStructured() {
        DialogueReply reply = say("种植牙多少钱");
        assertThat(reply.intent()).isEqualTo(Intent.PRICE);
        assertThat(reply.source()).isEqualTo("STRUCTURED");
        assertThat(reply.reply()).contains("6800");
        assertThat(reply.reply()).contains("面诊");
    }

    @Test
    @DisplayName("价格区间完整时报出上下限")
    void priceShouldShowRange() {
        DialogueReply reply = say("洗牙多少钱");
        assertThat(reply.reply()).contains("298");
        assertThat(reply.reply()).contains("398");
    }

    @Test
    @DisplayName("未知项目不编造价格，转前台确认")
    void unknownItemMustNotHallucinate() {
        DialogueReply reply = say("表白贴多少钱");

        assertThat(reply.intent()).isEqualTo(Intent.PRICE);
        // 回复里不能出现任何数字价格
        assertThat(reply.reply()).doesNotContainPattern("\\d{3,}");
        assertThat(reply.reply()).contains("查不到");
    }

    // ------------------------------------------------------------------ 门店信息

    @Test
    @DisplayName("门店信息一次答完营业时间、地址与停车")
    void hoursAddressAnsweredFromStore() {
        DialogueReply reply = say("你们在哪，有停车位吗");
        assertThat(reply.intent()).isEqualTo(Intent.HOURS_ADDRESS);
        assertThat(reply.reply()).contains("建国门外大街");
        assertThat(reply.reply()).contains("营业时间");
        assertThat(reply.reply()).contains("停车");
    }

    // ------------------------------------------------------------------ 完整预约链路

    @Test
    @DisplayName("完整预约链路：项目→日期→时间→姓名→手机号→复述→落单")
    void fullBookingFlow() {
        // 1) 指定项目与医生
        DialogueReply r1 = say("我想约测试医生洗牙");
        assertThat(r1.intent()).isEqualTo(Intent.BOOK);
        assertThat(r1.state()).isEqualTo(DialogueState.SLOT_COLLECT);

        // 2) 日期
        DialogueReply r2 = say("明天");
        assertThat(r2.slots()).containsKey("DATE");
        assertThat(r2.state()).isEqualTo(DialogueState.SLOT_COLLECT);

        // 3) 时间
        DialogueReply r3 = say("10点");
        assertThat(r3.slots().get("TIME")).isEqualTo("10:00");

        // 4) 姓名
        DialogueReply r4 = say("我叫王芳");
        assertThat(r4.slots().get("NAME")).isEqualTo("王芳");

        // 5) 手机号 → 必须进入复述确认，而不是直接落单
        DialogueReply r5 = say("13912345678");
        assertThat(r5.state()).isEqualTo(DialogueState.PHONE_CONFIRM);
        assertThat(r5.reply()).contains("139 1234 5678");
        assertThat(r5.appointmentId()).isNull();

        // 6) 确认手机号 → 进入整体复述
        DialogueReply r6 = say("对");
        assertThat(r6.state()).isEqualTo(DialogueState.CONFIRM);
        assertThat(r6.appointmentId()).isNull();

        // 7) 最终确认 → 落单
        DialogueReply r7 = say("可以");
        assertThat(r7.state()).isEqualTo(DialogueState.EXECUTE);
        assertThat(r7.appointmentId()).isNotNull();
        assertThat(r7.reply()).contains("预约成功");

        CallSession session = sessionMapper.selectById(sessionId);
        assertThat(session.getAppointmentId()).isEqualTo(r7.appointmentId());
    }

    @Test
    @DisplayName("手机号说错可以重报，未确认前绝不落单")
    void wrongPhoneCanBeRetried() {
        say("我想约测试医生洗牙");
        say("明天");
        say("10点");
        say("我叫王芳");

        DialogueReply phone = say("13912345678");
        assertThat(phone.state()).isEqualTo(DialogueState.PHONE_CONFIRM);

        // 用户说号码不对
        DialogueReply retry = say("不对");
        assertThat(retry.state()).isEqualTo(DialogueState.SLOT_COLLECT);
        assertThat(retry.slots()).doesNotContainKey("PHONE");
        assertThat(retry.reply()).contains("手机号");

        // 重报号码
        DialogueReply again = say("13800001111");
        assertThat(again.state()).isEqualTo(DialogueState.PHONE_CONFIRM);
        assertThat(again.reply()).contains("138 0000 1111");
        assertThat(again.appointmentId()).isNull();
    }

    @Test
    @DisplayName("整体确认时说不要改，会回到槽位收集而不是硬落单")
    void rejectAtFinalConfirm() {
        say("我想约测试医生洗牙");
        say("明天");
        say("10点");
        say("我叫王芳");
        say("13912345678");
        say("对");

        DialogueReply change = say("不对，换个时间");
        assertThat(change.state()).isEqualTo(DialogueState.SLOT_COLLECT);
        assertThat(change.appointmentId()).isNull();
    }

    @Test
    @DisplayName("主动要求转人工，带上已收集摘要")
    void transferCarriesSummary() {
        say("我想约测试医生洗牙");
        say("明天");
        DialogueReply reply = say("转人工");

        assertThat(reply.intent()).isEqualTo(Intent.TRANSFER);
        assertThat(reply.needTransfer()).isTrue();

        CallSession session = sessionMapper.selectById(sessionId);
        assertThat(session.getSummary()).contains("诉求");
        assertThat(session.getSummary()).contains("日期");
    }

    @Test
    @DisplayName("无关内容不猜测，给出可用说法与转人工出口")
    void unknownGivesGuidance() {
        DialogueReply reply = say("嗯嗯");
        assertThat(reply.intent()).isEqualTo(Intent.UNKNOWN);
        assertThat(reply.reply()).contains("转人工");
        Map<String, String> slots = reply.slots();
        assertThat(slots).isEmpty();
    }
}
