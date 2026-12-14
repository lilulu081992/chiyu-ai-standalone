package com.chiyu.kb;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.KbArticle;
import com.chiyu.dto.KbArticleCommand;
import com.chiyu.repository.KbArticleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本地知识库：检索 + 维护。
 * <p>
 * 定位很明确——**只回答结构化数据答不了的问题**。价格、排班、门店信息走
 * {@code service_item} / {@code doctor} / {@code tenant}，因为那些必须精确；
 * 知识库负责的是"拔牙后多久能吃东西""能刷医保吗"这类长尾。
 * <p>
 * 检索用关键词加权而不是向量检索，理由和 v2 一致：一人公司没有标注语料，
 * 关键词命中率可控、可解释、改一条马上生效，出了问题能一眼看出为什么命中。
 * <p>
 * 三道安全边界：
 * <ol>
 *   <li>只取 status=1 的条目，停用即彻底不返回（不做降权）</li>
 *   <li>答案含金额时必须通过 {@link MoneyGuard} 校验，否则整条拒绝</li>
 *   <li>租户插件自动限定门店，跨门店串答案是结构性防住的</li>
 * </ol>
 */
@Service
public class KbService {

    private static final Logger log = LoggerFactory.getLogger(KbService.class);

    /** 命中阈值：至少命中一个关键词或问题本身 */
    private static final int MIN_SCORE = 10;

    /** 允许的分类。与后台下拉框保持一致，批量导入也必须落在白名单内，避免脏分类 */
    public static final List<String> CATEGORIES =
            List.of("价格", "就诊须知", "医保", "术后护理", "儿童", "其他");

    private final KbArticleMapper articleMapper;
    private final MoneyGuard moneyGuard;

    public KbService(KbArticleMapper articleMapper, MoneyGuard moneyGuard) {
        this.articleMapper = articleMapper;
        this.moneyGuard = moneyGuard;
    }

    /** 检索结果。{@code reason} 用于排查"为什么没答"，也是日志里的关键字段 */
    public record KbReply(boolean hit, String answer, Long articleId, int score, String reason) {
        public static KbReply miss(String reason) {
            return new KbReply(false, null, null, 0, reason);
        }
    }

    /**
     * 按患者原话检索并返回可播报的答案。
     * <p>
     * 这是对话引擎唯一使用的入口。命中但金额校验不过在内部转成未命中，
     * 调用方不需要关心为什么——它只需要知道"这句能不能说"。
     */
    public KbReply answer(String text) {
        if (text == null || text.isBlank()) {
            return KbReply.miss("空输入");
        }
        Scored best = bestMatch(text);
        if (best == null) {
            return KbReply.miss("未命中");
        }
        List<String> badAmounts = moneyGuard.findUnknownAmounts(best.article.getAnswer());
        if (!badAmounts.isEmpty()) {
            log.warn("知识库 {} 的答案含未在价目表中的金额 {}，拒绝播报并转人工",
                    best.article.getId(), badAmounts);
            return KbReply.miss("金额校验未通过：" + String.join(",", badAmounts));
        }
        touch(best.article.getId());
        return new KbReply(true, best.article.getAnswer(), best.article.getId(), best.score, "命中");
    }

    /**
     * 打分匹配：问题原文命中 100 分，每个关键词 10 分，优先级做同分裁决。
     * 只取最高分一条——同时播报两条答案会让患者听不明白。
     */
    private Scored bestMatch(String text) {
        String normalized = normalize(text);
        Scored best = null;
        for (KbArticle article : enabledArticles()) {
            int score = 0;
            if (normalized.contains(normalize(article.getQuestion()))) {
                score += 100;
            }
            if (article.getKeywords() != null && !article.getKeywords().isBlank()) {
                for (String kw : article.getKeywords().split("[,，]")) {
                    String k = normalize(kw);
                    if (!k.isEmpty() && normalized.contains(k)) {
                        score += 10;
                    }
                }
            }
            if (score < MIN_SCORE) {
                continue;
            }
            score += Math.min(article.getPriority() == null ? 0 : article.getPriority(), 50) / 10;
            if (best == null || score > best.score) {
                best = new Scored(article, score);
            }
        }
        return best;
    }

    private List<KbArticle> enabledArticles() {
        // 租户插件自动加 tenant_id 条件
        return articleMapper.selectList(new LambdaQueryWrapper<KbArticle>()
                .eq(KbArticle::getStatus, 1)
                .last("LIMIT 500"));
    }

    private void touch(Long articleId) {
        try {
            articleMapper.update(null, new LambdaUpdateWrapper<KbArticle>()
                    .eq(KbArticle::getId, articleId)
                    .setSql("hit_count = hit_count + 1")
                    .set(KbArticle::getLastHitAt, LocalDateTime.now()));
        } catch (RuntimeException e) {
            // 统计失败不能影响回答患者
            log.warn("知识库命中计数更新失败，articleId={}", articleId, e);
        }
    }

    /** 去掉空白与常见标点，避免"能 刷 医保 吗"匹配不上 */
    private String normalize(String s) {
        return s == null ? "" : s.replaceAll("[\\s，。？！、,.?!~～\"'“”‘’]", "").toLowerCase();
    }

    private record Scored(KbArticle article, int score) {
    }

    // ------------------------------------------------------------------ 维护

    public List<KbArticle> list(String keyword, String category, Integer status) {
        LambdaQueryWrapper<KbArticle> q = new LambdaQueryWrapper<KbArticle>()
                .orderByDesc(KbArticle::getHitCount)
                .orderByDesc(KbArticle::getUpdatedAt)
                .last("LIMIT 300");
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            q.and(w -> w.like(KbArticle::getQuestion, k)
                    .or().like(KbArticle::getKeywords, k)
                    .or().like(KbArticle::getAnswer, k));
        }
        if (category != null && !category.isBlank()) {
            q.eq(KbArticle::getCategory, category);
        }
        if (status != null) {
            q.eq(KbArticle::getStatus, status);
        }
        return articleMapper.selectList(q);
    }

    public KbArticle create(KbArticleCommand cmd) {
        validate(cmd);
        Long tenantId = TenantContext.require();
        long exists = articleMapper.selectCount(new LambdaQueryWrapper<KbArticle>()
                .eq(KbArticle::getQuestion, cmd.question().trim()));
        if (exists > 0) {
            throw new BizException(40030, "该问题已存在，请直接编辑原条目");
        }
        KbArticle article = new KbArticle();
        article.setTenantId(tenantId);
        apply(article, cmd);
        article.setHitCount(0);
        article.setSource("CONSOLE");
        article.setCreatedBy(currentOperator());
        article.setCreatedAt(LocalDateTime.now());
        article.setUpdatedAt(LocalDateTime.now());
        articleMapper.insert(article);
        log.info("知识库新增：{}（门店 {}）", article.getQuestion(), tenantId);
        return article;
    }

    public KbArticle update(Long id, KbArticleCommand cmd) {
        validate(cmd);
        KbArticle article = mustExist(id);
        apply(article, cmd);
        article.setUpdatedAt(LocalDateTime.now());
        articleMapper.updateById(article);
        return article;
    }

    public void setStatus(Long id, int status) {
        mustExist(id);
        articleMapper.update(null, new LambdaUpdateWrapper<KbArticle>()
                .eq(KbArticle::getId, id)
                .set(KbArticle::getStatus, status)
                .set(KbArticle::getUpdatedAt, LocalDateTime.now()));
    }

    public void delete(Long id) {
        mustExist(id);
        articleMapper.deleteById(id);
        log.warn("知识库条目 {} 被删除（操作人 {}）", id, currentOperator());
    }

    /** 批量导入：逐条校验，重复的跳过而不整体失败 */
    public Map<String, Object> importBatch(List<KbArticleCommand> items) {
        int created = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (KbArticleCommand cmd : items) {
            try {
                create(cmd);
                created++;
            } catch (BizException e) {
                skipped++;
                errors.add(cmd.question() + "：" + e.getMessage());
            } catch (RuntimeException e) {
                skipped++;
                errors.add(cmd.question() + "：写入失败");
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("skipped", skipped);
        result.put("errors", errors.size() > 20 ? errors.subList(0, 20) : errors);
        return result;
    }

    /** 知识库概览：条数、命中情况，给运营看哪些话术真的在被用 */
    public Map<String, Object> stats() {
        List<KbArticle> all = articleMapper.selectList(null);
        long enabled = all.stream().filter(a -> a.getStatus() != null && a.getStatus() == 1).count();
        int hits = all.stream().mapToInt(a -> a.getHitCount() == null ? 0 : a.getHitCount()).sum();
        List<KbArticle> top = all.stream()
                .sorted((a, b) -> Integer.compare(
                        b.getHitCount() == null ? 0 : b.getHitCount(),
                        a.getHitCount() == null ? 0 : a.getHitCount()))
                .limit(5).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", all.size());
        result.put("enabled", enabled);
        result.put("disabled", all.size() - enabled);
        result.put("totalHits", hits);
        result.put("top", top);
        return result;
    }

    private void validate(KbArticleCommand cmd) {
        if (cmd.question() == null || cmd.question().isBlank()) {
            throw new BizException(40031, "问题不能为空");
        }
        if (cmd.answer() == null || cmd.answer().isBlank()) {
            throw new BizException(40032, "答案不能为空");
        }
        if (cmd.question().length() > 255) {
            throw new BizException(40033, "问题不能超过 255 字");
        }
        if (cmd.answer().length() > 2000) {
            throw new BizException(40034, "答案不能超过 2000 字");
        }
        if (cmd.category() != null && !cmd.category().isBlank()
                && !CATEGORIES.contains(cmd.category().trim())) {
            throw new BizException(40037, "分类只能是：" + String.join("、", CATEGORIES));
        }
    }

    private void apply(KbArticle article, KbArticleCommand cmd) {
        article.setQuestion(cmd.question().trim());
        article.setAnswer(cmd.answer().trim());
        article.setKeywords(cmd.keywords() == null ? "" : cmd.keywords().trim());
        article.setCategory(cmd.category() == null || cmd.category().isBlank()
                ? "其他" : cmd.category().trim());
        article.setPriority(cmd.priority() == null ? 0 : cmd.priority());
        article.setStatus(cmd.status() == null ? 1 : cmd.status());
    }

    private KbArticle mustExist(Long id) {
        KbArticle article = id == null ? null : articleMapper.selectById(id);
        if (article == null) {
            throw new BizException(40430, "知识库条目不存在");
        }
        return article;
    }

    private String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }
}
