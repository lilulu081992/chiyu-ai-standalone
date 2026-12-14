package com.chiyu.merchant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.AiUsageMonthly;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.SubscriptionInvoice;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.dto.InvoiceView;
import com.chiyu.metering.AiUsageService;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.SubscriptionInvoiceMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 门店月度账单：月费（首月按天折算）+ AI 超量费。
 * 逾期未付超过 7 天时 {@link ServiceGuard} 会暂停该店 AI 电话，其他功能不受影响。
 */
@Service
public class SubscriptionBillingService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionBillingService.class);

    private final TenantMapper tenantMapper;
    private final MerchantMapper merchantMapper;
    private final SubscriptionInvoiceMapper invoiceMapper;
    private final AiUsageService aiUsageService;

    public SubscriptionBillingService(TenantMapper tenantMapper,
                                      MerchantMapper merchantMapper,
                                      SubscriptionInvoiceMapper invoiceMapper,
                                      AiUsageService aiUsageService) {
        this.tenantMapper = tenantMapper;
        this.merchantMapper = merchantMapper;
        this.invoiceMapper = invoiceMapper;
        this.aiUsageService = aiUsageService;
    }

    /** 生成/重算某月账单。可重复执行，已存在的账单会被更新（已支付的不动） */
    @Transactional
    public List<InvoiceView> generate(String month) {
        String statMonth = month == null || month.isBlank() ? YearMonth.now().toString() : month;
        YearMonth ym = YearMonth.parse(statMonth);
        for (Tenant store : tenantMapper.selectList(null)) {
            TenantSubscription sub = aiUsageService.subscriptionOf(store.getId());
            if (sub == null) {
                continue;
            }
            SubscriptionInvoice invoice = invoiceMapper.selectOne(
                    new LambdaQueryWrapper<SubscriptionInvoice>()
                            .eq(SubscriptionInvoice::getTenantId, store.getId())
                            .eq(SubscriptionInvoice::getInvoiceMonth, statMonth)
                            .last("LIMIT 1"));
            if (invoice != null && "PAID".equals(invoice.getStatus())) {
                continue;
            }
            AiUsageMonthly usage = aiUsageService.monthly(store.getId(), statMonth);
            BigDecimal monthlyFee = proratedFee(sub, ym);
            BigDecimal aiFee = usage.getOverageAmount() == null ? BigDecimal.ZERO : usage.getOverageAmount();
            boolean insert = invoice == null;
            if (insert) {
                invoice = new SubscriptionInvoice();
                invoice.setTenantId(store.getId());
                invoice.setInvoiceMonth(statMonth);
                invoice.setCreatedAt(LocalDateTime.now());
            }
            invoice.setMonthlyFee(monthlyFee);
            invoice.setAiFee(aiFee);
            invoice.setTotalAmount(monthlyFee.add(aiFee));
            invoice.setStatus("UNPAID");
            invoice.setDueDate(ym.plusMonths(1).atDay(7));
            if (insert) {
                invoiceMapper.insert(invoice);
            } else {
                invoiceMapper.updateById(invoice);
            }
        }
        log.info("已生成 {} 的订阅账单", statMonth);
        return list(statMonth);
    }

    public List<InvoiceView> list(String month) {
        List<SubscriptionInvoice> rows = invoiceMapper.selectList(
                new LambdaQueryWrapper<SubscriptionInvoice>()
                        .eq(month != null && !month.isBlank(), SubscriptionInvoice::getInvoiceMonth, month)
                        .orderByDesc(SubscriptionInvoice::getInvoiceMonth)
                        .orderByAsc(SubscriptionInvoice::getTenantId));
        Map<Long, Tenant> stores = tenantMapper.selectList(null).stream()
                .collect(Collectors.toMap(Tenant::getId, Function.identity()));
        Map<Long, Merchant> merchants = merchantMapper.selectList(null).stream()
                .collect(Collectors.toMap(Merchant::getId, Function.identity()));
        return rows.stream().map(i -> {
            Tenant store = stores.get(i.getTenantId());
            Merchant merchant = store == null || store.getMerchantId() == null
                    ? null : merchants.get(store.getMerchantId());
            return toView(i, store, merchant);
        }).toList();
    }

    /**
     * 某门店最近一期账单。门店概览的「本期结算」用这个：
     * 店长只关心自己这家店有没有欠费、什么时候到期，不需要看全平台账单。
     * <p>
     * 用 invoice_month 倒序而不是只看当月——当月账单平台可能还没生成，
     * 这时更应该显示上期状态，否则卡片会永远空白。
     */
    public InvoiceView latestOf(Long tenantId) {
        if (tenantId == null) {
            return null;
        }
        List<SubscriptionInvoice> rows = invoiceMapper.selectList(
                new LambdaQueryWrapper<SubscriptionInvoice>()
                        .eq(SubscriptionInvoice::getTenantId, tenantId)
                        .orderByDesc(SubscriptionInvoice::getInvoiceMonth)
                        .last("LIMIT 1"));
        if (rows.isEmpty()) {
            return null;
        }
        SubscriptionInvoice invoice = rows.get(0);
        Tenant store = tenantMapper.selectById(invoice.getTenantId());
        Merchant merchant = store == null || store.getMerchantId() == null
                ? null : merchantMapper.selectById(store.getMerchantId());
        return toView(invoice, store, merchant);
    }

    private InvoiceView toView(SubscriptionInvoice i, Tenant store, Merchant merchant) {
        return new InvoiceView(i.getId(), i.getTenantId(), store == null ? null : store.getMerchantId(),
                merchant == null ? null : merchant.getName(),
                store == null ? null : store.getName(),
                i.getInvoiceMonth(), i.getMonthlyFee(), i.getAiFee(), i.getTotalAmount(),
                i.getStatus(), statusText(i.getStatus()), text(i.getDueDate()), text(i.getPaidAt()));
    }

    @Transactional
    public InvoiceView markPaid(Long invoiceId) {
        SubscriptionInvoice invoice = invoiceMapper.selectById(invoiceId);
        if (invoice == null) {
            return null;
        }
        invoice.setStatus("PAID");
        invoice.setPaidAt(LocalDateTime.now());
        invoiceMapper.updateById(invoice);
        return list(invoice.getInvoiceMonth()).stream()
                .filter(v -> invoiceId.equals(v.id())).findFirst().orElse(null);
    }

    /** 首月按天折算月费 */
    private BigDecimal proratedFee(TenantSubscription sub, YearMonth ym) {
        BigDecimal fee = sub.getMonthlyFee() == null ? BigDecimal.ZERO : sub.getMonthlyFee();
        LocalDate start = sub.getServiceStart();
        if (start == null || !YearMonth.from(start).equals(ym)) {
            return fee;
        }
        int daysInMonth = ym.lengthOfMonth();
        int remaining = daysInMonth - start.getDayOfMonth() + 1;
        if (remaining >= daysInMonth) {
            return fee;
        }
        return fee.multiply(BigDecimal.valueOf(remaining))
                .divide(BigDecimal.valueOf(daysInMonth), 2, RoundingMode.HALF_UP);
    }

    private String statusText(String status) {
        return switch (status == null ? "" : status) {
            case "PAID" -> "已支付";
            case "VOID" -> "已作废";
            default -> "待支付";
        };
    }

    private String text(Object value) {
        return value == null ? null : value.toString();
    }
}
