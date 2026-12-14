package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.Chair;

/** 椅位字典；租户隔离由 MyBatis-Plus 租户插件统一追加。 */
public interface ChairMapper extends BaseMapper<Chair> {
}
