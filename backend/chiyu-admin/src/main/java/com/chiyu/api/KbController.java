package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.KbArticle;
import com.chiyu.dto.KbArticleCommand;
import com.chiyu.kb.KbService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 本地知识库维护。
 * <p>
 * 作用域是"当前门店"：门店来自登录态授权，不由请求方指定，
 * 因此商户管理员不可能看到或改到别家门店的话术。
 */
@Tag(name = "知识库", description = "商户呼入时的长尾问答：医保、术后护理、就诊须知")
@RestController
@RequestMapping("/api/v1/kb")
public class KbController {

    private final KbService kbService;

    public KbController(KbService kbService) {
        this.kbService = kbService;
    }

    @Operation(summary = "知识库列表", description = "支持按关键词、分类、状态筛选，按命中数倒序")
    @RequiresPerm(Perm.KB_VIEW)
    @GetMapping
    public R<List<KbArticle>> list(@RequestParam(required = false) String keyword,
                                   @RequestParam(required = false) String category,
                                   @RequestParam(required = false) Integer status) {
        return R.ok(kbService.list(keyword, category, status));
    }

    @Operation(summary = "知识库概览", description = "条数与命中排行，用来看哪些话术真的在被用")
    @RequiresPerm(Perm.KB_VIEW)
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(kbService.stats());
    }

    @Operation(summary = "新增条目")
    @RequiresPerm(Perm.KB_MANAGE)
    @Audited(action = "KB_CREATE", targetType = "KB")
    @PostMapping
    public R<KbArticle> create(@Valid @RequestBody KbArticleCommand cmd) {
        return R.ok(kbService.create(cmd));
    }

    @Operation(summary = "编辑条目")
    @RequiresPerm(Perm.KB_MANAGE)
    @Audited(action = "KB_UPDATE", targetType = "KB", targetIdArg = 0)
    @PutMapping("/{id}")
    public R<KbArticle> update(@PathVariable Long id, @Valid @RequestBody KbArticleCommand cmd) {
        return R.ok(kbService.update(id, cmd));
    }

    @Operation(summary = "启用/停用条目", description = "停用即彻底不返回，不做降权处理")
    @RequiresPerm(Perm.KB_MANAGE)
    @Audited(action = "KB_STATUS", targetType = "KB", targetIdArg = 0)
    @PostMapping("/{id}/status")
    public R<String> setStatus(@PathVariable Long id, @RequestParam int status) {
        kbService.setStatus(id, status);
        return R.ok(status == 1 ? "条目已启用" : "条目已停用，将不再被检索到");
    }

    @Operation(summary = "删除条目")
    @RequiresPerm(Perm.KB_MANAGE)
    @Audited(action = "KB_DELETE", targetType = "KB", targetIdArg = 0)
    @DeleteMapping("/{id}")
    public R<String> delete(@PathVariable Long id) {
        kbService.delete(id);
        return R.ok("条目已删除");
    }

    @Operation(summary = "批量导入", description = "分类必须在白名单内；逐条校验，重复的跳过并返回原因，不整体失败")
    @RequiresPerm(Perm.KB_MANAGE)
    @Audited(action = "KB_IMPORT", targetType = "KB")
    @PostMapping("/import")
    public R<Map<String, Object>> importBatch(@RequestBody List<KbArticleCommand> items) {
        if (items == null || items.isEmpty()) {
            return R.fail(40035, "导入内容为空");
        }
        if (items.size() > 200) {
            return R.fail(40036, "单次最多导入 200 条");
        }
        return R.ok(kbService.importBatch(items));
    }
}
