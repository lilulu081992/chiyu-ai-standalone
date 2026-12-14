package com.chiyu.patient;

import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.PatientPoints;
import com.chiyu.domain.PointsTxn;
import com.chiyu.domain.Tenant;
import com.chiyu.points.PointsService;
import com.chiyu.points.PointsTxnType;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 小程序「我的福利」：患者在各门店的积分余额、兑换比例与变动明细。 */
@Service
public class PatientPointsService {

    private static final int TXN_LIMIT = 100;

    private final PointsService pointsService;
    private final TenantMapper tenantMapper;

    public PatientPointsService(PointsService pointsService, TenantMapper tenantMapper) {
        this.pointsService = pointsService;
        this.tenantMapper = tenantMapper;
    }

    public record StorePoints(Long storeId, String storeName, int balance, int pointsPerYuan) {
    }

    /**
     * 积分变动明细：小程序只呈现「增加 / 减少」两个方向。
     * signedAmount 已带符号，前端直接展示即可；typeLabel 只作为辅助说明，
     * 不需要用户理解 GRANT / REDEEM 这些内部编码。
     */
    public record PointsTxnView(Long id, Long storeId, String storeName,
                                String type, String typeLabel, String direction,
                                int amount, int signedAmount, int balanceAfter,
                                String remark, LocalDateTime createdAt) {
    }

    public List<StorePoints> list(Long patientId) {
        // 患者端跨门店查询，显式清空租户上下文，避免线程复用残留把结果限制在单店
        TenantContext.clear();
        return pointsService.balancesOf(patientId).stream()
                .map(this::toView)
                .toList();
    }

    /** storeId 为空时返回所有门店的明细，便于「我的」页直接查看总账。 */
    public List<PointsTxnView> txns(Long patientId, Long storeId) {
        TenantContext.clear();
        return pointsService.txnsOf(storeId, patientId, TXN_LIMIT).stream()
                .map(this::toTxnView)
                .toList();
    }

    private StorePoints toView(PatientPoints row) {
        Tenant store = tenantMapper.selectById(row.getTenantId());
        return new StorePoints(row.getTenantId(),
                store == null ? null : store.getName(),
                row.getBalance() == null ? 0 : row.getBalance(),
                pointsService.pointsPerYuan(row.getTenantId()));
    }

    private PointsTxnView toTxnView(PointsTxn txn) {
        PointsTxnType type = PointsTxnType.of(txn.getType());
        int amount = txn.getAmount() == null ? 0 : txn.getAmount();
        Tenant store = txn.getTenantId() == null ? null : tenantMapper.selectById(txn.getTenantId());
        return new PointsTxnView(txn.getId(), txn.getTenantId(),
                store == null ? null : store.getName(), type.name(), type.label(),
                type.direction().name(), amount,
                type.incoming() ? amount : -amount,
                txn.getBalanceAfter() == null ? 0 : txn.getBalanceAfter(),
                txn.getRemark(), txn.getCreatedAt());
    }
}
