package com.chiyu.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.SysUser;
import com.chiyu.repository.SysUserMapper;
import com.chiyu.sms.SmsProperties;
import com.chiyu.sms.SmsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 登录页"忘记密码"：短信验证码证明手机号归属，再由用户自己设置新密码。
 * <p>
 * 为什么不直接把新密码短信发出去（早期版本的做法）：只要知道对方账号就能触发一次重置，
 * 对方会被踢下线并收到验证码之外的骚扰短信；更糟的是短信里的明文密码会同步到平板与云端备份，
 * 变成长期泄露源。改为验证码后，<b>拿不到手机验证码就改不了别人的密码</b>。
 * <p>
 * 三步：
 * <ol>
 *   <li>{@link #start} 发码：账号 → 绑定手机 → 6 位验证码（默认 5 分钟有效）；</li>
 *   <li>{@link #verify} 校验：验证码正确 → 一次性 ticket（默认 10 分钟）；</li>
 *   <li>{@link #commit} 改密：ticket + 新密码 → 落库并清空会话。</li>
 * </ol>
 * 防线：
 * <ul>
 *   <li>账号不存在、已停用、未绑手机，一律返回与成功相同的提示，且响应耗时补到 300ms，
 *       不给"按提示差异/耗时差异枚举客户账号"的机会；</li>
 *   <li>验证码只存摘要，最多试错 5 次即作废，防 6 位数字穷举；</li>
 *   <li>同一账号 60 秒冷却、每天 5 次；同一 IP 每小时 15 次，防被刷短信费；</li>
 *   <li>ticket 一次性且绑定用户，改密后清空 sessionId，其他设备立即失效。</li>
 * </ul>
 * 验证码与 ticket 存在本机内存：当前管理端单实例部署，重启后用户重新获取一次即可。
 * 若将来横向扩到多实例，需换成 Redis 或数据库表。
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");

    private static final SecureRandom RANDOM = new SecureRandom();

    /** 内存态超过这个量级就顺手清理过期项，避免长期运行缓慢膨胀 */
    private static final int MAX_TRACKED = 5_000;

    /** 所有分支至少耗时 300ms，让账号是否存在无法用响应时间区分 */
    private static final long MIN_RESPONSE_NANOS = 300_000_000L;

    private static final int CODE_WRONG = 40102;
    private static final int TICKET_INVALID = 40103;
    private static final int ACCOUNT_ABNORMAL = 40105;

    private final SysUserMapper userMapper;
    private final SmsService smsService;
    private final SmsProperties props;

    /** key = 规范化后的账号 */
    private final Map<String, CodeState> codes = new ConcurrentHashMap<>();
    /** key = 规范化后的账号，按自然日计数 */
    private final Map<String, DayQuota> daily = new ConcurrentHashMap<>();
    /** key = 一次性 resetToken */
    private final Map<String, ResetTicket> tickets = new ConcurrentHashMap<>();
    /** key = 客户端 IP，按小时计数 */
    private final Map<String, HourWindow> ipWindows = new ConcurrentHashMap<>();

    public PasswordResetService(SysUserMapper userMapper, SmsService smsService, SmsProperties props,
                                @org.springframework.beans.factory.annotation.Value("${chiyu.auth.demo-username:}")
                                String demoUsername) {
        this.userMapper = userMapper;
        this.smsService = smsService;
        this.props = props;
        this.demoUsername = demoUsername == null ? "" : demoUsername.trim();
    }

    private final String demoUsername;

    /**
     * 第一步：给账号绑定的手机号发验证码。
     *
     * @return 建议前端倒计时的秒数；冷却未过时是剩余秒数
     */
    public int start(String rawAccount, String clientIp) {
        long began = System.nanoTime();
        int retry = Math.max(1, props.getCooldownSeconds());
        try {
            String account = normalize(rawAccount);
            if (account.isEmpty()) {
                return retry;
            }
            if (!allowIp(clientIp)) {
                log.warn("找回密码超出 IP 限额，已忽略，IP={}", clientIp);
                return retry;
            }
            if (!allowDaily(account)) {
                log.warn("账号 {} 今日找回密码次数已达上限", maskAccount(account));
                return retry;
            }

            long now = System.currentTimeMillis();
            long cooldownMs = Math.max(0, props.getCooldownSeconds()) * 1000L;
            CodeState prev = codes.get(account);
            if (prev != null && now - prev.sentAt < cooldownMs) {
                return (int) Math.max(1, (cooldownMs - (now - prev.sentAt)) / 1000);
            }

            SysUser user = findUser(rawAccount);
            if (user == null) {
                log.info("找回密码：账号不存在或不匹配 {}", maskAccount(account));
                return retry;
            }
            if (user.getStatus() != null && user.getStatus() == 0) {
                log.info("找回密码：账号已停用 {}", maskAccount(account));
                return retry;
            }
            String phone = user.getPhone();
            if (phone == null || !PHONE.matcher(phone).matches()) {
                log.info("找回密码：账号 {} 未绑定有效手机号，无法自助找回", maskAccount(account));
                return retry;
            }

            String code = randomCode();
            try {
                smsService.sendVerifyCode(phone, code, ttlMinutes());
            } catch (Exception e) {
                // 发送失败也不能让调用方看出来：否则"发失败"就等于"这账号存在"
                log.error("找回密码验证码发送失败，账号={}", maskAccount(account), e);
                return retry;
            }
            codes.put(account, new CodeState(sha256(code), System.currentTimeMillis() + ttlMillis()));
            log.info("找回密码：已向 {} 发送验证码，账号={}", maskPhone(phone), maskAccount(account));
            return retry;
        } finally {
            purgeIfNeeded();
            sleepTo(began);
        }
    }

    /**
     * 第二步：校验验证码，通过后发放一次性重置凭证。
     */
    public String verify(String rawAccount, String rawCode) {
        String account = normalize(rawAccount);
        String code = rawCode == null ? "" : rawCode.trim();
        if (account.isEmpty() || code.isEmpty()) {
            throw new BizException(CODE_WRONG, "验证码不正确或已过期");
        }
        CodeState state = codes.get(account);
        long now = System.currentTimeMillis();
        if (state == null || now > state.expireAt) {
            codes.remove(account);
            throw new BizException(CODE_WRONG, "验证码不正确或已过期");
        }
        if (state.attempts >= maxAttempts()) {
            codes.remove(account);
            throw new BizException(CODE_WRONG, "验证码不正确或已过期");
        }
        if (!constantEquals(sha256(code), state.hash)) {
            state.attempts++;
            if (state.attempts >= maxAttempts()) {
                codes.remove(account);
                log.warn("账号 {} 验证码连续错误 {} 次，已作废", maskAccount(account), state.attempts);
            }
            throw new BizException(CODE_WRONG, "验证码不正确或已过期");
        }

        SysUser user = findUser(rawAccount);
        if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
            codes.remove(account);
            throw new BizException(ACCOUNT_ABNORMAL, "账号状态异常，请联系管理员");
        }
        codes.remove(account);

        String ticket = randomToken();
        tickets.put(ticket, new ResetTicket(user.getId(), System.currentTimeMillis() + ticketMillis()));
        log.info("找回密码：验证码校验通过，账号={}", maskAccount(account));
        return ticket;
    }

    /**
     * 第三步：用一次性凭证设置新密码。
     */
    public void commit(String rawTicket, String newPassword) {
        String ticket = rawTicket == null ? "" : rawTicket.trim();
        ResetTicket grant = ticket.isEmpty() ? null : tickets.get(ticket);
        if (grant == null || System.currentTimeMillis() > grant.expireAt) {
            tickets.remove(ticket);
            throw new BizException(TICKET_INVALID, "重置会话已失效，请重新获取验证码");
        }
        String policy = PasswordEncoder.validatePolicy(newPassword);
        if (policy != null) {
            // 凭证保留：用户改一下密码强度就能继续，不用重新收一遍短信
            throw new BizException(400, policy);
        }
        SysUser user = userMapper.selectById(grant.userId);
        if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
            tickets.remove(ticket);
            throw new BizException(ACCOUNT_ABNORMAL, "账号状态异常，请联系管理员");
        }
        if (demoUsername.equals(user.getUsername()) && !demoUsername.isEmpty()) {
            tickets.remove(ticket);
            throw new BizException(400, "体验账号的密码由平台统一维护，不能修改");
        }

        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, grant.userId)
                .set(SysUser::getPasswordHash, PasswordEncoder.encode(newPassword))
                // 用户自己设的密码，不再强制改密
                .set(SysUser::getMustChangePassword, 0)
                .set(SysUser::getFailCount, 0)
                .set(SysUser::getLockedUntil, null)
                .set(SysUser::getSessionId, null));
        tickets.remove(ticket);
        log.info("找回密码：账号 {} 已通过手机验证重置密码", maskAccount(user.getUsername()));
    }

    /**
     * 验证码能否真实送到客户手机上。{@code provider=console}（短信未接入）时为 false，
     * 前端据此直接提示"联系管理员"，而不是让客户对着一条永远不来的短信干等。
     * 只反映全局配置，与具体账号是否存在无关，不构成枚举线索。
     */
    public boolean verifyCodeDeliverable() {
        return props.verifyCodeDeliverable();
    }

    private SysUser findUser(String rawAccount) {
        String account = rawAccount == null ? "" : rawAccount.trim();
        if (account.isEmpty()) {
            return null;
        }
        SysUser byUsername = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, account)
                .last("LIMIT 1"));
        if (byUsername != null) {
            return byUsername;
        }
        List<SysUser> byPhone = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getPhone, account)
                .last("LIMIT 2"));
        // 多个账号共用一个手机号时不猜，避免把密码改到别人头上
        return byPhone.size() == 1 ? byPhone.get(0) : null;
    }

    private boolean allowIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return true;
        }
        long hour = System.currentTimeMillis() / 3_600_000L;
        HourWindow window = ipWindows.compute(ip, (k, old) -> {
            if (old == null || old.hour != hour) {
                return new HourWindow(hour);
            }
            old.count++;
            return old;
        });
        return window.count <= Math.max(1, props.getIpLimitPerHour());
    }

    private boolean allowDaily(String account) {
        LocalDate today = LocalDate.now();
        DayQuota quota = daily.compute(account, (k, old) -> {
            if (old == null || !today.equals(old.day)) {
                return new DayQuota(today);
            }
            old.count++;
            return old;
        });
        return quota.count <= Math.max(1, props.getDailyLimitPerAccount());
    }

    /** 只在超过阈值时清理，正常业务量下几乎不触发 */
    private void purgeIfNeeded() {
        long now = System.currentTimeMillis();
        long hour = now / 3_600_000L;
        LocalDate today = LocalDate.now();
        if (codes.size() > MAX_TRACKED) {
            codes.values().removeIf(c -> now > c.expireAt);
        }
        if (tickets.size() > MAX_TRACKED) {
            tickets.values().removeIf(t -> now > t.expireAt);
        }
        if (ipWindows.size() > MAX_TRACKED) {
            ipWindows.values().removeIf(w -> w.hour != hour);
        }
        if (daily.size() > MAX_TRACKED) {
            daily.values().removeIf(q -> !today.equals(q.day));
        }
    }

    /** 仅测试用：内存态跨用例隔离，避免前一条用例的冷却/计数影响后一条 */
    void clearForTest() {
        codes.clear();
        daily.clear();
        tickets.clear();
        ipWindows.clear();
    }

    private int maxAttempts() {
        return Math.max(1, props.getMaxCodeAttempts());
    }

    private long ttlMillis() {
        return Math.max(60, props.getCodeTtlSeconds()) * 1000L;
    }

    private int ttlMinutes() {
        return Math.max(1, props.getCodeTtlSeconds() / 60);
    }

    private long ticketMillis() {
        return Math.max(60, props.getTicketTtlSeconds()) * 1000L;
    }

    private String randomCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String normalize(String account) {
        return account == null ? "" : account.trim().toLowerCase(Locale.ROOT);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("验证码摘要计算失败", e);
        }
    }

    private boolean constantEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),
                b.getBytes(StandardCharsets.US_ASCII));
    }

    private void sleepTo(long beganNanos) {
        long remain = MIN_RESPONSE_NANOS - (System.nanoTime() - beganNanos);
        if (remain <= 0) {
            return;
        }
        try {
            Thread.sleep(remain / 1_000_000L, (int) (remain % 1_000_000L));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String maskPhone(String phone) {
        return phone.length() < 11 ? phone : phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private String maskAccount(String account) {
        if (PHONE.matcher(account).matches()) {
            return maskPhone(account);
        }
        return account.length() <= 2 ? account : account.charAt(0) + "**" + account.charAt(account.length() - 1);
    }

    private static final class CodeState {
        final String hash;
        final long expireAt;
        final long sentAt = System.currentTimeMillis();
        int attempts;

        CodeState(String hash, long expireAt) {
            this.hash = hash;
            this.expireAt = expireAt;
        }
    }

    private static final class ResetTicket {
        final Long userId;
        final long expireAt;

        ResetTicket(Long userId, long expireAt) {
            this.userId = userId;
            this.expireAt = expireAt;
        }
    }

    private static final class DayQuota {
        final LocalDate day;
        int count = 1;

        DayQuota(LocalDate day) {
            this.day = day;
        }
    }

    private static final class HourWindow {
        final long hour;
        int count = 1;

        HourWindow(long hour) {
            this.hour = hour;
        }
    }
}
