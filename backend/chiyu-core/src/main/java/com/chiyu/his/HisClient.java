package com.chiyu.his;

import java.time.LocalDate;
import java.util.List;

/**
 * HIS 统一适配接口。
 * <p>
 * 向上只暴露这一组方法，新增一家 HIS 只需新增一个实现类并注册，
 * 对话引擎与预约编排完全不用改。
 */
public interface HisClient {

    /** 查询指定医生某日的号源 */
    List<AvailableSlot> querySlots(SlotQuery query);

    /** 锁号，必须幂等 */
    LockResult lockSlot(LockCommand command);

    /** 确认预约（部分 HIS 锁号后需要二次确认） */
    boolean confirmAppointment(String hisAppointmentId);

    /** 取消预约 */
    boolean cancelAppointment(String hisAppointmentId);

    /** 查询预约最终状态，用于回写与计费佐证 */
    String queryStatus(String hisAppointmentId);

    /** 该实现对应的 his_type，与 tenant_his_config.his_type 匹配 */
    String type();

    /** 默认医生 id 映射不到 HIS 时的兜底日期偏移 */
    default LocalDate defaultDate() {
        return LocalDate.now().plusDays(1);
    }
}
