package com.chiyu.repository;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chiyu.domain.Doctor;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface DoctorMapper extends BaseMapper<Doctor> {

    /**
     * 跨门店安全查询：按 ID 查出医生（绕过租户拦截器）。
     * <p>
     * 调用方必须自己再做一次权限校验：医生的 tenant_id 必须在当前用户的授权门店集合里。
     * 绝不允许调用方拿到结果后不校验就写业务。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM doctor WHERE id = #{id}")
    Doctor selectByIdAnyTenant(@Param("id") Long id);

    /**
     * 行锁医生：把「同一医生同一时段」的预约创建串行化，堵住 TOCTOU 竞态。
     * 租户条件由 MyBatis-Plus 租户插件自动追加；必须在事务内调用才有意义。
     */
    @Select("SELECT * FROM doctor WHERE id = #{id} FOR UPDATE")
    Doctor selectForUpdate(@Param("id") Long id);

    /**
     * 跨门店批量查医生：用于日历视图，一次拿多家门店的在职医生。
     * 同样需要调用方确认 tenantIds 都在当前用户的授权范围内。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("<script>" +
            "SELECT * FROM doctor WHERE status = 1 " +
            "AND tenant_id IN " +
            "<foreach collection='tenantIds' item='tid' open='(' separator=',' close=')'>" +
            "#{tid}" +
            "</foreach> " +
            "ORDER BY tenant_id, code" +
            "</script>")
    List<Doctor> selectActiveByTenants(@Param("tenantIds") List<Long> tenantIds);
}
