package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.wxmp.WxMpFollower;

/**
 * 公众号关注者绑定表。
 * <p>
 * 该表登记在 {@code MybatisPlusConfig.GLOBAL_TABLES} 里，不走租户插件：
 * 微信回调只有 openid、没有租户上下文，必须能跨门店反查。
 * 因此<b>所有查询都要显式带 tenant_id</b>（或按 openid 精确命中）。
 */
public interface WxMpFollowerMapper extends BaseMapper<WxMpFollower> {
}
