package com.chiyu.clinic;

import com.chiyu.common.BizException;
import com.chiyu.domain.ChargeItem;
import com.chiyu.repository.ChargeItemMapper;
import org.springframework.stereotype.Component;

/**
 * 价目表读取入口。
 * <p>
 * 门诊里所有涉及金额的录入（病历划价、前台开单）都必须引用价目表，
 * 由这里统一做「存在 + 启用」校验，价格一律取服务端价目值，
 * 前端传上来的单价只是界面展示，不能作为收款依据。
 * <p>
 * 门店隔离由 {@code TenantLineInnerInterceptor} 自动追加 tenant_id 条件，
 * 查不到等于跨门店引用或已删除，两种情况对使用者都是「价目不存在」。
 */
@Component
class ChargeItemCatalog {

    private final ChargeItemMapper mapper;

    ChargeItemCatalog(ChargeItemMapper mapper) {
        this.mapper = mapper;
    }

    /** 开单/划价时引用价目：必须存在且启用，停用价目不允许产生新收费。 */
    ChargeItem require(Long id) {
        ChargeItem item = id == null ? null : mapper.selectById(id);
        if (item == null) {
            throw new BizException(400, "价目不存在或已删除，请刷新价目表后重新选择");
        }
        if (item.getEnabled() == null || item.getEnabled() != 1) {
            throw new BizException(400, "价目「" + item.getName() + "」已停用，不能开单");
        }
        if (item.getOutpatientPrice() == null) {
            throw new BizException(400, "价目「" + item.getName() + "」缺少门诊价，请先补全价目");
        }
        return item;
    }
}
