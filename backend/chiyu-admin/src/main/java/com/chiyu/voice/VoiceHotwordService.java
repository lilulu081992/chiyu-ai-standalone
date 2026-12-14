package com.chiyu.voice;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Hotword;
import com.chiyu.dto.VoiceCommands.HotwordCommand;
import com.chiyu.dto.VoiceCommands.ImportCommand;
import com.chiyu.repository.HotwordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 牙科热词（迁移自「智齿云」dental_hotwords）。
 * <p>
 * 用途：语音速记时给出科室术语联想、统计高频词，帮助病历录入更准确。
 * 规则：词在门店内唯一；内置词只能停用不能删除；命中次数只增不减，用于排序。
 */
@Service
public class VoiceHotwordService {

    private static final int MAX_LIST = 500;

    private static final int MAX_IMPORT = 500;

    private final HotwordMapper mapper;

    public VoiceHotwordService(HotwordMapper mapper) {
        this.mapper = mapper;
    }

    public List<Hotword> list(String category, String keyword, Boolean enabled) {
        Long tenantId = TenantContext.require();
        String cat = trimToNull(category);
        String kw = trimToNull(keyword);
        return mapper.selectList(new LambdaQueryWrapper<Hotword>()
                .eq(Hotword::getTenantId, tenantId)
                .eq(enabled != null, Hotword::getEnabled, Boolean.TRUE.equals(enabled) ? 1 : 0)
                .eq(cat != null, Hotword::getCategory, cat)
                .like(kw != null, Hotword::getWord, kw)
                .orderByAsc(Hotword::getSortNo)
                .orderByDesc(Hotword::getHitCount)
                .last("LIMIT " + MAX_LIST));
    }

    /** 联想：只返回启用的词，按命中次数优先。 */
    public List<Hotword> suggest(String q) {
        String kw = trimToNull(q);
        if (kw == null) {
            return List.of();
        }
        return mapper.selectList(new LambdaQueryWrapper<Hotword>()
                .eq(Hotword::getTenantId, TenantContext.require())
                .eq(Hotword::getEnabled, 1)
                .like(Hotword::getWord, kw)
                .orderByDesc(Hotword::getHitCount)
                .orderByAsc(Hotword::getSortNo)
                .last("LIMIT 10"));
    }

    public record VoiceStats(long total, long enabled, long categories, long totalHits,
                             List<CategoryCount> categoryCounts) {
    }

    public record CategoryCount(String category, long count) {
    }

    public VoiceStats stats() {
        Long tenantId = TenantContext.require();
        List<Hotword> all = mapper.selectList(new LambdaQueryWrapper<Hotword>()
                .eq(Hotword::getTenantId, tenantId)
                .last("LIMIT 5000"));
        long enabled = 0;
        long hits = 0;
        Map<String, Long> byCat = new LinkedHashMap<>();
        for (Hotword h : all) {
            if (h.getEnabled() != null && h.getEnabled() == 1) {
                enabled++;
            }
            hits += h.getHitCount() == null ? 0 : h.getHitCount();
            String cat = h.getCategory() == null || h.getCategory().isBlank() ? "未分类" : h.getCategory();
            byCat.merge(cat, 1L, Long::sum);
        }
        List<CategoryCount> cats = new ArrayList<>();
        byCat.forEach((k, v) -> cats.add(new CategoryCount(k, v)));
        return new VoiceStats(all.size(), enabled, byCat.size(), hits, cats);
    }

    @Transactional
    public Hotword create(HotwordCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少热词信息");
        }
        Long tenantId = TenantContext.require();
        String word = requireWord(cmd.word());
        assertWordUnique(tenantId, word, null);
        int maxSort = nextSort(tenantId);
        Hotword h = new Hotword();
        h.setTenantId(tenantId);
        h.setWord(word);
        h.setCategory(defaultCategory(cmd.category()));
        h.setSortNo(maxSort);
        h.setBuiltin(0);
        h.setEnabled(cmd.enabled() == null || cmd.enabled() ? 1 : 0);
        h.setHitCount(0);
        h.setCreatedAt(LocalDateTime.now());
        h.setUpdatedAt(LocalDateTime.now());
        mapper.insert(h);
        return h;
    }

    @Transactional
    public Hotword update(Long id, HotwordCommand cmd) {
        Hotword h = require(id);
        if (cmd == null) {
            throw new BizException(400, "缺少热词信息");
        }
        if (trimToNull(cmd.word()) != null) {
            String word = requireWord(cmd.word());
            assertWordUnique(h.getTenantId(), word, h.getId());
            h.setWord(word);
        }
        if (cmd.category() != null) {
            h.setCategory(defaultCategory(cmd.category()));
        }
        if (cmd.enabled() != null) {
            h.setEnabled(cmd.enabled() ? 1 : 0);
        }
        h.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(h);
        return h;
    }

    @Transactional
    public void delete(Long id) {
        Hotword h = require(id);
        if (h.getBuiltin() != null && h.getBuiltin() == 1) {
            throw new BizException(400, "内置热词不能删除，可以停用");
        }
        mapper.deleteById(id);
    }

    public record ImportResult(int inserted, int skipped) {
    }

    /** 批量导入：换行/中英文逗号/分号分隔，自动去重（含库内已有）。 */
    @Transactional
    public ImportResult importWords(ImportCommand cmd) {
        if (cmd == null || trimToNull(cmd.text()) == null) {
            throw new BizException(400, "请粘贴要导入的热词");
        }
        Long tenantId = TenantContext.require();
        String[] parts = cmd.text().split("[\\n\\r,，;；]+");
        List<String> words = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String p : parts) {
            String w = trimToNull(p);
            if (w == null) {
                continue;
            }
            if (w.length() > 64) {
                throw new BizException(400, "热词「" + w.substring(0, 10) + "…」超过 64 字");
            }
            if (seen.add(w.toLowerCase(Locale.ROOT))) {
                words.add(w);
            }
        }
        if (words.isEmpty()) {
            throw new BizException(400, "没有解析到有效热词");
        }
        if (words.size() > MAX_IMPORT) {
            throw new BizException(400, "一次最多导入 " + MAX_IMPORT + " 个热词");
        }
        Set<String> existing = new HashSet<>();
        mapper.selectList(new LambdaQueryWrapper<Hotword>()
                        .eq(Hotword::getTenantId, tenantId)
                        .in(Hotword::getWord, words))
                .forEach(h -> existing.add(h.getWord().toLowerCase(Locale.ROOT)));
        String category = defaultCategory(cmd.category());
        int sort = nextSort(tenantId);
        int inserted = 0;
        int skipped = 0;
        for (String w : words) {
            if (existing.contains(w.toLowerCase(Locale.ROOT))) {
                skipped++;
                continue;
            }
            Hotword h = new Hotword();
            h.setTenantId(tenantId);
            h.setWord(w);
            h.setCategory(category);
            h.setSortNo(sort++);
            h.setBuiltin(0);
            h.setEnabled(1);
            h.setHitCount(0);
            h.setCreatedAt(LocalDateTime.now());
            h.setUpdatedAt(LocalDateTime.now());
            mapper.insert(h);
            inserted++;
        }
        return new ImportResult(inserted, skipped);
    }

    /** 命中上报：只累加存在且启用的词，返回实际累加数。 */
    @Transactional
    public int hit(List<String> words) {
        if (words == null || words.isEmpty()) {
            return 0;
        }
        Long tenantId = TenantContext.require();
        Set<String> clean = new HashSet<>();
        for (String w : words) {
            String v = trimToNull(w);
            if (v != null && v.length() <= 64) {
                clean.add(v);
            }
        }
        if (clean.isEmpty()) {
            return 0;
        }
        int affected = 0;
        for (String w : clean) {
            affected += mapper.update(null, new LambdaUpdateWrapper<Hotword>()
                    .eq(Hotword::getTenantId, tenantId)
                    .eq(Hotword::getWord, w)
                    .eq(Hotword::getEnabled, 1)
                    .setSql("hit_count = hit_count + 1")
                    .set(Hotword::getUpdatedAt, LocalDateTime.now()));
        }
        return affected;
    }

    private void assertWordUnique(Long tenantId, String word, Long excludeId) {
        Long dup = mapper.selectCount(new LambdaQueryWrapper<Hotword>()
                .eq(Hotword::getTenantId, tenantId)
                .eq(Hotword::getWord, word)
                .ne(excludeId != null, Hotword::getId, excludeId));
        if (dup != null && dup > 0) {
            throw new BizException(400, "热词「" + word + "」已存在");
        }
    }

    private int nextSort(Long tenantId) {
        Hotword last = mapper.selectOne(new LambdaQueryWrapper<Hotword>()
                .eq(Hotword::getTenantId, tenantId)
                .orderByDesc(Hotword::getSortNo)
                .last("LIMIT 1"));
        return last == null || last.getSortNo() == null ? 1 : last.getSortNo() + 1;
    }

    private Hotword require(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少热词 ID");
        }
        Hotword h = mapper.selectById(id);
        if (h == null || !TenantContext.require().equals(h.getTenantId())) {
            throw new BizException(404, "热词不存在");
        }
        return h;
    }

    private String defaultCategory(String category) {
        String c = trimToNull(category);
        return c == null ? "未分类" : c;
    }

    private String requireWord(String word) {
        String w = trimToNull(word);
        if (w == null) {
            throw new BizException(400, "请填写热词");
        }
        if (w.length() > 64) {
            throw new BizException(400, "热词不能超过 64 字");
        }
        return w;
    }

    private String trimToNull(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }
}
