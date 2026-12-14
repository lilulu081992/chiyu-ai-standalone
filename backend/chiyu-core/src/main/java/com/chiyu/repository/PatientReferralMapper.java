package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.PatientReferral;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PatientReferralMapper extends BaseMapper<PatientReferral> {
}
