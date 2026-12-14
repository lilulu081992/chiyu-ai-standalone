package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.TenantSubscription;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TenantSubscriptionMapper extends BaseMapper<TenantSubscription> {
}
