package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.wxmp.WxMpBindCode;

/**
 * 公众号一次性绑定码。全局表，查询显式带 tenant_id。
 */
public interface WxMpBindCodeMapper extends BaseMapper<WxMpBindCode> {
}
