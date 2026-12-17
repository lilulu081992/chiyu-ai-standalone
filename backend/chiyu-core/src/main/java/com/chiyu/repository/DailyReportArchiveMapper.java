package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.DailyReportArchive;

/**
 * 日报推送历史归档（R6-P0-3）。表带 tenant_id，按租户隔离。
 */
public interface DailyReportArchiveMapper extends BaseMapper<DailyReportArchive> {
}
