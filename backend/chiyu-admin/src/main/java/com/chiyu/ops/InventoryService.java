package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.InventoryBatch;
import com.chiyu.domain.InventoryItem;
import com.chiyu.domain.InventoryTxn;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.AssistantCommands.Series;
import com.chiyu.dto.OpsCommands.AdjustCommand;
import com.chiyu.dto.OpsCommands.ConsumeCommand;
import com.chiyu.dto.OpsCommands.InboundCommand;
import com.chiyu.dto.OpsCommands.ItemCommand;
import com.chiyu.repository.InventoryBatchMapper;
import com.chiyu.repository.InventoryItemMapper;
import com.chiyu.repository.InventoryTxnMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 耗材库房：档案、批次效期、入库、领用、盘点与预警。
 * <p>
 * 领用按效期 FIFO 逐批扣减，任一批次不足则整笔回滚；
 * 库存永远由 inventory_batch.quantity 汇总，不单独维护一个可漂移的总量字段。
 */
@Service
public class InventoryService {

    private static final int EXPIRY_WARNING_DAYS = 30;

    private final InventoryItemMapper itemMapper;
    private final InventoryBatchMapper batchMapper;
    private final InventoryTxnMapper txnMapper;

    public InventoryService(InventoryItemMapper itemMapper, InventoryBatchMapper batchMapper,
                            InventoryTxnMapper txnMapper) {
        this.itemMapper = itemMapper;
        this.batchMapper = batchMapper;
        this.txnMapper = txnMapper;
    }

    public List<Map<String, Object>> items() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (InventoryItem item : itemMapper.selectList(new LambdaQueryWrapper<InventoryItem>()
                .orderByAsc(InventoryItem::getId))) {
            List<InventoryBatch> batches = batches(item.getId());
            BigDecimal total = batches.stream().map(InventoryBatch::getQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("item", item);
            row.put("batches", batches);
            row.put("quantity", total);
            row.put("warning", warning(item, batches, total));
            result.add(row);
        }
        return result;
    }

    @Transactional
    public InventoryItem saveItem(ItemCommand cmd) {
        String sku = OpsSupport.requireText(cmd.sku(), "耗材编码", 64);
        String name = OpsSupport.requireText(cmd.name(), "耗材名称", 128);
        InventoryItem duplicate = itemMapper.selectOne(new LambdaQueryWrapper<InventoryItem>()
                .eq(InventoryItem::getSku, sku)
                .ne(cmd.id() != null, InventoryItem::getId, cmd.id()));
        if (duplicate != null) {
            throw new BizException(40940, "该耗材编码已存在");
        }
        InventoryItem item = cmd.id() == null ? null : itemMapper.selectById(cmd.id());
        if (item == null) {
            item = new InventoryItem();
            item.setTenantId(OpsSupport.tenant());
            item.setCreatedAt(LocalDateTime.now());
        }
        item.setSku(sku);
        item.setName(name);
        item.setCategory(OpsSupport.trimToNull(cmd.category()));
        item.setSpec(OpsSupport.trimToNull(cmd.spec()));
        item.setUnit(OpsSupport.trimToNull(cmd.unit()));
        item.setSafetyStock(OpsSupport.money(cmd.safetyStock(), "安全库存"));
        item.setStatus(cmd.status() == null ? 1 : cmd.status());
        item.setUpdatedAt(LocalDateTime.now());
        if (item.getId() == null) {
            itemMapper.insert(item);
        } else {
            itemMapper.updateById(item);
        }
        return item;
    }

    @Transactional
    public void disableItem(Long id) {
        InventoryItem item = itemMapper.selectById(id);
        if (item == null) {
            throw new BizException(40401, "耗材不存在");
        }
        item.setStatus(0);
        item.setUpdatedAt(LocalDateTime.now());
        itemMapper.updateById(item);
    }

    @Transactional
    public InventoryBatch inbound(InboundCommand cmd) {
        InventoryItem item = itemMapper.selectById(cmd.itemId());
        if (item == null) {
            throw new BizException(40401, "耗材不存在");
        }
        String batchNo = OpsSupport.requireText(cmd.batchNo(), "批号", 64);
        // P1-9：拒绝已过期的效期入库，避免过期耗材直接进入可用库存。
        com.chiyu.common.Texts.notPast(cmd.expiryDate(), "效期日期");
        BigDecimal quantity = OpsSupport.positiveMoney(cmd.quantity(), "入库数量");
        InventoryBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<InventoryBatch>()
                .eq(InventoryBatch::getItemId, cmd.itemId())
                .eq(InventoryBatch::getBatchNo, batchNo));
        BigDecimal before = batch == null ? BigDecimal.ZERO : nvl(batch.getQuantity());
        if (batch == null) {
            batch = new InventoryBatch();
            batch.setTenantId(OpsSupport.tenant());
            batch.setItemId(cmd.itemId());
            batch.setBatchNo(batchNo);
            batch.setUnitCost(OpsSupport.money(cmd.unitCost(), "单位成本"));
            batch.setExpiryDate(cmd.expiryDate());
            batch.setCreatedAt(LocalDateTime.now());
            batch.setQuantity(quantity);
            batchMapper.insert(batch);
        } else {
            batch.setQuantity(before.add(quantity));
            if (cmd.expiryDate() != null) {
                batch.setExpiryDate(cmd.expiryDate());
            }
            if (cmd.unitCost() != null) {
                batch.setUnitCost(OpsSupport.money(cmd.unitCost(), "单位成本"));
            }
            batchMapper.updateById(batch);
        }
        writeTxn(batch, "IN", quantity, before, before.add(quantity), cmd.remark());
        return batch;
    }

    @Transactional
    public List<InventoryBatch> consume(ConsumeCommand cmd) {
        InventoryItem item = itemMapper.selectById(cmd.itemId());
        if (item == null) {
            throw new BizException(40401, "耗材不存在");
        }
        BigDecimal need = OpsSupport.positiveMoney(cmd.quantity(), "领用数量");
        List<InventoryBatch> batches = batches(cmd.itemId()).stream()
                .filter(b -> nvl(b.getQuantity()).signum() > 0)
                .sorted(Comparator.comparing(InventoryBatch::getExpiryDate,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(InventoryBatch::getId))
                .toList();
        BigDecimal available = batches.stream().map(InventoryBatch::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (available.compareTo(need) < 0) {
            throw new BizException(40941, "库存不足：可用 " + available + "，需要 " + need);
        }
        BigDecimal left = need;
        List<InventoryBatch> touched = new ArrayList<>();
        for (InventoryBatch batch : batches) {
            if (left.signum() <= 0) {
                break;
            }
            BigDecimal before = nvl(batch.getQuantity());
            BigDecimal take = left.min(before);
            if (take.signum() <= 0) {
                continue;
            }
            // R4-03：原子条件扣减。WHERE quantity >= take + 行锁保证并发下不会丢失更新；
            // 影响行数 0 说明余额已被其他事务抢先扣走，整笔失败（@Transactional 回滚前面批次）。
            int rows = batchMapper.deduct(batch.getId(), take);
            if (rows != 1) {
                throw new BizException(40941, "库存余额刚发生变动，领用失败，请重试");
            }
            BigDecimal after = before.subtract(take);
            String remark = cmd.remark();
            if (cmd.doctorName() != null && !cmd.doctorName().isBlank()) {
                remark = "领用医生：" + cmd.doctorName().trim()
                        + (remark == null || remark.isBlank() ? "" : "；" + remark);
            }
            writeTxn(batch, "OUT", take, before, after, remark);
            batch.setQuantity(after);
            touched.add(batch);
            left = left.subtract(take);
        }
        return touched;
    }

    @Transactional
    public InventoryBatch adjust(AdjustCommand cmd) {
        InventoryBatch batch = batchMapper.selectById(cmd.batchId());
        if (batch == null) {
            throw new BizException(40401, "批次不存在");
        }
        BigDecimal target = OpsSupport.money(cmd.quantity(), "盘点后数量");
        BigDecimal before = nvl(batch.getQuantity());
        batch.setQuantity(target);
        batchMapper.updateById(batch);
        writeTxn(batch, "ADJUST", target.subtract(before), before, target, cmd.remark());
        return batch;
    }

    /** 预警：低量、30 天内到期、已过期；同一条可命中多项。 */
    public List<Map<String, Object>> alerts() {
        List<Map<String, Object>> result = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (Map<String, Object> row : items()) {
            @SuppressWarnings("unchecked")
            List<InventoryBatch> batches = (List<InventoryBatch>) row.get("batches");
            InventoryItem item = (InventoryItem) row.get("item");
            BigDecimal total = (BigDecimal) row.get("quantity");
            List<String> reasons = new ArrayList<>();
            if (total.compareTo(nvl(item.getSafetyStock())) < 0) {
                reasons.add("低于安全库存 " + item.getSafetyStock());
            }
            for (InventoryBatch batch : batches) {
                if (batch.getExpiryDate() == null || nvl(batch.getQuantity()).signum() <= 0) {
                    continue;
                }
                if (batch.getExpiryDate().isBefore(today)) {
                    reasons.add("批次 " + batch.getBatchNo() + " 已过期");
                } else if (batch.getExpiryDate().isBefore(today.plusDays(EXPIRY_WARNING_DAYS))) {
                    reasons.add("批次 " + batch.getBatchNo() + " 即将到期");
                }
            }
            if (!reasons.isEmpty()) {
                Map<String, Object> alert = new LinkedHashMap<>();
                alert.put("itemId", item.getId());
                alert.put("name", item.getName());
                alert.put("sku", item.getSku());
                alert.put("quantity", total);
                alert.put("reasons", reasons);
                result.add(alert);
            }
        }
        return result;
    }

    /**
     * AI 报表：临期与过期耗材清单（v23）。
     * <p>
     * 按效期而非数量预警，过期批次的 level=EXPIRED、临期=EXPIRING，
     * 前端据此标红/标黄。OWN 范围不适用（耗材无医生归属），但租户隔离照旧由插件保证。
     */
    public ChartResult expiring(int days, QueryScope scope) {
        int window = days <= 0 ? EXPIRY_WARNING_DAYS : days;
        LocalDate today = LocalDate.now();
        LocalDate limit = today.plusDays(window);
        Map<Long, String> itemNames = new LinkedHashMap<>();
        for (InventoryItem item : itemMapper.selectList(new LambdaQueryWrapper<>())) {
            itemNames.put(item.getId(), item.getName());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (InventoryBatch b : batchMapper.selectList(new LambdaQueryWrapper<InventoryBatch>()
                .isNotNull(InventoryBatch::getExpiryDate)
                .le(InventoryBatch::getExpiryDate, limit)
                .gt(InventoryBatch::getQuantity, BigDecimal.ZERO)
                .orderByAsc(InventoryBatch::getExpiryDate))) {
            String level = b.getExpiryDate().isBefore(today) ? "EXPIRED" : "EXPIRING";
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", itemNames.getOrDefault(b.getItemId(), "耗材#" + b.getItemId()));
            row.put("itemId", b.getItemId());
            row.put("batchNo", b.getBatchNo());
            row.put("quantity", b.getQuantity());
            row.put("expiryDate", b.getExpiryDate().toString());
            row.put("daysLeft", java.time.temporal.ChronoUnit.DAYS.between(today, b.getExpiryDate()));
            row.put("unitCost", b.getUnitCost());
            row.put("level", level);
            rows.add(row);
        }
        String caliber = "按批次效期筛查：" + today + " 前为已过期，" + today + " 至 " + limit
                + " 为 " + window + " 天内临期；只统计仍有结存的批次";
        String unit = "批";
        List<String> labels = rows.stream().map(r -> String.valueOf(r.get("label"))).toList();
        List<BigDecimal> values = rows.stream()
                .map(r -> new BigDecimal(String.valueOf(r.get("quantity")))).toList();
        return ChartResult.of("inventory.expiry", "临期与过期耗材", unit, "table",
                labels, List.of(new Series("结存数量", values)), rows, caliber, scope);
    }

    public List<InventoryTxn> txns(Long itemId) {
        return txnMapper.selectList(new LambdaQueryWrapper<InventoryTxn>()
                .eq(itemId != null, InventoryTxn::getItemId, itemId)
                .orderByDesc(InventoryTxn::getId).last("LIMIT 100"));
    }

    private String warning(InventoryItem item, List<InventoryBatch> batches, BigDecimal total) {
        if (total.compareTo(nvl(item.getSafetyStock())) < 0) {
            return "LOW";
        }
        LocalDate limit = LocalDate.now().plusDays(EXPIRY_WARNING_DAYS);
        boolean expiring = batches.stream().anyMatch(b -> b.getExpiryDate() != null
                && nvl(b.getQuantity()).signum() > 0 && b.getExpiryDate().isBefore(limit));
        return expiring ? "EXPIRING" : "OK";
    }

    private List<InventoryBatch> batches(Long itemId) {
        return batchMapper.selectList(new LambdaQueryWrapper<InventoryBatch>()
                .eq(InventoryBatch::getItemId, itemId)
                .orderByAsc(InventoryBatch::getId));
    }

    private void writeTxn(InventoryBatch batch, String type, BigDecimal quantity,
                          BigDecimal before, BigDecimal after, String remark) {
        InventoryTxn txn = new InventoryTxn();
        txn.setTenantId(OpsSupport.tenant());
        txn.setItemId(batch.getItemId());
        txn.setBatchId(batch.getId());
        txn.setType(type);
        txn.setQuantity(quantity);
        txn.setBeforeQty(before);
        txn.setAfterQty(after);
        txn.setOperator(OpsSupport.operator());
        txn.setRemark(OpsSupport.trimToNull(remark));
        txn.setCreatedAt(LocalDateTime.now());
        txnMapper.insert(txn);
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
