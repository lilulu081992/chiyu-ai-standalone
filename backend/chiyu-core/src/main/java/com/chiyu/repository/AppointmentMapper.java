package com.chiyu.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.Appointment;

public interface AppointmentMapper extends BaseMapper<Appointment> {

    /**
     * 按幂等键查询已存在的预约。
     * <p>
     * 租户条件由 MyBatis-Plus 租户插件自动追加，这里的 wrapper 只写幂等键。
     */
    default Appointment findByIdempotencyKey(String key) {
        return selectOne(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getIdempotencyKey, key));
    }
}
