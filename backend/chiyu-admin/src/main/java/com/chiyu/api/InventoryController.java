package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.InventoryBatch;
import com.chiyu.domain.InventoryItem;
import com.chiyu.domain.InventoryTxn;
import com.chiyu.dto.OpsCommands.AdjustCommand;
import com.chiyu.dto.OpsCommands.ConsumeCommand;
import com.chiyu.dto.OpsCommands.InboundCommand;
import com.chiyu.dto.OpsCommands.ItemCommand;
import com.chiyu.ops.InventoryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 库房：耗材档案、批次效期、出入库与预警。 */
@Tag(name = "库房耗材")
@RestController
@RequestMapping("/api/v1/ops/inventory")
public class InventoryController {

    private final InventoryService service;

    public InventoryController(InventoryService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.OPS_INVENTORY_VIEW)
    @GetMapping("/items")
    public R<List<Map<String, Object>>> items() {
        return R.ok(service.items());
    }

    @RequiresPerm(Perm.OPS_INVENTORY_VIEW)
    @GetMapping("/alerts")
    public R<List<Map<String, Object>>> alerts() {
        return R.ok(service.alerts());
    }

    @RequiresPerm(Perm.OPS_INVENTORY_VIEW)
    @GetMapping("/txns")
    public R<List<InventoryTxn>> txns(@RequestParam(required = false) Long itemId) {
        return R.ok(service.txns(itemId));
    }

    @RequiresPerm(Perm.OPS_INVENTORY_MANAGE)
    @Audited(action = "OPS_INVENTORY_ITEM_SAVE", targetType = "INVENTORY_ITEM")
    @PostMapping("/items")
    public R<InventoryItem> saveItem(@RequestBody ItemCommand cmd) {
        return R.ok(service.saveItem(cmd));
    }

    @RequiresPerm(Perm.OPS_INVENTORY_MANAGE)
    @Audited(action = "OPS_INVENTORY_ITEM_DISABLE", targetType = "INVENTORY_ITEM", targetIdArg = 0)
    @PostMapping("/items/{id}/disable")
    public R<Void> disableItem(@PathVariable Long id) {
        service.disableItem(id);
        return R.ok(null);
    }

    @RequiresPerm(Perm.OPS_INVENTORY_MANAGE)
    @Audited(action = "OPS_INVENTORY_INBOUND", targetType = "INVENTORY_BATCH")
    @PostMapping("/inbound")
    public R<InventoryBatch> inbound(@RequestBody InboundCommand cmd) {
        return R.ok(service.inbound(cmd));
    }

    @RequiresPerm(Perm.OPS_INVENTORY_MANAGE)
    @Audited(action = "OPS_INVENTORY_CONSUME", targetType = "INVENTORY_ITEM")
    @PostMapping("/consume")
    public R<List<InventoryBatch>> consume(@RequestBody ConsumeCommand cmd) {
        return R.ok(service.consume(cmd));
    }

    @RequiresPerm(Perm.OPS_INVENTORY_MANAGE)
    @Audited(action = "OPS_INVENTORY_ADJUST", targetType = "INVENTORY_BATCH", targetIdArg = 0)
    @PostMapping("/adjust")
    public R<InventoryBatch> adjust(@RequestBody AdjustCommand cmd) {
        return R.ok(service.adjust(cmd));
    }
}
