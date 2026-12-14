package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.Patient;

/**
 * 患者表 Mapper。patient 是全局表，查询必须显式带 open_id 等条件。
 */
public interface PatientMapper extends BaseMapper<Patient> {
}
