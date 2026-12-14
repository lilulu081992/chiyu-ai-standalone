package com.chiyu.dto;

import java.util.List;

/**
 * 编辑账号资料 / 调整角色与门店范围。
 * <p>
 * 字段为空表示"不修改"，而不是"清空"——避免前端漏传一个字段就把客户姓名抹掉。
 */
public record AccountUpdateCommand(
        String displayName,
        String phone,
        String roleCode,
        List<Long> tenantIds) {
}
