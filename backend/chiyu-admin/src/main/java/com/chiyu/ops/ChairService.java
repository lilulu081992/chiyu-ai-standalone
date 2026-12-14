package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Chair;
import com.chiyu.dto.OpsCommands.ChairCommand;
import com.chiyu.repository.ChairMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 椅位（牙椅）字典。
 * <p>
 * 口腔门诊的产能单位是牙椅，不是诊室：一间诊室可放多把牙椅，排班表与利用率都要按椅位统计。
 * 本服务只维护字典，<b>不参与号源判断</b>——号源的唯一真相源仍是 {@code doctor_shift}
 * 与 {@code appointment}，椅位只是它们上面的一个可空属性。
 * <p>
 * 删除策略：一律「停用」而不是物理删除。历史排班与预约要能解析出椅位名称，
 * 物理删除会让旧数据变成孤儿引用。
 */
@Service
public class ChairService {

    /** 椅位编号允许字母、数字、下划线与短横线，长度 ≤16（与表结构一致） */
    private static final Set<Integer> STATUSES = Set.of(0, 1);

    private final ChairMapper chairMapper;

    public ChairService(ChairMapper chairMapper) {
        this.chairMapper = chairMapper;
    }

    /** 椅位列表：停用的排在后面，便于前台一眼看到可用椅位 */
    public List<Chair> list(boolean includeDisabled) {
        return chairMapper.selectList(new LambdaQueryWrapper<Chair>()
                .eq(!includeDisabled, Chair::getStatus, 1)
                .orderByAsc(Chair::getSortNo)
                .orderByAsc(Chair::getCode));
    }

    /** 椅位 id → 显示名，供排班、预约列表回填名称，避免前端逐个查 */
    public Map<Long, Chair> byId() {
        return chairMapper.selectList(new LambdaQueryWrapper<Chair>())
                .stream().collect(Collectors.toMap(Chair::getId, c -> c, (a, b) -> a, LinkedHashMap::new));
    }

    @Transactional
    public Chair save(Long id, ChairCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少椅位信息");
        }
        String code = trimToNull(cmd.code());
        Chair chair = id == null ? null : chairMapper.selectById(id);
        if (id != null && chair == null) {
            throw new BizException(404, "椅位不存在");
        }
        if (code == null) {
            if (chair != null) {
                // 编辑时不传编号视为「不改编号」，避免前端漏传把编号清空
                code = chair.getCode();
            } else {
                code = nextCode();
            }
        }
        if (!code.matches("[A-Za-z0-9_-]{1,16}")) {
            throw new BizException(400, "椅位编号只能包含字母、数字、下划线或短横线，最长 16 位");
        }
        Long duplicate = chairMapper.selectCount(new LambdaQueryWrapper<Chair>()
                .eq(Chair::getCode, code)
                .ne(id != null, Chair::getId, id));
        if (duplicate != null && duplicate > 0) {
            throw new BizException(40917, "椅位编号「" + code + "」已存在");
        }
        Integer status = cmd.status() == null ? (chair == null ? 1 : chair.getStatus()) : cmd.status();
        if (!STATUSES.contains(status)) {
            throw new BizException(400, "椅位状态只能是 1（启用）或 0（停用）");
        }

        boolean create = chair == null;
        if (create) {
            chair = new Chair();
            chair.setTenantId(TenantContext.require());
            chair.setCreatedAt(LocalDateTime.now());
        }
        chair.setCode(code);
        chair.setName(text(cmd.name(), "椅位名称", 32));
        chair.setRoom(text(cmd.room(), "诊室", 32));
        chair.setStatus(status);
        chair.setSortNo(cmd.sortNo() == null ? nextSortNo() : Math.max(0, cmd.sortNo()));
        chair.setUpdatedAt(LocalDateTime.now());
        try {
            if (create) {
                chairMapper.insert(chair);
            } else {
                chairMapper.updateById(chair);
            }
        } catch (DuplicateKeyException e) {
            // 并发保存同一编号：唯一键兜底，给出可读错误而不是数据库异常
            throw new BizException(40917, "椅位编号「" + code + "」已存在");
        }
        return chair;
    }

    /** 停用/启用。停用不影响历史数据，只是不再出现在排班候选里 */
    @Transactional
    public Chair changeStatus(Long id, Integer status) {
        Chair chair = id == null ? null : chairMapper.selectById(id);
        if (chair == null) {
            throw new BizException(404, "椅位不存在");
        }
        if (status == null || !STATUSES.contains(status)) {
            throw new BizException(400, "椅位状态只能是 1（启用）或 0（停用）");
        }
        chair.setStatus(status);
        chair.setUpdatedAt(LocalDateTime.now());
        chairMapper.updateById(chair);
        return chair;
    }

    /** 取启用中的椅位，供排班/预约写入前校验 */
    public Chair requireActive(Long chairId) {
        Chair chair = chairId == null ? null : chairMapper.selectById(chairId);
        if (chair == null) {
            throw new BizException(404, "椅位不存在");
        }
        if (chair.getStatus() != null && chair.getStatus() == 0) {
            throw new BizException(400, "椅位「" + label(chair) + "」已停用，请先在椅位管理里启用");
        }
        return chair;
    }

    public static String label(Chair chair) {
        if (chair == null) {
            return "未指定";
        }
        String name = trimToNullStatic(chair.getName());
        return name == null ? chair.getCode() : chair.getCode() + " " + name;
    }

    /** 自动编号：C1、C2…，跳过已被占用的编号 */
    private String nextCode() {
        List<Chair> all = list(true);
        Set<String> used = all.stream().map(c -> c.getCode().toUpperCase(java.util.Locale.ROOT))
                .collect(Collectors.toSet());
        for (int i = 1; i <= 999; i++) {
            String candidate = "C" + i;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        throw new BizException(400, "椅位数量已达上限，请手工指定编号");
    }

    private int nextSortNo() {
        return list(true).stream().mapToInt(c -> c.getSortNo() == null ? 0 : c.getSortNo())
                .max().orElse(0) + 1;
    }

    private static String text(String value, String label, int maxLen) {
        String t = trimToNull(value);
        if (t != null && t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String trimToNullStatic(String s) {
        return trimToNull(s);
    }
}
