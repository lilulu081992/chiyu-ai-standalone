package com.chiyu.merchant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.PasswordEncoder;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.domain.SysUser;
import com.chiyu.domain.SysUserTenant;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.AccountCommand;
import com.chiyu.dto.AccountUpdateCommand;
import com.chiyu.dto.AccountView;
import com.chiyu.dto.InitialCredential;
import com.chiyu.dto.UserBrief;
import com.chiyu.repository.SysUserMapper;
import com.chiyu.repository.SysUserTenantMapper;
import com.chiyu.repository.TenantMapper;
import com.chiyu.sms.SmsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 账号开通与维护。
 * <p>
 * 关键约束：
 * <ul>
 *   <li>平台管理员可维护所有商户账号；商户管理员只能维护<b>自己门店范围内</b>的账号</li>
 *   <li>任何人都不能停用自己的账号（避免把自己锁在门外）</li>
 *   <li>平台账号的密码只能由本人修改，运营也不能重置——防止"运营能假冒客户"</li>
 *   <li>同一手机号在多家门店任职时不重复建号，只追加门店授权（连锁场景）</li>
 * </ul>
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");

    private final SysUserMapper userMapper;
    private final SysUserTenantMapper userTenantMapper;
    private final TenantMapper tenantMapper;
    private final SmsService smsService;

    public AccountService(SysUserMapper userMapper,
                          SysUserTenantMapper userTenantMapper,
                          TenantMapper tenantMapper,
                          SmsService smsService) {
        this.userMapper = userMapper;
        this.userTenantMapper = userTenantMapper;
        this.tenantMapper = tenantMapper;
        this.smsService = smsService;
    }

    /** 当前门店下的账号（含在该门店任职的全部人） */
    public List<AccountView> listForTenant(Long tenantId) {
        List<SysUserTenant> links = userTenantMapper.selectList(
                new LambdaQueryWrapper<SysUserTenant>().eq(SysUserTenant::getTenantId, tenantId));
        return toViews(links);
    }

    /** 一组门店下的账号（商户详情用），按账号去重 */
    public List<AccountView> listForTenants(Collection<Long> tenantIds) {
        if (tenantIds == null || tenantIds.isEmpty()) {
            return List.of();
        }
        List<SysUserTenant> links = userTenantMapper.selectList(
                new LambdaQueryWrapper<SysUserTenant>().in(SysUserTenant::getTenantId, tenantIds));
        return toViews(links);
    }

    /**
     * 在指定门店范围内开通账号。
     * <p>
     * 用户名已存在时不再报错，而是把该账号加入所选门店——连锁客户常出现同一个人管多家店，
     * 每次都拒绝会逼着运营去造重复账号。
     */
    @Transactional
    public InitialCredential createForTenants(Collection<Long> tenantIds, AccountCommand cmd) {
        if (!RoleCode.isTenantRole(cmd.roleCode())) {
            throw new BizException(40010, "只能开通商户管理员或门店员工角色");
        }
        if (tenantIds == null || tenantIds.isEmpty()) {
            throw new BizException(40011, "请至少选择一个门店");
        }
        List<Tenant> stores = tenantMapper.selectBatchIds(tenantIds);
        if (stores.size() != tenantIds.size()) {
            throw new BizException(40012, "包含不存在的门店");
        }

        String username = cmd.username().trim();
        SysUser existing = userMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (existing != null) {
            if (!AuthUser.TYPE_MERCHANT.equals(existing.getUserType())) {
                throw new BizException(40013, "该登录名已被平台账号占用，请换一个（建议用手机号）");
            }
            if (existing.getStatus() != null && existing.getStatus() == 0) {
                throw new BizException(40014, "该账号已停用，请先启用或改用其他登录名");
            }
            int added = grant(existing.getId(), tenantIds, cmd.roleCode());
            log.info("账号 {} 追加门店授权 {} 个", username, added);
            return new InitialCredential(username, null,
                    "账号已存在，已加入所选 " + added + " 家门店，请沿用原密码登录");
        }

        String initial = PasswordEncoder.randomInitialPassword();
        // 手机号与登录名相同（历史调用方常用登录名兜底）时按登录名处理；
        // 只有单独填了不同的手机号才做强校验，避免把非手机号登录名误判成坏号码
        String phone = username;
        if (cmd.phone() != null && !cmd.phone().isBlank() && !cmd.phone().trim().equals(username)) {
            phone = requirePhoneIfPresent(cmd.phone());
        }
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(PasswordEncoder.encode(initial));
        user.setDisplayName(blankTo(cmd.displayName(), username));
        user.setPhone(phone);
        user.setUserType(AuthUser.TYPE_MERCHANT);
        user.setStatus(1);
        user.setMustChangePassword(1);
        user.setFailCount(0);
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);

        grant(user.getId(), tenantIds, cmd.roleCode());
        log.info("开通账号 {}，授权门店 {} 个，角色 {}", username, tenantIds.size(), cmd.roleCode());
        boolean smsSent = notifySafely(user.getPhone(),
                () -> smsService.sendAccountCreated(user.getPhone(), username, initial));
        String message = smsSent
                ? "初始密码已通过短信发送至 " + maskPhone(user.getPhone()) + "，客户首次登录须修改密码"
                : "初始密码仅显示这一次，请立即交给客户；客户首次登录须修改密码";
        return new InitialCredential(username, initial, message);
    }

    /**
     * 重置密码。新密码在返回中只出现一次。
     */
    public InitialCredential resetPassword(Long userId) {
        SysUser target = mustExist(userId);
        // 先判类型再判授权：平台账号连"能不能操作"都无需讨论，
        // 统一在这里挡掉，避免错误信息随授权关系变化而变味
        if (AuthUser.TYPE_PLATFORM.equals(target.getUserType())) {
            throw new BizException(40015, "平台账号密码只能由本人修改");
        }
        assertCanManage(target);
        String initial = PasswordEncoder.randomInitialPassword();
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getPasswordHash, PasswordEncoder.encode(initial))
                .set(SysUser::getMustChangePassword, 1)
                .set(SysUser::getFailCount, 0)
                .set(SysUser::getLockedUntil, null)
                .set(SysUser::getSessionId, null));
        log.info("重置账号 {} 的密码（操作人 {}）", target.getUsername(), AuthContext.require().username());
        boolean smsSent = notifySafely(target.getPhone(),
                () -> smsService.sendPasswordReset(target.getPhone(), initial));
        String message = smsSent
                ? "旧密码已失效，新密码已通过短信发送至 " + maskPhone(target.getPhone()) + "；同时已解除登录锁定"
                : "旧密码已失效，新密码仅显示这一次；同时已解除登录锁定";
        return new InitialCredential(target.getUsername(), initial, message);
    }

    /** 启用/停用账号 */
    public void setStatus(Long userId, int status) {
        SysUser target = mustExist(userId);
        if (AuthUser.TYPE_PLATFORM.equals(target.getUserType())) {
            throw new BizException(40016, "平台账号不允许在业务界面停用");
        }
        if (target.getId().equals(AuthContext.require().userId())) {
            throw new BizException(40017, "不能停用自己的账号");
        }
        assertCanManage(target);
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getStatus, status));
        log.info("账号 {} 状态改为 {}", target.getUsername(), status);
    }

    /** 追加门店授权，返回新增加的数量 */
    private int grant(Long userId, Collection<Long> tenantIds, String roleCode) {
        Set<Long> already = userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                        .eq(SysUserTenant::getUserId, userId))
                .stream().map(SysUserTenant::getTenantId).collect(Collectors.toSet());
        int added = 0;
        for (Long tenantId : new LinkedHashSet<>(tenantIds)) {
            if (already.contains(tenantId)) {
                continue;
            }
            SysUserTenant link = new SysUserTenant();
            link.setUserId(userId);
            link.setTenantId(tenantId);
            link.setRoleCode(roleCode);
            link.setStatus(1);
            link.setCreatedAt(LocalDateTime.now());
            userTenantMapper.insert(link);
            added++;
        }
        return added;
    }

    /**
     * 对象级授权：商户管理员只能操作与自己有交集的门店账号。
     * 只靠接口上的权限点是不够的——有 account:manage 不代表能管<b>别人的</b>账号。
     */
    private void assertCanManage(SysUser target) {
        AuthUser me = AuthContext.require();
        if (me.isPlatform()) {
            return;
        }
        Set<Long> targetTenants = tenantIdsOf(target.getId());
        if (targetTenants.stream().noneMatch(me.tenantIds()::contains)) {
            throw new BizException(40303, "无权操作其他门店的账号");
        }
    }

    private Set<Long> tenantIdsOf(Long userId) {
        return userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                        .eq(SysUserTenant::getUserId, userId))
                .stream().map(SysUserTenant::getTenantId).collect(Collectors.toSet());
    }

    private SysUser mustExist(Long userId) {
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(40402, "账号不存在");
        }
        return user;
    }

    private List<AccountView> toViews(List<SysUserTenant> links) {
        if (links.isEmpty()) {
            return List.of();
        }
        Map<Long, List<String>> rolesByUser = links.stream().collect(Collectors.groupingBy(
                SysUserTenant::getUserId,
                Collectors.mapping(l -> RoleCode.nameOf(l.getRoleCode()), Collectors.toList())));
        Set<Long> tenantIds = links.stream().map(SysUserTenant::getTenantId).collect(Collectors.toSet());
        Map<Long, String> tenantNames = tenantMapper.selectBatchIds(tenantIds).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName));

        List<AccountView> views = new ArrayList<>();
        for (Long userId : rolesByUser.keySet()) {
            SysUser user = userMapper.selectById(userId);
            if (user == null) {
                continue;
            }
            List<String> myTenantNames = links.stream()
                    .filter(l -> l.getUserId().equals(userId))
                    .map(l -> tenantNames.getOrDefault(l.getTenantId(), "未知门店"))
                    .distinct().toList();
            List<String> roleNames = rolesByUser.get(userId);
            views.add(new AccountView(user.getId(), user.getUsername(), user.getDisplayName(),
                    user.getPhone(), user.getUserType(), user.getStatus(),
                    links.stream().filter(l -> l.getUserId().equals(userId))
                            .map(SysUserTenant::getRoleCode).findFirst().orElse(null),
                    String.join("/", roleNames),
                    String.join("、", myTenantNames),
                    user.getLastLoginAt(),
                    user.getMustChangePassword() != null && user.getMustChangePassword() == 1));
        }
        return views;
    }


    // ==================== v4：账号维护增强 ====================

    /**
     * 编辑账号资料、调整角色与门店范围。
     * <p>
     * 三个约束：
     * <ul>
     *   <li>字段为空表示"不修改"，不是"清空"——前端漏传不该抹掉客户姓名</li>
     *   <li>门店范围必须是调用者有权管理的，否则就是提权入口</li>
     *   <li>角色只能改成商户侧角色，平台角色不给通过界面分配</li>
     * </ul>
     */
    @Transactional
    public AccountView update(Long userId, AccountUpdateCommand cmd) {
        SysUser target = mustExist(userId);
        if (AuthUser.TYPE_PLATFORM.equals(target.getUserType())) {
            throw new BizException(40018, "平台账号资料请在平台侧维护");
        }
        assertCanManage(target);
        if (cmd.roleCode() != null && !RoleCode.isTenantRole(cmd.roleCode())) {
            throw new BizException(40019, "角色只能是商户管理员或门店员工");
        }

        if (cmd.displayName() != null) {
            target.setDisplayName(cmd.displayName().isBlank() ? target.getUsername() : cmd.displayName().trim());
        }
        if (cmd.phone() != null && !cmd.phone().isBlank()) {
            target.setPhone(requirePhoneIfPresent(cmd.phone()));
        }
        userMapper.updateById(target);

        boolean resetScope = cmd.tenantIds() != null && !cmd.tenantIds().isEmpty();
        if (resetScope) {
            Set<Long> scope = new LinkedHashSet<>(cmd.tenantIds());
            AuthUser me = AuthContext.require();
            if (!me.isPlatform()) {
                for (Long tenantId : scope) {
                    if (!me.canAccessTenant(tenantId)) {
                        throw new BizException(40304, "无权把账号授权到你不管的门店：" + tenantId);
                    }
                }
            }
            Set<Long> existing = tenantIdsOf(userId);
            for (Long tenantId : existing) {
                if (!scope.contains(tenantId)) {
                    userTenantMapper.delete(new LambdaQueryWrapper<SysUserTenant>()
                            .eq(SysUserTenant::getUserId, userId)
                            .eq(SysUserTenant::getTenantId, tenantId));
                }
            }
            grant(userId, scope, cmd.roleCode() == null ? RoleCode.STAFF : cmd.roleCode());
        }
        if (cmd.roleCode() != null) {
            // 只改角色、不改门店：逐条更新已有授权
            for (SysUserTenant link : userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                    .eq(SysUserTenant::getUserId, userId))) {
                if (!cmd.roleCode().equals(link.getRoleCode())) {
                    userTenantMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SysUserTenant>()
                            .eq(SysUserTenant::getId, link.getId())
                            .set(SysUserTenant::getRoleCode, cmd.roleCode()));
                }
            }
        }
        log.info("账号 {} 资料已更新（操作人 {}）", target.getUsername(), AuthContext.require().username());
        return toViews(userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                .eq(SysUserTenant::getUserId, userId))).stream().findFirst().orElse(null);
    }

    /** 解除登录锁定。客户连续输错 5 次被锁 15 分钟，运营要能立即解开 */
    public void unlock(Long userId) {
        SysUser target = mustExist(userId);
        assertCanManage(target);
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, userId)
                .set(SysUser::getFailCount, 0)
                .set(SysUser::getLockedUntil, null));
        log.info("账号 {} 已解锁（操作人 {}）", target.getUsername(), AuthContext.require().username());
    }

    /**
     * 跨商户搜索账号（平台侧用）。
     * <p>
     * 支持"客户说登不上，但不知道该在哪家店"的场景：一个手机号可能同时在多家门店任职。
     */
    public List<AccountView> search(String keyword) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUserType, AuthUser.TYPE_MERCHANT)
                .orderByDesc(SysUser::getCreatedAt)
                .last("LIMIT 200");
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            q.and(w -> w.like(SysUser::getUsername, k)
                    .or().like(SysUser::getDisplayName, k)
                    .or().like(SysUser::getPhone, k));
        }
        List<SysUser> users = userMapper.selectList(q);
        if (users.isEmpty()) {
            return List.of();
        }
        List<Long> ids = users.stream().map(SysUser::getId).toList();
        List<AccountView> views = new ArrayList<>(toViews(userTenantMapper.selectList(
                new LambdaQueryWrapper<SysUserTenant>().in(SysUserTenant::getUserId, ids))));
        // 没有任何门店授权的账号也要能搜到，否则运营会以为账号没建成
        Set<Long> covered = views.stream().map(AccountView::id).collect(Collectors.toSet());
        for (SysUser user : users) {
            if (!covered.contains(user.getId())) {
                views.add(toView(user));
            }
        }
        return views;
    }

    private AccountView toView(SysUser user) {
        return new AccountView(user.getId(), user.getUsername(), user.getDisplayName(), user.getPhone(),
                user.getUserType(), user.getStatus(), null, "未授权门店", "—",
                user.getLastLoginAt(),
                user.getMustChangePassword() != null && user.getMustChangePassword() == 1);
    }

    /**
     * 短信通知失败不能影响账号开通/重置本身：账号已经建好、密码已经生效，
     * 运营仍能在界面上看到一次性密码，所以这里只记录告警。
     */
    /** 手机号只在填写时校验；未填写时仍允许用登录名兜底，兼容非手机号账号 */
    private String requirePhoneIfPresent(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String phone = raw.trim();
        if (!PHONE.matcher(phone).matches()) {
            throw new BizException(400, "手机号格式不正确，请输入 11 位大陆手机号");
        }
        return phone;
    }

    private boolean notifySafely(String phone, Runnable send) {
        if (phone == null || !phone.matches("1[3-9]\\d{9}")) {
            return false;
        }
        try {
            send.run();
            return true;
        } catch (Exception e) {
            log.warn("账号短信通知发送失败：{}", e.getMessage());
            return false;
        }
    }

    private String maskPhone(String phone) {
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
