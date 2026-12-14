package com.chiyu.kb;

import com.chiyu.domain.ServiceItem;
import com.chiyu.repository.ServiceItemMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 知识库金额守卫。
 * <p>
 * 为什么需要它：知识库是运营手写的自然语言答案，而价格的真源是 {@code service_item}。
 * 只要有人改了价目表却忘了改话术，知识库就会播报一个错误的价格——
 * 患者拿这个价格到院，前台会很难解释。这是电话场景里最容易出事、也最难追查的一类问题。
 * <p>
 * 规则很直接：<b>答案里出现的每一个金额，都必须是该门店价目表里真实存在的价格</b>。
 * 任何一个对不上，整条答案就不播报，改为转人工。
 * 宁可少答一句，也不能报错一个价。
 */
@Component
public class MoneyGuard {

    private static final Logger log = LoggerFactory.getLogger(MoneyGuard.class);

    /** 匹配"6800 元""1.2万""9800/颗"这类金额表达 */
    private static final Pattern MONEY = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*(?:元|块|万)?");

    /** 小于这个数的数字不当作金额（如"2 小时""3 天""7 岁"），避免误伤 */
    private static final BigDecimal MIN_AMOUNT = new BigDecimal("100");

    private final ServiceItemMapper serviceItemMapper;

    public MoneyGuard(ServiceItemMapper serviceItemMapper) {
        this.serviceItemMapper = serviceItemMapper;
    }

    /**
     * 校验答案中的金额是否全部可在价目表中找到。
     *
     * @return 违规金额列表；空表示通过
     */
    public List<String> findUnknownAmounts(String answer) {
        List<String> violations = new ArrayList<>();
        if (answer == null || answer.isBlank()) {
            return violations;
        }
        Set<BigDecimal> known = knownPrices();
        if (known.isEmpty()) {
            // 价目表为空时无法校验，保守起见：只要答案里有金额就拦
            for (String token : extractAmounts(answer)) {
                violations.add(token);
            }
            return violations;
        }
        for (String token : extractAmounts(answer)) {
            BigDecimal value = new BigDecimal(token);
            boolean matched = known.stream().anyMatch(p -> p.compareTo(value) == 0);
            if (!matched) {
                violations.add(token);
            }
        }
        return violations;
    }

    /** 提取答案中的金额（≥100 的数字，支持"万"单位换算） */
    public List<String> extractAmounts(String answer) {
        List<String> result = new ArrayList<>();
        Matcher m = MONEY.matcher(answer);
        while (m.find()) {
            String numText = m.group(1);
            String unit = m.group();
            BigDecimal value;
            try {
                value = new BigDecimal(numText);
            } catch (NumberFormatException e) {
                continue;
            }
            if (unit.contains("万")) {
                value = value.multiply(new BigDecimal("10000"));
            }
            if (value.compareTo(MIN_AMOUNT) < 0) {
                continue;
            }
            result.add(value.stripTrailingZeros().toPlainString());
        }
        return result;
    }

    /**
     * 该门店价目表中出现的所有价格（含区间两端）。
     * 由租户插件自动限定在当前门店范围，无需手写 tenant_id。
     */
    private Set<BigDecimal> knownPrices() {
        Set<BigDecimal> prices = new HashSet<>();
        for (ServiceItem item : serviceItemMapper.selectList(null)) {
            if (item.getStatus() != null && item.getStatus() == 0) {
                continue;
            }
            if (item.getPriceMin() != null) {
                prices.add(item.getPriceMin());
            }
            if (item.getPriceMax() != null) {
                prices.add(item.getPriceMax());
            }
        }
        if (prices.isEmpty()) {
            log.warn("价目表为空，知识库金额校验将拒绝所有含金额的答案");
        }
        return prices;
    }
}
