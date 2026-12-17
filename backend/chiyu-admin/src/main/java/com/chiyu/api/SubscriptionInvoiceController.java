package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.dto.InvoiceView;
import com.chiyu.merchant.SubscriptionBillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 平台订阅账单：按月生成、查看与标记支付。
 */
@Tag(name = "订阅账单", description = "门店月费与 AI 超量费账单")
@RestController
@RequestMapping("/api/v1/admin/subscription-invoices")
@RequiresPerm(Perm.MERCHANT_VIEW)
public class SubscriptionInvoiceController {

    private final SubscriptionBillingService billingService;

    public SubscriptionInvoiceController(SubscriptionBillingService billingService) {
        this.billingService = billingService;
    }

    @Operation(summary = "账单列表", description = "默认全部；传 month=yyyy-MM 只看当月")
    @GetMapping
    public R<List<InvoiceView>> list(@RequestParam(required = false) String month) {
        return R.ok(billingService.list(month));
    }

    @Operation(summary = "生成账单", description = "按流水重算当月账单，已支付账单不覆盖")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "INVOICE_GENERATE", targetType = "INVOICE")
    @PostMapping("/generate")
    public R<List<InvoiceView>> generate(@RequestParam(required = false) String month) {
        return R.ok(billingService.generate(month));
    }

    @Operation(summary = "标记已支付", description = "付款后逾期停 AI 自动解除")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "INVOICE_PAID", targetType = "INVOICE", targetIdArg = 0)
    @PostMapping("/{id}/paid")
    public R<InvoiceView> paid(@PathVariable Long id) {
        return R.ok(billingService.markPaid(id));
    }

    @Operation(summary = "作废/红冲订阅账单", description = "未支付账单作废；已支付账单红冲留痕，已作废账单重复操作返回 400")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "INVOICE_VOID", targetType = "INVOICE", targetIdArg = 0)
    @PostMapping("/{id}/void")
    public R<InvoiceView> voidInvoice(@PathVariable Long id,
                                      @RequestParam(required = false) String reason) {
        return R.ok(billingService.voidInvoice(id, reason));
    }
}
