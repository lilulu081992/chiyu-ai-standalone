package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.PatientPoints;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PatientPointsMapper extends BaseMapper<PatientPoints> {
}
