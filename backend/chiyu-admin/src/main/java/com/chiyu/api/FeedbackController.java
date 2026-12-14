package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.R;
import com.chiyu.dto.FeedbackCommand;
import com.chiyu.dto.FeedbackReplyCommand;
import com.chiyu.dto.FeedbackView;
import com.chiyu.feedback.FeedbackService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 使用反馈。
 * <p>
 * 一个菜单两端用：商户提交并查看自己门店的反馈，平台运营跨门店查看并回复。
 * 交给我的是同一个列表接口，可见范围由登录主体决定，前端不传"看谁的数据"。
 */
@Tag(name = "使用反馈", description = "商户提交问题与建议，运营查看并回复")
@RestController
@RequestMapping("/api/v1/admin/feedback")
@TenantOptional
public class FeedbackController {

    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    @Operation(summary = "反馈列表", description = "平台看全部；商户只看自己门店")
    @RequiresPerm(Perm.FEEDBACK_VIEW)
    @GetMapping
    public R<List<FeedbackView>> list(@RequestParam(required = false) String status,
                                      @RequestParam(defaultValue = "100") int limit) {
        return R.ok(feedbackService.list(status, limit));
    }

    @Operation(summary = "提交反馈", description = "商户在后台提交使用问题或建议")
    @RequiresPerm(Perm.FEEDBACK_SUBMIT)
    @Audited(action = "FEEDBACK_SUBMIT", targetType = "FEEDBACK")
    @PostMapping
    public R<FeedbackView> submit(@Valid @RequestBody FeedbackCommand cmd) {
        return R.ok(feedbackService.submit(cmd));
    }

    @Operation(summary = "回复反馈", description = "平台运营回复并标记为已回复")
    @RequiresPerm(Perm.FEEDBACK_MANAGE)
    @Audited(action = "FEEDBACK_REPLY", targetType = "FEEDBACK", targetIdArg = 0)
    @PutMapping("/{id}/reply")
    public R<FeedbackView> reply(@PathVariable Long id,
                                 @Valid @RequestBody FeedbackReplyCommand cmd) {
        return R.ok(feedbackService.reply(id, cmd));
    }
}
