package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.EmployeeSchedule;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EmployeeScheduleMapper extends BaseMapper<EmployeeSchedule> {
}
