package com.chiyu.dialogue;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.appointment.AppointmentService;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.CallSession;
import com.chiyu.domain.CallSlot;
import com.chiyu.domain.CallTurn;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.BookCommand;
import com.chiyu.fallback.FallbackService;
import com.chiyu.metering.MeteringService;
import com.chiyu.repository.CallSessionMapper;
import com.chiyu.repository.CallSlotMapper;
import com.chiyu.repository.CallTurnMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对话引擎 v2（规则驱动）。
 * <p>
 * 三条设计原则，与 v1 一致但执行得更严格：
 * <ol>
 *   <li><b>不产生幻觉</b>：价格、排班、门店信息全部查 {@link CatalogService}，本项目里没有任何
 *       由模型自由生成的数字。{@code source} 字段标记 STRUCTURED / RULE / FALLBACK 便于追溯。</li>
 *   <li><b>安全优先</b>：急诊词命中立刻转人工，不收集非必要槽位，也不做任何诊断性表述。</li>
 *   <li><b>一次只问一件事</b>：中老年客群一次问两个问题必然答漏，这是电话场景的硬约束。</li>
 * </ol>
 * 接真实 LLM 时替换 {@link #detectIntent(String)} 与 {@link #extractSlots} 即可，
 * 状态机与预约编排完全不用改。
 */
@Service
public class DialogueEngine {

    /** 预约必填槽位，顺序即提问顺序 */
    private static final List<SlotName> REQUIRED = List.of(
            SlotName.DATE, SlotName.TIME, SlotName.NAME, SlotName.PHONE);

    /** 开场告知语。合规、预期管理、录音授权三合一，必须在 3 秒内说完 */
    public static final String OPENING =
            "您好，齿语智能助手为您服务，本次通话会被录音。"
                    + "您是想咨询还是预约？也可以说「转人工」。";

    /** L2 降级时的固定话术 */
    public static final String FALLBACK_SCRIPT =
            "抱歉，这边系统刚刚有点问题，我马上帮您转接前台同事，请稍等。";

    private static final Pattern PHONE_PATTERN = Pattern.compile("1[3-9]\\d{9}");
    private static final Pattern NAME_PATTERN =
            Pattern.compile("(?:我叫|我是|免贵姓|姓)\\s*([\\u4e00-\\u9fa5]{1,4})");
    private static final Pattern TIME_PATTERN =
            Pattern.compile("(\\d{1,2})\\s*[:：点]\\s*(\\d{1,2})?");

    private static final String[] WEEK_CN = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    private static final String[] WEEK_CHAR = {"一", "二", "三", "四", "五", "六", "日"};

    private final CallSessionMapper sessionMapper;
    private final CallTurnMapper turnMapper;
    private final CallSlotMapper slotMapper;
    private final CatalogService catalogService;
    private final AppointmentService appointmentService;
    private final CallControlProvider callControl;
    private final FallbackService fallbackService;
    private final MeteringService meteringService;

    /** 本地知识库：结构化数据答不了的长尾问题走这里 */
    private final com.chiyu.kb.KbService kbService;

    /**
     * v26 可选的模型意图识别。为空时完全走原规则引擎，
     * 保证未配置模型或未装配实现的部署与既有单测行为不变。
     */
    private final DialogueIntentResolver intentResolver;

    /** 保留原有 9 参构造：纯单元测试与未启用模型时使用 */
    public DialogueEngine(CallSessionMapper sessionMapper,
                          CallTurnMapper turnMapper,
                          CallSlotMapper slotMapper,
                          CatalogService catalogService,
                          AppointmentService appointmentService,
                          CallControlProvider callControl,
                          FallbackService fallbackService,
                          MeteringService meteringService,
                          com.chiyu.kb.KbService kbService) {
        this(sessionMapper, turnMapper, slotMapper, catalogService, appointmentService,
                callControl, fallbackService, meteringService, kbService,
                java.util.Optional.<DialogueIntentResolver>empty());
    }

    /** 测试/显式装配用：直接传 resolver，null 表示不启用模型 */
    public DialogueEngine(CallSessionMapper sessionMapper,
                          CallTurnMapper turnMapper,
                          CallSlotMapper slotMapper,
                          CatalogService catalogService,
                          AppointmentService appointmentService,
                          CallControlProvider callControl,
                          FallbackService fallbackService,
                          MeteringService meteringService,
                          com.chiyu.kb.KbService kbService,
                          DialogueIntentResolver intentResolver) {
        this(sessionMapper, turnMapper, slotMapper, catalogService, appointmentService,
                callControl, fallbackService, meteringService, kbService,
                java.util.Optional.ofNullable(intentResolver));
    }

    /**
     * Spring 装配用 Optional：core 单独运行（未引入 admin 的模型实现）时没有该 bean，
     * 自动回落纯规则，不影响任何既有对话流程与测试。
     */
    @org.springframework.beans.factory.annotation.Autowired
    public DialogueEngine(CallSessionMapper sessionMapper,
                          CallTurnMapper turnMapper,
                          CallSlotMapper slotMapper,
                          CatalogService catalogService,
                          AppointmentService appointmentService,
                          CallControlProvider callControl,
                          FallbackService fallbackService,
                          MeteringService meteringService,
                          com.chiyu.kb.KbService kbService,
                          java.util.Optional<DialogueIntentResolver> intentResolver) {
        this.sessionMapper = sessionMapper;
        this.turnMapper = turnMapper;
        this.slotMapper = slotMapper;
        this.catalogService = catalogService;
        this.appointmentService = appointmentService;
        this.callControl = callControl;
        this.fallbackService = fallbackService;
        this.meteringService = meteringService;
        this.kbService = kbService;
        this.intentResolver = intentResolver == null ? null : intentResolver.orElse(null);
    }

    // ---------------------------------------------------------------- 主入口

    /** 新建会话时播报开场白 */
    public DialogueReply welcome(CallSession session) {
        updateSession(session.getId(), DialogueState.INTENT_DETECT, null);
        return new DialogueReply(OPENING, Intent.GREETING, DialogueState.INTENT_DETECT,
                Map.of(), null, "RULE", false);
    }

    public DialogueReply handle(Long sessionId, String userText) {
        Long tenantId = TenantContext.require();
        CallSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(404, "会话不存在");
        }

        Map<SlotName, SlotValue> slots = loadSlots(sessionId);
        DialogueState state = parseState(session.getStatus());
        String text = userText == null ? "" : userText.trim();

        long began = System.currentTimeMillis();
        int seq = nextSeq(sessionId);
        insertTurn(tenantId, sessionId, seq++, 1, text, null, null);

        DialogueReply reply = route(session, slots, state, text);

        int latency = (int) (System.currentTimeMillis() - began);
        insertTurnWithLatency(tenantId, sessionId, seq, 2, null,
                reply.intent().name(), reply.reply(), latency);
        return reply;
    }

    private DialogueReply route(CallSession session, Map<SlotName, SlotValue> slots,
                                DialogueState state, String text) {
        // L2 降级：依赖已熔断时不再尝试理解，直接固定话术转人工
        if (fallbackService.shouldUseFixedScript()) {
            return fallbackTransfer(session, slots, "系统降级，固定话术转人工");
        }

        if (state == DialogueState.PHONE_CONFIRM) {
            return handlePhoneConfirm(session, slots, text);
        }
        if (state == DialogueState.CONFIRM) {
            return handleFinalConfirm(session, slots, text);
        }
        if (text.isEmpty()) {
            return new DialogueReply(OPENING, Intent.GREETING, DialogueState.INTENT_DETECT,
                    snapshot(slots), null, "RULE", false);
        }

        IntentDetection detection = detectWithSource(text);
        Intent intent = detection.intent();
        boolean changed = extractSlots(session, slots, text);

        // 安全优先：急诊一律立刻转人工，不做任何诊断性表述
        if (intent == Intent.EMERGENCY) {
            return emergencyTransfer(session, slots, text);
        }
        if (intent == Intent.TRANSFER) {
            return transferToHuman(session, slots, text, "用户主动要求转人工");
        }

        DialogueReply reply = switch (intent) {
            case PRICE -> answerPrice(session, slots, text);
            case HOURS_ADDRESS -> answerHoursAddress(session, slots);
            case SCHEDULE -> answerSchedule(session, slots, text);
            case BOOK -> advanceBooking(session, slots, text);
            default -> {
                // 先查本地知识库：结构化数据答不了的问题（医保/术后护理/就诊须知）在长尾里
                com.chiyu.kb.KbService.KbReply kb = kbService.answer(text);
                if (kb.hit()) {
                    yield kbAnswer(session, slots, kb);
                }
                if (changed) {
                    yield advanceBooking(session, slots, text);
                }
                yield unknown(session, slots);
            }
        };
        // 模型只决定"分到哪个意图"，答案仍由固定方法查库产出；此处仅标记来源便于审计
        if ("LLM".equals(detection.source()) && !"FALLBACK".equals(reply.source())) {
            reply = new DialogueReply(reply.reply(), reply.intent(), reply.state(),
                    reply.slots(), reply.appointmentId(), "LLM", reply.needTransfer());
        }
        return reply;
    }

    // ---------------------------------------------------------------- 五个业务意图

    /** 门店信息：营业时间、地址、停车一次答完 */
    private DialogueReply answerHoursAddress(CallSession session, Map<SlotName, SlotValue> slots) {
        Tenant store = catalogService.currentStore();
        StringBuilder sb = new StringBuilder();
        sb.append("我们").append(store.getName()).append("，");
        if (notBlank(store.getBusinessHours())) {
            sb.append("营业时间是").append(store.getBusinessHours()).append("。");
        }
        if (notBlank(store.getAddress())) {
            sb.append("地址在").append(store.getAddress()).append("。");
        }
        if (notBlank(store.getParking())) {
            sb.append("停车方面，").append(store.getParking()).append("。");
        }
        sb.append("需要我帮您约个时间过来吗？");
        return new DialogueReply(sb.toString(), Intent.HOURS_ADDRESS,
                DialogueState.INTENT_DETECT, snapshot(slots), null, "STRUCTURED", false);
    }

    /**
     * 价格咨询。三条硬约束：
     * 只查 service_item；必须带"以到院检查为准"；匹配不到项目不猜。
     * <p>
     * v4 补一条回落：结构化价目表匹配不到时，先查本地知识库再决定。
     * 因为"隐适美""瓷贴面"这类长尾项目常常只在知识库里写了说明而没有进价目表，
     * 以前直接说"查不到"，等于把运营辛苦写的话术浪费了。
     * 注意：知识库答案仍需通过金额守卫，报错价的风险依然被挡住。
     */
    private DialogueReply answerPrice(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        Optional<ServiceItem> hit = catalogService.matchService(text);

        if (hit.isEmpty()) {
            com.chiyu.kb.KbService.KbReply kb = kbService.answer(text);
            if (kb.hit()) {
                return kbAnswer(session, slots, kb);
            }
            return new DialogueReply(
                    "您说的这个项目，我这边查不到准确价格，不能随便报给您。"
                            + "我帮您转前台同事确认，好吗？也可以直接说「转人工」。",
                    Intent.PRICE, DialogueState.INTENT_DETECT, snapshot(slots), null, "STRUCTURED", false);
        }

        ServiceItem item = hit.get();
        put(session, slots, SlotName.SERVICE, item.getName(), String.valueOf(item.getId()));

        String price = priceText(item);
        return new DialogueReply(
                "我们" + item.getName() + "的价格是" + price + "。"
                        + "具体方案要医生面诊后确定，我可以帮您约个时间过来看看，需要吗？",
                Intent.PRICE, DialogueState.INTENT_DETECT, snapshot(slots), null, "STRUCTURED", false);
    }

    private String priceText(ServiceItem item) {
        String unit = item.getPriceUnit() == null || item.getPriceUnit().isBlank()
                ? "" : "/" + item.getPriceUnit();
        String min = plain(item.getPriceMin());
        String max = plain(item.getPriceMax());
        if (min == null && max == null) {
            return "到店咨询";
        }
        if (min != null && max != null && !min.equals(max)) {
            return min + "–" + max + " 元" + unit;
        }
        String single = min != null ? min : max;
        return single + " 元" + unit;
    }

    /** 去掉价格末尾的 0，避免说出 "6800.00 元" */
    private String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    /** 医生与出诊时间 */
    private DialogueReply answerSchedule(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        List<Doctor> doctors = catalogService.listDoctors();
        if (doctors.isEmpty()) {
            return new DialogueReply("我们医生信息正在更新，我帮您转前台确认出诊时间，好吗？",
                    Intent.SCHEDULE, DialogueState.INTENT_DETECT, snapshot(slots), null, "STRUCTURED", false);
        }

        Optional<Doctor> named = doctors.stream()
                .filter(d -> text.contains(d.getName()))
                .findFirst();
        if (named.isPresent()) {
            Doctor d = named.get();
            put(session, slots, SlotName.DOCTOR, d.getName(), String.valueOf(d.getId()));
            return new DialogueReply(
                    d.getName() + "是" + d.getTitle() + "，擅长" + d.getSpecialty() + "，"
                            + "出诊时间是" + daysText(d) + "。需要我帮您约这位医生吗？",
                    Intent.SCHEDULE, DialogueState.INTENT_DETECT, snapshot(slots), null, "STRUCTURED", false);
        }

        StringBuilder sb = new StringBuilder("我们这几位医生：");
        for (Doctor d : doctors) {
            sb.append(d.getName()).append("（").append(d.getSpecialty()).append("，")
                    .append(daysText(d)).append("）、");
        }
        sb.setLength(sb.length() - 1);
        sb.append("。您想约哪一位？没有指定的话我帮您安排最合适的。");
        return new DialogueReply(sb.toString(), Intent.SCHEDULE,
                DialogueState.INTENT_DETECT, snapshot(slots), null, "STRUCTURED", false);
    }

    private String daysText(Doctor d) {
        if (d.getScheduleDays() == null || d.getScheduleDays().isBlank()) {
            return "每天";
        }
        List<String> days = new ArrayList<>();
        for (String part : d.getScheduleDays().split(",")) {
            try {
                int iso = Integer.parseInt(part.trim());
                if (iso >= 1 && iso <= 7) {
                    days.add("周" + WEEK_CHAR[iso - 1]);
                }
            } catch (NumberFormatException ignored) {
                // 非法排班值直接跳过，不让脏数据说给患者听
            }
        }
        return days.isEmpty() ? "每天" : String.join("、", days);
    }

    // ---------------------------------------------------------------- 预约推进

    private DialogueReply advanceBooking(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        // 未指定医生时按项目自动分配，减少追问轮次
        if (!slots.containsKey(SlotName.DOCTOR)) {
            ServiceItem item = serviceById(slots.get(SlotName.SERVICE));
            Doctor assigned = catalogService.pickDoctorFor(item);
            if (assigned != null) {
                put(session, slots, SlotName.DOCTOR, assigned.getName(), String.valueOf(assigned.getId()));
            }
        }

        List<SlotName> missing = missingSlots(slots);
        if (!missing.isEmpty()) {
            updateSession(session.getId(), DialogueState.SLOT_COLLECT, Intent.BOOK);
            return new DialogueReply(askFor(missing.get(0), slots), Intent.BOOK,
                    DialogueState.SLOT_COLLECT, snapshot(slots), null, "RULE", false);
        }

        // 手机号已收到但未确认：先逐位复述，这是电话场景最大的错源
        if (!isConfirmed(session.getId(), SlotName.PHONE)) {
            updateSession(session.getId(), DialogueState.PHONE_CONFIRM, Intent.BOOK);
            return new DialogueReply(
                    "我确认一下您的手机号，" + readDigits(slots.get(SlotName.PHONE).normalized())
                            + "，对吗？",
                    Intent.BOOK, DialogueState.PHONE_CONFIRM, snapshot(slots), null, "RULE", false);
        }

        updateSession(session.getId(), DialogueState.CONFIRM, Intent.BOOK);
        return new DialogueReply(finalSummary(slots), Intent.BOOK,
                DialogueState.CONFIRM, snapshot(slots), null, "RULE", false);
    }

    private DialogueReply handlePhoneConfirm(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        // 先说"不对"再说"对"：'不对'同时含否定与肯定词，必须先判否定
        if (isNegative(text)) {
            deleteSlot(session.getId(), SlotName.PHONE);
            slots.remove(SlotName.PHONE);
            updateSession(session.getId(), DialogueState.SLOT_COLLECT, Intent.BOOK);
            return new DialogueReply("好的，麻烦您再报一遍手机号，我重新记一下。",
                    Intent.BOOK, DialogueState.SLOT_COLLECT, snapshot(slots), null, "RULE", false);
        }
        if (isAffirmative(text)) {
            confirmSlot(session.getId(), SlotName.PHONE);
            return advanceBooking(session, slots, text);
        }
        // 用户直接重报了号码
        extractSlots(session, slots, text);
        if (slots.containsKey(SlotName.PHONE)) {
            return advanceBooking(session, slots, text);
        }
        return new DialogueReply("您说「对」或者「不对」就行，我确认一下号码。",
                Intent.BOOK, DialogueState.PHONE_CONFIRM, snapshot(slots), null, "RULE", false);
    }

    private DialogueReply handleFinalConfirm(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        if (isNegative(text)) {
            updateSession(session.getId(), DialogueState.SLOT_COLLECT, Intent.BOOK);
            return new DialogueReply("好的，您想改哪一项？时间、医生，还是换个人接电话都可以。",
                    Intent.BOOK, DialogueState.SLOT_COLLECT, snapshot(slots), null, "RULE", false);
        }
        if (isAffirmative(text)) {
            return doExecute(session, slots);
        }
        // 没说清就重报一遍，不猜
        return new DialogueReply(finalSummary(slots) + "如果没问题，您说「可以」就行。",
                Intent.BOOK, DialogueState.CONFIRM, snapshot(slots), null, "RULE", false);
    }

    private DialogueReply doExecute(CallSession session, Map<SlotName, SlotValue> slots) {
        try {
            Doctor doctor = catalogService.doctorById(
                    Long.parseLong(slots.get(SlotName.DOCTOR).normalized()));
            LocalDate date = LocalDate.parse(slots.get(SlotName.DATE).normalized());
            String time = slots.get(SlotName.TIME).normalized();
            ServiceItem item = serviceById(slots.get(SlotName.SERVICE));

            Appointment appt = appointmentService.book(new BookCommand(
                    session.getId(),
                    doctor == null ? null : doctor.getId(),
                    item == null ? null : item.getId(),
                    date,
                    time,
                    slots.get(SlotName.NAME).raw(),
                    slots.get(SlotName.PHONE).normalized()));

            confirmSlot(session.getId(), SlotName.DATE);
            confirmSlot(session.getId(), SlotName.TIME);

            sessionMapper.update(null, new LambdaUpdateWrapper<CallSession>()
                    .eq(CallSession::getId, session.getId())
                    .set(CallSession::getStatus, DialogueState.EXECUTE.name())
                    .set(CallSession::getAppointmentId, appt.getId())
                    .set(CallSession::getIntentPrimary, Intent.BOOK.name()));

            return new DialogueReply(
                    slots.get(SlotName.NAME).raw() + "您好，预约成功了。"
                            + formatDate(date) + " " + time + "，"
                            + (item == null ? "" : item.getName() + "，")
                            + "到店前我们会再提醒您一次。还有其他需要帮您的吗？",
                    Intent.BOOK, DialogueState.EXECUTE, snapshot(slots), appt.getId(), "STRUCTURED", false);
        } catch (BizException e) {
            updateSession(session.getId(), DialogueState.SLOT_COLLECT, Intent.BOOK);
            return new DialogueReply("抱歉，" + e.getMessage() + "。您看换个时间可以吗？",
                    Intent.BOOK, DialogueState.SLOT_COLLECT, snapshot(slots), null, "STRUCTURED", false);
        } catch (NumberFormatException e) {
            throw new BizException("槽位数据异常，无法落单");
        }
    }

    private String finalSummary(Map<SlotName, SlotValue> slots) {
        StringBuilder sb = new StringBuilder("为您确认一下：");
        ServiceItem item = serviceById(slots.get(SlotName.SERVICE));
        if (item != null) {
            sb.append(item.getName()).append("，");
        }
        if (slots.containsKey(SlotName.DOCTOR)) {
            sb.append(slots.get(SlotName.DOCTOR).raw()).append("，");
        }
        sb.append(formatDate(LocalDate.parse(slots.get(SlotName.DATE).normalized())))
                .append(" ").append(slots.get(SlotName.TIME).normalized()).append("，")
                .append(slots.get(SlotName.NAME).raw()).append("。");
        return sb.toString();
    }

    // ---------------------------------------------------------------- 转人工

    private DialogueReply emergencyTransfer(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        String summary = buildSummary(slots, text + "（疑似急诊，需医生立即判断）");
        callControl.transferToHuman(session.getId(), summary);
        sessionMapper.update(null, new LambdaUpdateWrapper<CallSession>()
                .eq(CallSession::getId, session.getId())
                .set(CallSession::getStatus, DialogueState.TRANSFERRED.name())
                .set(CallSession::getIntentPrimary, Intent.EMERGENCY.name())
                .set(CallSession::getTransferReason, "疑似急诊")
                .set(CallSession::getSummary, summary));
        meteringService.onTransfer(TenantContext.require());

        return new DialogueReply(
                "这个情况得让医生马上看一下，我不能替代医生判断。"
                        + "我现在就帮您转接值班同事，您的情况我已经同步过去了，不用再重复说一遍。",
                Intent.EMERGENCY, DialogueState.TRANSFERRED, snapshot(slots), null, "RULE", true);
    }

    private DialogueReply transferToHuman(CallSession session, Map<SlotName, SlotValue> slots,
                                          String text, String reason) {
        String summary = buildSummary(slots, text);
        callControl.transferToHuman(session.getId(), summary);
        sessionMapper.update(null, new LambdaUpdateWrapper<CallSession>()
                .eq(CallSession::getId, session.getId())
                .set(CallSession::getStatus, DialogueState.TRANSFERRED.name())
                .set(CallSession::getTransferReason, reason)
                .set(CallSession::getSummary, summary));
        meteringService.onTransfer(TenantContext.require());

        return new DialogueReply("好的，我这就帮您转接前台同事，请稍等。",
                Intent.TRANSFER, DialogueState.TRANSFERRED, snapshot(slots), null, "RULE", true);
    }

    private DialogueReply fallbackTransfer(CallSession session, Map<SlotName, SlotValue> slots, String reason) {
        String summary = buildSummary(slots, reason);
        callControl.transferToHuman(session.getId(), summary);
        sessionMapper.update(null, new LambdaUpdateWrapper<CallSession>()
                .eq(CallSession::getId, session.getId())
                .set(CallSession::getStatus, DialogueState.TRANSFERRED.name())
                .set(CallSession::getFallbackLevel, "L2")
                .set(CallSession::getTransferReason, reason)
                .set(CallSession::getSummary, summary));
        meteringService.onTransfer(TenantContext.require());

        return new DialogueReply(FALLBACK_SCRIPT, Intent.TRANSFER,
                DialogueState.TRANSFERRED, snapshot(slots), null, "FALLBACK", true);
    }

    /** 转人工摘要：让前台不用重复问一遍，这是满意度的大头 */
    private String buildSummary(Map<SlotName, SlotValue> slots, String demand) {
        StringBuilder sb = new StringBuilder();
        sb.append("诉求：").append(demand).append("；");
        if (slots.containsKey(SlotName.SERVICE)) {
            sb.append("项目：").append(slots.get(SlotName.SERVICE).raw()).append("；");
        }
        if (slots.containsKey(SlotName.DATE)) {
            sb.append("日期：").append(slots.get(SlotName.DATE).raw()).append("；");
        }
        if (slots.containsKey(SlotName.TIME)) {
            sb.append("时间：").append(slots.get(SlotName.TIME).raw()).append("；");
        }
        if (slots.containsKey(SlotName.NAME)) {
            sb.append("称呼：").append(slots.get(SlotName.NAME).raw()).append("；");
        }
        if (slots.containsKey(SlotName.PHONE)) {
            sb.append("手机尾号：").append(last4(slots.get(SlotName.PHONE).normalized()));
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- 意图识别

    /** 意图 + 来源，来源用于审计与排查，不参与业务流程 */
    private record IntentDetection(Intent intent, String source) {
    }

    /**
     * 保留原签名给单元测试与内部调用；行为与 v2 一致。
     */
    Intent detectIntent(String text) {
        return detectWithSource(text).intent();
    }

    /**
     * v26 意图识别优先级：
     * 1. 转人工 / 急诊关键词由代码硬守卫，<b>模型无权覆盖</b>（安全红线）；
     * 2. 关键词守卫未命中时，才让模型在 4 个业务意图里分类；
     * 3. 模型不可用 / 置信度不足 / 输出越界，静默回落原规则引擎。
     *
     * 无论哪条路径，价格、排班、门店信息仍由固定方法查库产出，模型不生成任何数字。
     */
    private IntentDetection detectWithSource(String text) {
        if (text == null || text.isBlank()) {
            return new IntentDetection(Intent.GREETING, "RULE");
        }
        if (containsAny(text, "转人工", "人工", "真人", "找个人", "前台")) {
            return new IntentDetection(Intent.TRANSFER, "RULE");
        }
        if (containsAny(text, "疼", "痛", "出血", "流血", "肿", "断", "摔", "外伤", "松动", "裂")) {
            return new IntentDetection(Intent.EMERGENCY, "RULE");
        }
        if (intentResolver != null) {
            String fromModel = intentResolver.resolve(text);
            Intent parsed = parseIntent(fromModel);
            if (parsed == Intent.PRICE || parsed == Intent.HOURS_ADDRESS
                    || parsed == Intent.SCHEDULE || parsed == Intent.BOOK) {
                return new IntentDetection(parsed, "LLM");
            }
        }
        return new IntentDetection(detectByRule(text), "RULE");
    }

    private Intent parseIntent(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (Intent i : Intent.values()) {
            if (i.name().equalsIgnoreCase(name.trim())) {
                return i;
            }
        }
        return null;
    }

    /** 原规则识别：关键词顺序即优先级。模型未启用或不采信时使用 */
    private Intent detectByRule(String text) {
        if (text == null || text.isBlank()) {
            return Intent.GREETING;
        }
        if (containsAny(text, "转人工", "人工", "真人", "找个人", "前台")) {
            return Intent.TRANSFER;
        }
        if (containsAny(text, "疼", "痛", "出血", "流血", "肿", "断", "摔", "外伤", "松动", "裂")) {
            return Intent.EMERGENCY;
        }
        if (containsAny(text, "多少钱", "价格", "费用", "贵", "报价", "几块", "要多少")) {
            return Intent.PRICE;
        }
        if (containsAny(text, "预约", "挂号", "想约", "约个", "约一下", "看牙", "就诊", "订", "约")) {
            return Intent.BOOK;
        }
        if (containsAny(text, "医生", "主任", "专家", "出诊", "排班")) {
            return Intent.SCHEDULE;
        }
        if (containsAny(text, "几点", "营业", "开门", "关门", "上班", "下班",
                "地址", "在哪", "怎么走", "停车", "位置", "地铁", "休息")) {
            return Intent.HOURS_ADDRESS;
        }
        return Intent.UNKNOWN;
    }

    // ---------------------------------------------------------------- 槽位抽取

    /** 抽取槽位并落库，返回是否抽到新槽位 */
    private boolean extractSlots(CallSession session, Map<SlotName, SlotValue> slots, String text) {
        boolean changed = false;

        Matcher phone = PHONE_PATTERN.matcher(text.replaceAll("[\\s\\-]", ""));
        if (phone.find()) {
            String v = phone.group();
            if (!slots.containsKey(SlotName.PHONE) || !v.equals(slots.get(SlotName.PHONE).normalized())) {
                put(session, slots, SlotName.PHONE, v, v);
                resetConfirmed(session.getId(), SlotName.PHONE);
                changed = true;
            }
        }

        Matcher name = NAME_PATTERN.matcher(text);
        if (name.find()) {
            String v = name.group(1);
            if (v.length() >= 2) {
                put(session, slots, SlotName.NAME, v, v);
                changed = true;
            }
        }

        LocalDate date = parseDate(text);
        if (date != null) {
            put(session, slots, SlotName.DATE, dateWord(date), date.toString());
            changed = true;
            // 换日期后，原来的时间可能不再可约，清掉重问
            if (slots.containsKey(SlotName.TIME) && !isConfirmed(session.getId(), SlotName.TIME)) {
                deleteSlot(session.getId(), SlotName.TIME);
                slots.remove(SlotName.TIME);
            }
        }

        String explicit = parseExplicitTime(text);
        String vague = explicit == null && containsAny(text, "上午", "下午", "早上", "中午", "晚上")
                ? vagueTime(text) : null;

        if (explicit != null) {
            put(session, slots, SlotName.TIME, explicit, explicit);
            changed = true;
        } else if (vague != null) {
            LocalDate target = date != null ? date
                    : (slots.containsKey(SlotName.DATE)
                    ? LocalDate.parse(slots.get(SlotName.DATE).normalized()) : null);
            Doctor doctor = slots.containsKey(SlotName.DOCTOR)
                    ? catalogService.doctorById(Long.parseLong(slots.get(SlotName.DOCTOR).normalized()))
                    : null;
            String resolved = firstFreeInPeriod(doctor, target, vague);
            if (resolved != null) {
                put(session, slots, SlotName.TIME, vague, resolved);
                changed = true;
            }
        }

        ServiceItem service = catalogService.matchService(text).orElse(null);
        if (service != null) {
            put(session, slots, SlotName.SERVICE, service.getName(), String.valueOf(service.getId()));
            changed = true;
        }

        for (Doctor d : catalogService.listDoctors()) {
            if (text.contains(d.getName())) {
                put(session, slots, SlotName.DOCTOR, d.getName(), String.valueOf(d.getId()));
                changed = true;
                break;
            }
        }

        return changed;
    }

    // ---------------------------------------------------------------- 提问

    private String askFor(SlotName slot, Map<SlotName, SlotValue> slots) {
        return switch (slot) {
            case DATE -> "好的，您想约哪天？今天 " + formatDate(LocalDate.now())
                    + "、明天 " + formatDate(LocalDate.now().plusDays(1))
                    + "，或者说周几都可以。";
            case TIME -> timeQuestion(slots);
            case NAME -> "请问怎么称呼您？";
            case PHONE -> "麻烦留一下您的手机号，方便医生排期后联系您。";
            case DOCTOR -> "您有指定的医生吗？没有的话我帮您安排最合适的一位。";
            default -> "还需要补充一点信息，方便我帮您安排吗？";
        };
    }

    /** 给 2–3 个具体时段，比问"您几点方便"有效得多 */
    private String timeQuestion(Map<SlotName, SlotValue> slots) {
        Doctor doctor = slots.containsKey(SlotName.DOCTOR)
                ? catalogService.doctorById(Long.parseLong(slots.get(SlotName.DOCTOR).normalized()))
                : null;
        LocalDate date = slots.containsKey(SlotName.DATE)
                ? LocalDate.parse(slots.get(SlotName.DATE).normalized()) : null;

        List<String> free = catalogService.availableSlots(doctor, date);
        if (free.isEmpty()) {
            return "这天暂时没有空位了，您看换一天可以吗？或者我帮您转前台协调。";
        }
        List<String> show = free.subList(0, Math.min(3, free.size()));
        return formatDate(date) + whoName(doctor) + "还有 " + String.join("、", show)
                + " 可以约，您想选哪个时间？";
    }

    /** 称呼避免叠字：李主任不再加"医生"，王芳这类无职称的才补 */
    private String whoName(Doctor doctor) {
        if (doctor == null) {
            return "";
        }
        String name = doctor.getName();
        boolean titled = name.endsWith("医生") || name.endsWith("大夫")
                || name.endsWith("主任") || name.endsWith("医师") || name.endsWith("院长");
        return titled ? name : name + "医生";
    }

    // ---------------------------------------------------------------- 工具

    private ServiceItem serviceById(SlotValue v) {
        if (v == null) {
            return null;
        }
        try {
            return catalogService.listServices().stream()
                    .filter(s -> s.getId().equals(Long.parseLong(v.normalized())))
                    .findFirst().orElse(null);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private List<SlotName> missingSlots(Map<SlotName, SlotValue> slots) {
        List<SlotName> missing = new ArrayList<>();
        for (SlotName n : REQUIRED) {
            if (!slots.containsKey(n)) {
                missing.add(n);
            }
        }
        return missing;
    }

    private LocalDate parseDate(String text) {
        LocalDate today = LocalDate.now();
        if (text.contains("大后天")) {
            return today.plusDays(3);
        }
        if (text.contains("后天")) {
            return today.plusDays(2);
        }
        if (text.contains("明天") || text.contains("明日")) {
            return today.plusDays(1);
        }
        if (text.contains("今天") || text.contains("今日")) {
            return today;
        }
        for (int i = 0; i < 7; i++) {
            if (text.contains(WEEK_CN[i]) || text.contains("星期" + WEEK_CHAR[i])) {
                return nextWeekday(today, i + 1);
            }
        }
        return null;
    }

    private LocalDate nextWeekday(LocalDate from, int targetIso) {
        int cur = from.getDayOfWeek().getValue();
        int delta = (targetIso - cur + 7) % 7;
        return from.plusDays(delta);
    }

    private String dateWord(LocalDate d) {
        long diff = d.toEpochDay() - LocalDate.now().toEpochDay();
        if (diff == 0) {
            return "今天";
        }
        if (diff == 1) {
            return "明天";
        }
        if (diff == 2) {
            return "后天";
        }
        if (diff == 3) {
            return "大后天";
        }
        return "周" + WEEK_CHAR[d.getDayOfWeek().getValue() - 1];
    }

    private String parseExplicitTime(String text) {
        Matcher m = TIME_PATTERN.matcher(text);
        if (m.find()) {
            int h = Integer.parseInt(m.group(1));
            int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            if (h >= 0 && h <= 23 && min >= 0 && min <= 59) {
                return String.format("%02d:%02d", h, min);
            }
        }
        return null;
    }

    private String vagueTime(String text) {
        if (text.contains("下午") || text.contains("晚上")) {
            return "下午";
        }
        if (text.contains("中午")) {
            return "中午";
        }
        return "上午";
    }

    private String firstFreeInPeriod(Doctor doctor, LocalDate date, String period) {
        boolean afternoon = period.startsWith("下午") || period.startsWith("晚上");
        return catalogService.availableSlots(doctor, date).stream()
                .filter(s -> afternoon ? s.compareTo("12:00") >= 0 : s.compareTo("12:00") < 0)
                .findFirst()
                .orElse(null);
    }

    /**
     * 知识库命中后的应答。
     * <p>
     * 只做两件事：把答案播出去、给一个明确的下一步。不追加"可能是/应该是"这类模糊表述——
     * 知识库答案本身就是运营审过的话术，画蛇添足反而降低可信度。
     */
    private DialogueReply kbAnswer(CallSession session, Map<SlotName, SlotValue> slots,
                                   com.chiyu.kb.KbService.KbReply kb) {
        updateSession(session.getId(), DialogueState.INTENT_DETECT, Intent.UNKNOWN);
        String reply = kb.answer().trim();
        if (!reply.endsWith("。") && !reply.endsWith("！") && !reply.endsWith("？")) {
            reply = reply + "。";
        }
        reply = reply + "还有其他想了解的，或者需要我帮您约个时间吗？";
        return new DialogueReply(reply, Intent.UNKNOWN, DialogueState.INTENT_DETECT,
                snapshot(slots), null, "KB", false);
    }

    private DialogueReply unknown(CallSession session, Map<SlotName, SlotValue> slots) {
        updateSession(session.getId(), DialogueState.INTENT_DETECT, Intent.UNKNOWN);
        return new DialogueReply(
                "抱歉，这句我没听清。您可以说「种植牙多少钱」「我想约周三洗牙」或者「你们在哪」。"
                        + "也可以说「转人工」，我马上帮您转接。",
                Intent.UNKNOWN, DialogueState.INTENT_DETECT, snapshot(slots), null, "RULE", false);
    }

    private boolean isAffirmative(String text) {
        return containsAny(text, "好", "可以", "行", "对", "没问题", "确认", "嗯", "是", "没错");
    }

    private boolean isNegative(String text) {
        return containsAny(text, "不对", "不", "改", "换", "别", "错");
    }

    private boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /** 手机号按 3-4-4 分段读，比连读 11 位更容易听清 */
    private String readDigits(String phone) {
        if (phone == null || phone.length() != 11) {
            return phone;
        }
        return phone.substring(0, 3) + " " + phone.substring(3, 7) + " " + phone.substring(7);
    }

    private String last4(String phone) {
        return phone == null || phone.length() < 4 ? "" : phone.substring(phone.length() - 4);
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private String formatDate(LocalDate d) {
        return d.getMonthValue() + "月" + d.getDayOfMonth() + "日";
    }

    private Map<String, String> snapshot(Map<SlotName, SlotValue> slots) {
        Map<String, String> m = new LinkedHashMap<>();
        slots.forEach((k, v) -> m.put(k.name(), v.normalized()));
        return m;
    }

    // ---------------------------------------------------------------- 持久化

    private Map<SlotName, SlotValue> loadSlots(Long sessionId) {
        Map<SlotName, SlotValue> map = new LinkedHashMap<>();
        List<CallSlot> rows = slotMapper.selectList(
                new LambdaQueryWrapper<CallSlot>().eq(CallSlot::getSessionId, sessionId));
        for (CallSlot row : rows) {
            SlotName n = SlotName.of(row.getSlotName());
            if (n != null) {
                map.put(n, new SlotValue(row.getSlotValue(), row.getNormalizedValue()));
            }
        }
        return map;
    }

    private void put(CallSession session, Map<SlotName, SlotValue> slots,
                     SlotName name, String raw, String normalized) {
        slots.put(name, new SlotValue(raw, normalized));
        saveSlot(session.getId(), name, raw, normalized);
    }

    private void saveSlot(Long sessionId, SlotName name, String raw, String normalized) {
        CallSlot existing = slotMapper.selectOne(
                new LambdaQueryWrapper<CallSlot>()
                        .eq(CallSlot::getSessionId, sessionId)
                        .eq(CallSlot::getSlotName, name.name()));
        if (existing == null) {
            CallSlot row = new CallSlot();
            row.setTenantId(TenantContext.require());
            row.setSessionId(sessionId);
            row.setSlotName(name.name());
            row.setSlotValue(raw);
            row.setNormalizedValue(normalized);
            row.setConfirmed(0);
            row.setUpdatedAt(LocalDateTime.now());
            slotMapper.insert(row);
        } else {
            existing.setSlotValue(raw);
            existing.setNormalizedValue(normalized);
            existing.setUpdatedAt(LocalDateTime.now());
            slotMapper.updateById(existing);
        }
    }

    private boolean isConfirmed(Long sessionId, SlotName name) {
        CallSlot row = slotMapper.selectOne(
                new LambdaQueryWrapper<CallSlot>()
                        .eq(CallSlot::getSessionId, sessionId)
                        .eq(CallSlot::getSlotName, name.name()));
        return row != null && row.getConfirmed() != null && row.getConfirmed() == 1;
    }

    private void confirmSlot(Long sessionId, SlotName name) {
        slotMapper.update(null, new LambdaUpdateWrapper<CallSlot>()
                .eq(CallSlot::getSessionId, sessionId)
                .eq(CallSlot::getSlotName, name.name())
                .set(CallSlot::getConfirmed, 1)
                .set(CallSlot::getUpdatedAt, LocalDateTime.now()));
    }

    private void resetConfirmed(Long sessionId, SlotName name) {
        slotMapper.update(null, new LambdaUpdateWrapper<CallSlot>()
                .eq(CallSlot::getSessionId, sessionId)
                .eq(CallSlot::getSlotName, name.name())
                .set(CallSlot::getConfirmed, 0)
                .set(CallSlot::getUpdatedAt, LocalDateTime.now()));
    }

    private void deleteSlot(Long sessionId, SlotName name) {
        slotMapper.delete(new LambdaQueryWrapper<CallSlot>()
                .eq(CallSlot::getSessionId, sessionId)
                .eq(CallSlot::getSlotName, name.name()));
    }

    private int nextSeq(Long sessionId) {
        Long c = turnMapper.selectCount(
                new LambdaQueryWrapper<CallTurn>().eq(CallTurn::getSessionId, sessionId));
        return (c == null ? 0 : c.intValue()) + 1;
    }

    private void insertTurn(Long tenantId, Long sessionId, int seq, int role,
                            String asrText, String intent, String ttsText) {
        insertTurnWithLatency(tenantId, sessionId, seq, role, asrText, intent, ttsText, 0);
    }

    private void insertTurnWithLatency(Long tenantId, Long sessionId, int seq, int role,
                                       String text, String intent, String ttsText, int latencyMs) {
        CallTurn turn = new CallTurn();
        turn.setTenantId(tenantId);
        turn.setSessionId(sessionId);
        turn.setSeq(seq);
        turn.setRole(role);
        if (role == 1) {
            turn.setAsrText(text);
        } else {
            turn.setIntent(intent);
            turn.setTtsText(text);
            turn.setReplySource("RULE");
        }
        turn.setLatencyMs(latencyMs);
        turn.setCreatedAt(LocalDateTime.now());
        turnMapper.insert(turn);
    }

    private DialogueState parseState(String status) {
        if (status == null || status.isBlank()) {
            return DialogueState.GREETING;
        }
        for (DialogueState s : DialogueState.values()) {
            if (s.name().equals(status)) {
                return s;
            }
        }
        return DialogueState.INTENT_DETECT;
    }

    private void updateSession(Long sessionId, DialogueState state, Intent intent) {
        LambdaUpdateWrapper<CallSession> update = new LambdaUpdateWrapper<CallSession>()
                .eq(CallSession::getId, sessionId)
                .set(CallSession::getStatus, state.name());
        if (intent != null) {
            update.set(CallSession::getIntentPrimary, intent.name());
        }
        sessionMapper.update(null, update);
    }

    /** 槽位原始值与规范化值 */
    private record SlotValue(String raw, String normalized) {
    }
}
