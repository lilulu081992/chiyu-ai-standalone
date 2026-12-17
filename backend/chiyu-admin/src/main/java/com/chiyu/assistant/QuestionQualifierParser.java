package com.chiyu.assistant;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从问句里抽取「时间 / 医生 / 门店」限定词（P1-6）。
 * <p>
 * 这里只做<b>提示与收窄展示</b>，绝不拿这些词去查别的数据：
 * 门店始终来自 TenantContext，医生范围始终来自 DataScopeResolver。
 * 指标方法看不到这些词，因此不会绕过门店隔离。
 */
@Component
public class QuestionQualifierParser {

    public record Qualifiers(String period, String doctorKeyword, String storeKeyword) {
    }

    private static final Pattern YEAR = Pattern.compile("(20\\d{2})\\s*年");
    private static final Pattern DOCTOR = Pattern.compile("([\\u4e00-\\u9fa5]{1,3})(医生|主任|大夫|医师)");
    private static final Pattern STORE = Pattern.compile("([\\u4e00-\\u9fa5A-Za-z0-9]{2,10}?)(店|分院|门诊)");
    private static final List<String> GENERIC_STORES = List.of("门店", "本店", "店铺", "这家店", "那家店", "所有店");
    /** 候选店名前缀是这些词，说明抓到的是频率/时间/指代，而不是店名（如「今年每月到店」） */
    private static final List<String> NON_STORE_STARTS =
            List.of("这", "那", "哪", "每", "各", "该", "其", "别", "所", "全", "本", "单", "多", "几", "附近", "今天", "明天", "昨天",
                    "今年", "去年", "前年", "明年", "本月", "上月", "这个月", "上个月", "每天", "每月", "每周", "每年", "全年", "最近", "目前");
    /** 候选店名结尾是这些字，通常是「到店 / 进店 / 开店 / 门店」这类动作，不是店名 */
    private static final List<String> NON_STORE_ENDS =
            List.of("到", "进", "来", "离", "开", "闭", "在", "逛", "入", "回", "去", "的", "找", "看", "门", "家");
    /** 这些字出现在医生候选里，说明抓到的是"各位医生/今年医生"这类泛称而不是姓名 */
    private static final List<String> GENERIC_DOCTOR_MARKS =
            List.of("位", "各", "每", "今", "去", "前", "年", "月", "店", "这", "那", "哪", "所", "有");

    public Qualifiers parse(String question) {
        String q = question == null ? "" : question.trim();
        String store = parseStore(q);
        // 先把门店名摘掉，否则「望京店李主任」会被连成一个四字"医生姓名"
        String withoutStore = store == null ? q : q.replace(store, "");
        return new Qualifiers(parsePeriod(q), parseDoctor(withoutStore), store);
    }

    /** 只识别明确的时间词；没写就返回 null，表示沿用指标默认口径。 */
    private String parsePeriod(String q) {
        Matcher year = YEAR.matcher(q);
        if (year.find()) {
            return year.group(1) + "年";
        }
        if (q.contains("上个月") || q.contains("上月")) {
            return "上个月";
        }
        if (q.contains("这个月") || q.contains("本月")) {
            return "本月";
        }
        if (q.contains("前年")) {
            return "前年";
        }
        if (q.contains("去年")) {
            return "去年";
        }
        if (q.contains("今年")) {
            return "今年";
        }
        return null;
    }

    private String parseDoctor(String q) {
        Matcher m = DOCTOR.matcher(q);
        while (m.find()) {
            String hit = m.group();
            if (hit.startsWith("的")
                    || GENERIC_DOCTOR_MARKS.stream().anyMatch(hit::contains)) {
                continue;
            }
            return hit;
        }
        return null;
    }

    private String parseStore(String q) {
        Matcher m = STORE.matcher(q);
        while (m.find()) {
            String hit = m.group();
            if (GENERIC_STORES.contains(hit) || hit.startsWith("的")) {
                continue;
            }
            String suffix = m.group(2);
            String name = hit.substring(0, hit.length() - suffix.length());
            if (NON_STORE_STARTS.stream().anyMatch(name::startsWith)
                    || NON_STORE_ENDS.stream().anyMatch(name::endsWith)) {
                continue;
            }
            return hit;
        }
        return null;
    }
}
