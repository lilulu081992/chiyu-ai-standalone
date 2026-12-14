package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.TenantModule;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TenantModuleMapper extends BaseMapper<TenantModule> {
}
