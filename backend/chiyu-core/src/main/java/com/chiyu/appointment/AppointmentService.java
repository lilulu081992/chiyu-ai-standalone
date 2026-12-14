package com.chiyu.appointment;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.BookCommand;
import com.chiyu.metering.MeteringService;
import com.chiyu.notify.AppointmentNotice;
import com.chiyu.notify.Notifier;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.DoctorMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HexFormat;
import java.util.Objects;

/**
 * 预约编排 v2：校验号源 → 落库 → 推送前台。
 * <p>
 * 与 v1 的差别：<b>不写 HIS</b>。v2 的预约落在自己库里，靠通知推给前台，
 * {@code notified} 字段就是交付凭据。接 HIS 时再加回写步骤即可，幂等结构不变。
 * <p>
 * v5 新增小程序自助预约入口 {@link #bookForPatient}：与电话预约共用落库与推前台逻辑，
 * 区别只在幂等键的构成——电话用会话，小程序用患者，二者各自稳定。
 * <p>
 * 三层幂等防护缺一不可：
 * <ol>
 *   <li>入库前按幂等键查一次，命中直接返回已有预约；</li>
 *   <li>下单前再校验一次号源，避免"复述确认"期间被别人抢走；</li>
 *   <li>数据库唯一索引 (tenant_id, idempotency_key) 兜底并发冲突。</li>
 * </ol>
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);

    private final AppointmentMapper appointmentMapper;
    private final CatalogService catalogService;
    private final Notifier notifier;
    private final MeteringService meteringService;
    private final DoctorMapper doctorMapper;

    public AppointmentService(AppointmentMapper appointmentMapper,
                              CatalogService catalogService,
                              Notifier notifier,
                              MeteringService meteringService,
                              DoctorMapper doctorMapper) {
        this.appointmentMapper = appointmentMapper;
        this.catalogService = catalogService;
        this.notifier = notifier;
        this.meteringService = meteringService;
        this.doctorMapper = doctorMapper;
    }

    // ---------------------------------------------------------------- 两个入口

    /** 电话/对话预约：幂等键基于会话 */
    @Transactional
    public Appointment book(BookCommand cmd) {
        Long tenantId = TenantContext.require();

        if (cmd.sessionId() == null) {
            throw new BizException("缺少会话 ID");
        }
        validate(cmd);

        String key = idempotencyKey(tenantId, cmd.sessionId(), cmd.doctorId(), cmd.date(), cmd.time());
        return create(tenantId, cmd, cmd.sessionId(), null, key);
    }

    /** 小程序自助预约：幂等键基于患者 */
    @Transactional
    public Appointment bookForPatient(Long patientId, BookCommand cmd) {
        Long tenantId = TenantContext.require();

        if (patientId == null) {
            throw new BizException(40101, "请先登录");
        }
        validate(cmd);
        validatePatientSlot(cmd);

        String key = patientIdempotencyKey(tenantId, patientId, cmd.doctorId(), cmd.date(), cmd.time());
        return create(tenantId, cmd, null, patientId, key);
    }

    private void validate(BookCommand cmd) {
        if (cmd.date() == null || cmd.time() == null || cmd.time().isBlank()) {
            throw new BizException("缺少预约日期或时间");
        }
        if (cmd.doctorId() == null) {
            throw new BizException("未确定医生");
        }
    }

    /** 患者自助预约不允许选过去的日期与已过时段 */
    private void validatePatientSlot(BookCommand cmd) {
        LocalDate today = LocalDate.now();
        if (cmd.date().isBefore(today)) {
            throw new BizException("不能预约过去的日期");
        }
        if (cmd.date().isEqual(today)) {
            LocalTime slot;
            try {
                slot = LocalTime.parse(cmd.time());
            } catch (Exception e) {
                throw new BizException("预约时间格式不正确");
            }
            if (slot.isBefore(LocalTime.now())) {
                throw new BizException("该时段已过，请选择更晚的时间");
            }
        }
    }

    /**
     * 锁医生行，把同一医生的预约串行化。
     * <p>
     * 幂等键只能防"同一个人重复提交"，防不住两个患者同时抢同一时段：
     * 两个事务都会先看到号源空闲，然后各插一条。这里用医生行锁串行化，
     * 锁内再复查号源，保证同一个号只会卖一次。
     */
    private void lockDoctor(Long doctorId) {
        Doctor doctor = doctorMapper.selectOne(new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getId, doctorId)
                .last("FOR UPDATE"));
        if (doctor == null) {
            throw new BizException(404, "医生不存在");
        }
    }

    private Appointment create(Long tenantId, BookCommand cmd, Long sessionId,
                               Long patientId, String key) {
        Appointment existed = appointmentMapper.findByIdempotencyKey(key);
        if (existed != null) {
            log.info("幂等命中，直接返回已有预约 id={}", existed.getId());
            return existed;
        }

        lockDoctor(cmd.doctorId());

        if (!catalogService.slotFree(cmd.doctorId(), cmd.date(), cmd.time())) {
            throw new BizException("这个时间刚被约走了");
        }
        Appointment appt = new Appointment();
        appt.setTenantId(tenantId);
        appt.setSessionId(sessionId);
        appt.setPatientId(patientId);
        appt.setDoctorId(cmd.doctorId());
        appt.setServiceItemId(cmd.serviceItemId());
        appt.setPatientName(cmd.patientName());
        appt.setPatientPhoneMasked(mask(cmd.patientPhone()));
        appt.setAppointDate(cmd.date());
        appt.setAppointTime(cmd.time());
        appt.setIdempotencyKey(key);
        appt.setStatus("CONFIRMED");
        appt.setNotified(0);
        // 电话/自助预约无法可靠判断初诊复诊，先落 FIRST，由前台在到诊时改；
        // 显式赋值而不是依赖库默认值，避免 H2 与 MySQL 默认值口径不一致时读出 null。
        appt.setVisitType("FIRST");
        appt.setCreatedAt(LocalDateTime.now());
        appt.setUpdatedAt(LocalDateTime.now());

        try {
            appointmentMapper.insert(appt);
        } catch (DuplicateKeyException e) {
            Appointment concurrent = appointmentMapper.findByIdempotencyKey(key);
            if (concurrent != null) {
                log.info("并发重复提交，返回已存在预约 id={}", concurrent.getId());
                return concurrent;
            }
            throw e;
        }

        pushToFrontDesk(appt, cmd);
        meteringService.onAppointment(tenantId);
        return appt;
    }

    /**
     * 推送前台。失败不回滚预约——预约已经成立，通知失败只影响"看得见"，
     * 由 notified=0 标记出来，运维可以补推。
     */
    private void pushToFrontDesk(Appointment appt, BookCommand cmd) {
        try {
            Tenant store = catalogService.currentStore();
            Doctor doctor = catalogService.doctorById(cmd.doctorId());
            ServiceItem item = cmd.serviceItemId() == null ? null
                    : catalogService.listServices().stream()
                    .filter(s -> s.getId().equals(cmd.serviceItemId()))
                    .findFirst().orElse(null);

            notifier.notifyAppointment(new AppointmentNotice(
                    store.getName(),
                    appt.getPatientName(),
                    appt.getPatientPhoneMasked(),
                    item == null ? null : item.getName(),
                    doctor == null ? null : doctor.getName(),
                    appt.getAppointDate(),
                    appt.getAppointTime()));

            Appointment update = new Appointment();
            update.setId(appt.getId());
            update.setNotified(1);
            update.setUpdatedAt(LocalDateTime.now());
            appointmentMapper.updateById(update);
            appt.setNotified(1);
        } catch (Exception e) {
            log.warn("预约已成立但推送前台失败，预约 id={}，需补推：{}", appt.getId(), e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 患者侧操作

    /**
     * 把对话引擎落下的预约归到患者名下。
     * 小程序在线咨询走的是同一套对话引擎，预约成功后调用这里补上 patient_id，
     * 否则患者在自己的"我的预约"里看不到这单。
     */
    @Transactional
    public void attachPatient(Long appointmentId, Long patientId) {
        if (appointmentId == null || patientId == null) {
            return;
        }
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null || appt.getPatientId() != null) {
            return;
        }
        Appointment update = new Appointment();
        update.setId(appointmentId);
        update.setPatientId(patientId);
        update.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(update);
    }

    /** 患者取消自己的预约，先校验归属再释放号源 */
    @Transactional
    public void cancelForPatient(Long patientId, Long appointmentId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null) {
            throw new BizException(404, "预约不存在");
        }
        if (!Objects.equals(appt.getPatientId(), patientId)) {
            throw new BizException(403, "无权操作该预约");
        }
        cancel(appointmentId);
    }

    /** 取消预约 */
    @Transactional
    public void cancel(Long appointmentId) {
        Appointment appt = appointmentMapper.selectById(appointmentId);
        if (appt == null) {
            throw new BizException(404, "预约不存在");
        }
        appt.setStatus("CANCELLED");
        appt.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appt);
    }

    // ---------------------------------------------------------------- 幂等键

    /**
     * 电话幂等键：门店 + 会话 + 医生 + 日期 + 时段。
     * 同一通电话对同一号源只会产生一个键。
     */
    public static String idempotencyKey(Long tenantId, Long sessionId, Long doctorId,
                                        LocalDate date, String time) {
        return sha256(tenantId + "|" + sessionId + "|" + doctorId + "|" + date + "|" + time);
    }

    /**
     * 小程序幂等键：门店 + 患者 + 医生 + 日期 + 时段。
     * 患者重复点击提交只会得到同一张预约。
     */
    public static String patientIdempotencyKey(Long tenantId, Long patientId, Long doctorId,
                                               LocalDate date, String time) {
        return sha256(tenantId + "|P" + patientId + "|" + doctorId + "|" + date + "|" + time);
    }

    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("生成幂等键失败", e);
        }
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
