package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.Employee;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EmployeeMapper extends BaseMapper<Employee> {
}
