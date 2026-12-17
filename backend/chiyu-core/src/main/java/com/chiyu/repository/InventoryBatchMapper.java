package com.chiyu.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.InventoryBatch;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;

public interface InventoryBatchMapper extends BaseMapper<InventoryBatch> {

    /**
     * 原子条件扣减（R4-03）：仅在余额足够时才扣，靠数据库行锁 + WHERE 条件杜绝丢失更新。
     * 返回影响行数——0 表示并发下余额已被其他事务扣走，调用方必须据此失败/重试，
     * 绝不能像旧逻辑那样读快照再写回（4 并发各扣 3 只扣掉 3 却全返回 200）。
     * 租户条件由 MyBatis-Plus 租户插件自动追加。
     */
    @Update("UPDATE inventory_batch SET quantity = quantity - #{take} "
            + "WHERE id = #{id} AND quantity >= #{take}")
    int deduct(@Param("id") Long id, @Param("take") BigDecimal take);
}
