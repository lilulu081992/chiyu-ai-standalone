package com.chiyu.his;

import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Mock HIS 实现，用于没有真实 HIS 环境时跑通全链路。
 * <p>
 * 它刻意模拟了真实 HIS 的三条关键行为，以便上层逻辑在切换真实系统时不用改：
 * <ol>
 *   <li>号源有限，同一医生同一时段只能被一个人占住；</li>
 *   <li>同一个 idempotencyKey 重复锁号返回同一结果，不会重复占用；</li>
 *   <li>周末号源更少，制造真实的可选性差异。</li>
 * </ol>
 */
@Component
public class MockHisClient implements HisClient {

    /** 医生|日期|时段 -> HIS 预约号 */
    private final Map<String, String> occupied = new ConcurrentHashMap<>();

    /** 幂等键 -> HIS 预约号，用于重复提交时返回同一结果 */
    private final Map<String, String> byIdempotency = new ConcurrentHashMap<>();

    private final AtomicLong seq = new AtomicLong(1000);

    private static final List<String> WEEKDAY_SLOTS = List.of(
            "09:00", "09:30", "10:00", "10:30", "14:00", "14:30", "15:00", "15:30");

    private static final List<String> WEEKEND_SLOTS = List.of("09:30", "10:30", "14:30");

    @Override
    public List<AvailableSlot> querySlots(SlotQuery query) {
        List<String> template = isWeekend(query.date()) ? WEEKEND_SLOTS : WEEKDAY_SLOTS;
        List<AvailableSlot> result = new ArrayList<>(template.size());
        for (String time : template) {
            String key = slotKey(query.hisDoctorId(), query.date(), time);
            result.add(new AvailableSlot(
                    query.hisDoctorId(), query.date(), time, !occupied.containsKey(key)));
        }
        return result;
    }

    @Override
    public LockResult lockSlot(LockCommand command) {
        String existed = byIdempotency.get(command.idempotencyKey());
        if (existed != null) {
            // 幂等命中：同一请求重复到达，返回首次结果
            return LockResult.ok(existed);
        }

        String key = slotKey(command.hisDoctorId(), command.date(), command.time());
        String hisId = "HIS" + seq.incrementAndGet();

        String previous = occupied.putIfAbsent(key, hisId);
        if (previous != null) {
            return LockResult.fail("SLOT_TAKEN", "该时段已被预约，请选择其他时间");
        }

        byIdempotency.put(command.idempotencyKey(), hisId);
        return LockResult.ok(hisId);
    }

    @Override
    public boolean confirmAppointment(String hisAppointmentId) {
        return hisAppointmentId != null && hisAppointmentId.startsWith("HIS");
    }

    @Override
    public boolean cancelAppointment(String hisAppointmentId) {
        return occupied.values().remove(hisAppointmentId);
    }

    @Override
    public String queryStatus(String hisAppointmentId) {
        return occupied.containsValue(hisAppointmentId) ? "CONFIRMED" : "NOT_FOUND";
    }

    @Override
    public String type() {
        return "MOCK";
    }

    private boolean isWeekend(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }

    private String slotKey(String doctorId, LocalDate date, String time) {
        return doctorId + "|" + date + "|" + time;
    }

    /** 仅供测试重置状态 */
    public void reset() {
        occupied.clear();
        byIdempotency.clear();
    }
}
