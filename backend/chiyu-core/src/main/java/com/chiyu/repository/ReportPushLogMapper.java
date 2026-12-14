package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.notify.ReportPushLog;

/**
 * 日报推送流水。全局表：平台侧要跨门店统计"今天几家店没推出去"。
 */
public interface ReportPushLogMapper extends BaseMapper<ReportPushLog> {
}
