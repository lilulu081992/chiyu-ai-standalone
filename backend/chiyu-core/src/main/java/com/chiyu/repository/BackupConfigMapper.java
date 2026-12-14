package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.BackupConfig;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BackupConfigMapper extends BaseMapper<BackupConfig> {
}
