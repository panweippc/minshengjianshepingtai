package com.msjs.project.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.msjs.project.common.BizException;
import com.msjs.project.common.Constants;
import com.msjs.project.common.LoginUser;
import com.msjs.project.common.PasswordPolicyUtils;
import com.msjs.project.common.TotpUtils;
import com.msjs.project.common.UserContext;
import com.msjs.project.dto.ChangePasswordDTO;
import com.msjs.project.dto.LoginDTO;
import com.msjs.project.dto.ProfileUpdateDTO;
import com.msjs.project.entity.SysMenu;
import com.msjs.project.entity.SysRegion;
import com.msjs.project.entity.SysRole;
import com.msjs.project.entity.SysUser;
import com.msjs.project.mapper.SysMenuMapper;
import com.msjs.project.mapper.SysRegionMapper;
import com.msjs.project.mapper.SysRoleMapper;
import com.msjs.project.mapper.SysUserMapper;
import com.msjs.project.service.AuthService;
import com.msjs.project.vo.CaptchaVO;
import com.msjs.project.vo.LoginVO;
import com.msjs.project.vo.TotpSetupVO;
import com.msjs.project.vo.UserInfoVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 登录鉴权服务实现
 *
 * 安全约束（等保三级）：
 * 1. 口令 + 图形验证码 + 可选 TOTP 动态口令组合鉴别；
 * 2. 登录失败 5 次锁定 15 分钟；验证码一次性使用；
 * 3. 会话 30 分钟滑动过期 + 8 小时绝对超时；
 * 4. 改密/重置/停用后强制该用户全部会话下线；
 * 5. 密码复杂度、90 天有效期、最近 5 次历史密码不可复用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    /** Redis 令牌键前缀 */
    private static final String TOKEN_KEY_PREFIX = "msjs:token:";
    /** 令牌有效期（分钟），滑动续期 */
    private static final long TOKEN_EXPIRE_MINUTES = 30;
    /** 验证码随机源（线程安全） */
    private static final SecureRandom CAPTCHA_RANDOM = new SecureRandom();
    /** 动态口令位数 */
    private static final int TOTP_CODE_LENGTH = 6;

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final SysRegionMapper regionMapper;
    private final PasswordHistoryManager passwordHistoryManager;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public CaptchaVO generateCaptcha() {
        String code = randomCaptchaCode();
        String captchaId = UUID.randomUUID().toString().replace("-", "");
        // 验证码仅存 Redis 并设置有效期，不返回明文，防止前端直接读取
        redisTemplate.opsForValue().set(Constants.CAPTCHA_KEY_PREFIX + captchaId, code,
                Constants.CAPTCHA_EXPIRE_MINUTES, TimeUnit.MINUTES);
        CaptchaVO vo = new CaptchaVO();
        vo.setCaptchaId(captchaId);
        vo.setCaptchaImage(renderCaptchaImage(code));
        return vo;
    }

    @Override
    public LoginVO login(LoginDTO dto, String ip) {
        String username = dto.getUsername() == null ? "" : dto.getUsername().trim();
        checkLoginLock(username);

        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            recordLoginFail(username);
            throw new BizException("账号或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException("账号已被停用，请联系管理员");
        }

        // TOTP 双因素：启用后必须校验动态口令，校验通过才消耗图形验证码
        if (user.getTotpEnabled() != null && user.getTotpEnabled() == 1) {
            String totpCode = dto.getTotpCode() == null ? "" : dto.getTotpCode().trim();
            if (totpCode.isBlank()) {
                throw new BizException(Constants.CODE_TOTP_REQUIRED, "请输入动态口令");
            }
            if (!TotpUtils.verify(user.getTotpSecret(), totpCode)) {
                recordLoginFail(username);
                throw new BizException("动态口令错误");
            }
        }

        verifyCaptcha(dto.getCaptchaId(), dto.getCaptchaCode());
        clearLoginFail(username);

        // 密码有效期校验：超过 90 天强制修改（不阻断登录，由前端强制跳转改密页）
        boolean pwdExpired = user.getPwdUpdatedAt() == null
                || user.getPwdUpdatedAt().plusDays(Constants.PASSWORD_MAX_AGE_DAYS).isBefore(LocalDateTime.now());
        boolean pwdChangeRequired = (user.getPwdChangeRequired() != null && user.getPwdChangeRequired() == 1)
                || pwdExpired;
        if (pwdExpired && (user.getPwdChangeRequired() == null || user.getPwdChangeRequired() != 1)) {
            userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                    .eq(SysUser::getId, user.getId())
                    .set(SysUser::getPwdChangeRequired, 1));
        }

        LoginUser loginUser = buildLoginUser(user);
        loginUser.setLoginTime(System.currentTimeMillis());
        loginUser.setPwdChangeRequired(pwdChangeRequired);
        String token = UUID.randomUUID().toString().replace("-", "");
        cacheToken(token, loginUser);
        bindUserToken(user.getId(), token);
        log.info("用户登录成功：{}，IP：{}", user.getUsername(), ip);

        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setRealName(user.getRealName());
        vo.setPwdChangeRequired(pwdChangeRequired);
        return vo;
    }

    @Override
    public void logout(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        String key = TOKEN_KEY_PREFIX + token;
        try {
            String json = redisTemplate.opsForValue().get(key);
            if (json != null) {
                LoginUser user = objectMapper.readValue(json, LoginUser.class);
                if (user.getUserId() != null) {
                    redisTemplate.opsForSet().remove(Constants.USER_TOKEN_KEY_PREFIX + user.getUserId(), token);
                }
            }
        } catch (Exception e) {
            log.warn("退出登录时解析令牌失败", e);
        }
        redisTemplate.delete(key);
    }

    @Override
    public LoginUser getLoginUser(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String key = TOKEN_KEY_PREFIX + token;
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return null;
        }
        try {
            LoginUser user = objectMapper.readValue(json, LoginUser.class);
            // 绝对超时：超过 8 小时无论是否活跃都强制重新登录
            long loginTime = user.getLoginTime() == null ? 0L : user.getLoginTime();
            if (loginTime <= 0L
                    || System.currentTimeMillis() - loginTime > TimeUnit.HOURS.toMillis(Constants.SESSION_ABSOLUTE_HOURS)) {
                redisTemplate.delete(key);
                if (user.getUserId() != null) {
                    redisTemplate.opsForSet().remove(Constants.USER_TOKEN_KEY_PREFIX + user.getUserId(), token);
                }
                return null;
            }
            // 滑动续期
            redisTemplate.expire(key, TOKEN_EXPIRE_MINUTES, TimeUnit.MINUTES);
            return user;
        } catch (Exception e) {
            log.warn("令牌解析失败", e);
            return null;
        }
    }

    @Override
    public UserInfoVO currentUserInfo() {
        LoginUser user = requireLoginUser();
        UserInfoVO vo = new UserInfoVO();
        vo.setUserId(user.getUserId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setRegionCode(user.getRegionCode());
        vo.setRoles(user.getRoleKeys());
        vo.setPerms(user.getPerms());
        vo.setDataScope(user.getDataScope());

        // 姓名、手机号、状态、创建时间以数据库为准，避免个人资料修改后缓存与页面不一致
        SysUser current = userMapper.selectById(user.getUserId());
        if (current != null) {
            vo.setRealName(current.getRealName());
            vo.setPhone(current.getPhone());
            vo.setStatus(current.getStatus());
            vo.setCreateTime(current.getCreateTime());
            vo.setPwdChangeRequired(current.getPwdChangeRequired() != null && current.getPwdChangeRequired() == 1);
            vo.setTotpEnabled(current.getTotpEnabled() != null && current.getTotpEnabled() == 1);
        }

        if (user.getRegionCode() != null) {
            SysRegion region = regionMapper.selectOne(new LambdaQueryWrapper<SysRegion>()
                    .eq(SysRegion::getCode, user.getRegionCode()));
            vo.setRegionName(region == null ? null : region.getName());
            vo.setRegionLevel(region == null ? null : region.getLevel());
        }

        // 可见菜单树：admin 全量，其余按角色关联
        List<SysMenu> menus;
        if (user.isAdmin()) {
            menus = menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                    .eq(SysMenu::getStatus, 1).orderByAsc(SysMenu::getSort));
        } else {
            menus = menuMapper.selectMenusByUserId(user.getUserId());
        }
        // 前端路由只需目录与菜单
        vo.setMenus(buildTree(menus.stream()
                .filter(m -> !"F".equals(m.getMenuType()))
                .collect(Collectors.toList())));
        return vo;
    }

    @Override
    public void updateProfile(ProfileUpdateDTO dto) {
        LoginUser loginUser = requireLoginUser();
        // 使用 UpdateWrapper 显式 set，支持将联系电话清空为 null
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, loginUser.getUserId())
                .set(SysUser::getRealName, dto.getRealName())
                .set(SysUser::getPhone, dto.getPhone()));
    }

    @Override
    public void changePassword(ChangePasswordDTO dto) {
        LoginUser loginUser = requireLoginUser();
        SysUser exist = userMapper.selectById(loginUser.getUserId());
        if (exist == null) {
            throw new BizException("用户不存在");
        }
        if (!passwordEncoder.matches(dto.getOldPassword(), exist.getPassword())) {
            throw new BizException("原密码不正确");
        }
        if (dto.getOldPassword().equals(dto.getNewPassword())) {
            throw new BizException("新密码不能与原密码相同");
        }
        PasswordPolicyUtils.validate(dto.getNewPassword());
        passwordHistoryManager.check(exist.getId(), dto.getNewPassword());

        String newHash = passwordEncoder.encode(dto.getNewPassword());
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, exist.getId())
                .set(SysUser::getPassword, newHash)
                .set(SysUser::getPwdUpdatedAt, LocalDateTime.now())
                .set(SysUser::getPwdChangeRequired, 0));
        passwordHistoryManager.record(exist.getId(), newHash);
        // 改密后强制该用户全部会话下线，要求重新登录
        evictUserTokens(exist.getId());
        log.info("用户修改密码成功：{}", exist.getUsername());
    }

    @Override
    public TotpSetupVO setupTotp() {
        LoginUser loginUser = requireLoginUser();
        String secret = TotpUtils.generateSecret();
        redisTemplate.opsForValue().set(Constants.TOTP_SETUP_KEY_PREFIX + loginUser.getUserId(), secret,
                Constants.TOTP_SETUP_EXPIRE_MINUTES, TimeUnit.MINUTES);
        TotpSetupVO vo = new TotpSetupVO();
        vo.setSecret(secret);
        vo.setOtpauthUrl(TotpUtils.buildOtpAuthUrl(secret, loginUser.getUsername()));
        return vo;
    }

    @Override
    public void enableTotp(String code) {
        LoginUser loginUser = requireLoginUser();
        String key = Constants.TOTP_SETUP_KEY_PREFIX + loginUser.getUserId();
        String secret = redisTemplate.opsForValue().get(key);
        if (secret == null) {
            throw new BizException("绑定已过期，请重新生成密钥");
        }
        if (code == null || !code.matches("\\d{" + TOTP_CODE_LENGTH + "}")
                || !TotpUtils.verify(secret, code)) {
            throw new BizException("动态口令错误，请核对认证器时间后重试");
        }
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, loginUser.getUserId())
                .set(SysUser::getTotpSecret, secret)
                .set(SysUser::getTotpEnabled, 1));
        redisTemplate.delete(key);
        log.info("用户启用 TOTP 双因素：{}", loginUser.getUsername());
    }

    @Override
    public void disableTotp(String password, String code) {
        LoginUser loginUser = requireLoginUser();
        SysUser exist = userMapper.selectById(loginUser.getUserId());
        if (exist == null) {
            throw new BizException("用户不存在");
        }
        if (password == null || !passwordEncoder.matches(password, exist.getPassword())) {
            throw new BizException("登录密码不正确");
        }
        if (exist.getTotpEnabled() == null || exist.getTotpEnabled() != 1) {
            throw new BizException("当前未启用动态口令");
        }
        if (code == null || !TotpUtils.verify(exist.getTotpSecret(), code)) {
            throw new BizException("动态口令错误");
        }
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, exist.getId())
                .set(SysUser::getTotpSecret, null)
                .set(SysUser::getTotpEnabled, 0));
        log.info("用户关闭 TOTP 双因素：{}", exist.getUsername());
    }

    @Override
    public void evictUserTokens(Long userId) {
        if (userId == null) {
            return;
        }
        String setKey = Constants.USER_TOKEN_KEY_PREFIX + userId;
        Set<String> tokens = redisTemplate.opsForSet().members(setKey);
        if (tokens != null) {
            for (String token : tokens) {
                redisTemplate.delete(TOKEN_KEY_PREFIX + token);
            }
        }
        redisTemplate.delete(setKey);
    }

    /** 登录失败锁定检查：达到阈值后拒绝登录 */
    private void checkLoginLock(String username) {
        String key = Constants.LOGIN_FAIL_KEY_PREFIX + username;
        String value = redisTemplate.opsForValue().get(key);
        if (value != null) {
            int times = Integer.parseInt(value);
            if (times >= Constants.LOGIN_FAIL_MAX_TIMES) {
                Long expire = redisTemplate.getExpire(key, TimeUnit.MINUTES);
                throw new BizException("登录失败次数过多，账号已锁定，请 "
                        + (expire == null || expire <= 0 ? Constants.LOGIN_LOCK_MINUTES : expire) + " 分钟后重试");
            }
        }
    }

    /** 记录一次登录失败，达到阈值时重置锁定窗口 */
    private void recordLoginFail(String username) {
        String key = Constants.LOGIN_FAIL_KEY_PREFIX + username;
        Long times = redisTemplate.opsForValue().increment(key);
        if (times != null && times == 1) {
            redisTemplate.expire(key, Constants.LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
        } else if (times != null && times >= Constants.LOGIN_FAIL_MAX_TIMES) {
            redisTemplate.expire(key, Constants.LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
        }
        log.warn("登录失败：{}，累计失败 {} 次", username, times);
    }

    /** 登录成功后清除失败计数 */
    private void clearLoginFail(String username) {
        redisTemplate.delete(Constants.LOGIN_FAIL_KEY_PREFIX + username);
    }

    /** 校验验证码：一次性使用，校验后立即删除，防止暴力枚举与重放 */
    private void verifyCaptcha(String captchaId, String captchaCode) {
        if (captchaId == null || captchaId.isBlank() || captchaCode == null || captchaCode.isBlank()) {
            throw new BizException("请输入验证码");
        }
        String key = Constants.CAPTCHA_KEY_PREFIX + captchaId;
        String expected = redisTemplate.opsForValue().get(key);
        // 一次性使用：无论校验成功与否立即删除，杜绝重放
        redisTemplate.delete(key);
        if (expected == null) {
            throw new BizException("验证码已过期，请重新获取");
        }
        if (!expected.equalsIgnoreCase(captchaCode.trim())) {
            throw new BizException("验证码错误");
        }
    }

    /** 生成随机验证码字符 */
    private String randomCaptchaCode() {
        StringBuilder sb = new StringBuilder(Constants.CAPTCHA_CODE_LENGTH);
        for (int i = 0; i < Constants.CAPTCHA_CODE_LENGTH; i++) {
            sb.append(Constants.CAPTCHA_CHARS.charAt(CAPTCHA_RANDOM.nextInt(Constants.CAPTCHA_CHARS.length())));
        }
        return sb.toString();
    }

    /**
     * 绘制验证码图片
     * 安全要求：加入干扰线与噪点，避免被简单 OCR 直接识别；仅返回 Base64 图片，不携带明文
     */
    private String renderCaptchaImage(String code) {
        int width = Constants.CAPTCHA_IMAGE_WIDTH;
        int height = Constants.CAPTCHA_IMAGE_HEIGHT;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(245, 247, 250));
            g.fillRect(0, 0, width, height);

            // 干扰线
            for (int i = 0; i < Constants.CAPTCHA_CODE_LENGTH; i++) {
                g.setColor(new Color(150 + CAPTCHA_RANDOM.nextInt(80),
                        160 + CAPTCHA_RANDOM.nextInt(70),
                        180 + CAPTCHA_RANDOM.nextInt(60)));
                g.drawLine(CAPTCHA_RANDOM.nextInt(width), CAPTCHA_RANDOM.nextInt(height),
                        CAPTCHA_RANDOM.nextInt(width), CAPTCHA_RANDOM.nextInt(height));
            }

            int fontSize = height * 3 / 5;
            int step = width / (Constants.CAPTCHA_CODE_LENGTH + 1);
            int baseY = height * 3 / 4;
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, fontSize));
            for (int i = 0; i < code.length(); i++) {
                g.setColor(new Color(30 + CAPTCHA_RANDOM.nextInt(60),
                        70 + CAPTCHA_RANDOM.nextInt(50),
                        150 + CAPTCHA_RANDOM.nextInt(50)));
                int x = (i + 1) * step - step / 3 + CAPTCHA_RANDOM.nextInt(step / 3);
                int y = baseY + CAPTCHA_RANDOM.nextInt(Constants.CAPTCHA_CODE_LENGTH);
                g.drawString(String.valueOf(code.charAt(i)), x, y);
            }
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new BizException("验证码图片生成失败");
        }
    }

    /** 获取当前登录用户，未登录抛出业务异常 */
    private LoginUser requireLoginUser() {
        LoginUser user = UserContext.get();
        if (user == null) {
            throw new BizException(401, "未登录或登录已过期，请重新登录");
        }
        return user;
    }

    /** 构建登录用户：聚合角色、权限、数据范围 */
    private LoginUser buildLoginUser(SysUser user) {
        LoginUser loginUser = new LoginUser();
        loginUser.setUserId(user.getId());
        loginUser.setUsername(user.getUsername());
        loginUser.setRealName(user.getRealName());
        loginUser.setRegionCode(user.getRegionCode());

        List<SysRole> roles = roleMapper.selectRolesByUserId(user.getId());
        Set<String> roleKeys = roles.stream().map(SysRole::getRoleKey).collect(Collectors.toSet());
        loginUser.setRoleKeys(roleKeys);

        // 数据权限范围取最宽松（数值最小）
        Integer scope = roles.stream().map(SysRole::getDataScope)
                .filter(s -> s != null).min(Integer::compareTo).orElse(3);
        loginUser.setDataScope(scope);

        if (roleKeys.contains("admin")) {
            loginUser.setPerms(Set.of("*"));
        } else {
            List<SysMenu> menus = menuMapper.selectMenusByUserId(user.getId());
            Set<String> perms = menus.stream().map(SysMenu::getPerm)
                    .filter(p -> p != null && !p.isBlank()).collect(Collectors.toSet());
            loginUser.setPerms(perms.isEmpty() ? new HashSet<>() : perms);
        }
        return loginUser;
    }

    private void cacheToken(String token, LoginUser user) {
        try {
            redisTemplate.opsForValue().set(TOKEN_KEY_PREFIX + token,
                    objectMapper.writeValueAsString(user), TOKEN_EXPIRE_MINUTES, TimeUnit.MINUTES);
        } catch (Exception e) {
            throw new BizException("令牌签发失败：" + e.getMessage());
        }
    }

    /** 绑定用户与令牌（集合），用于强制下线 */
    private void bindUserToken(Long userId, String token) {
        String key = Constants.USER_TOKEN_KEY_PREFIX + userId;
        redisTemplate.opsForSet().add(key, token);
        redisTemplate.expire(key, Constants.SESSION_ABSOLUTE_HOURS, TimeUnit.HOURS);
    }

    /** 菜单树组装 */
    private List<SysMenu> buildTree(List<SysMenu> menus) {
        Map<Long, SysMenu> map = new LinkedHashMap<>();
        menus.forEach(m -> map.put(m.getId(), m));
        List<SysMenu> roots = new ArrayList<>();
        for (SysMenu m : map.values()) {
            if (m.getParentId() == null || m.getParentId() == 0 || !map.containsKey(m.getParentId())) {
                roots.add(m);
            } else {
                SysMenu parent = map.get(m.getParentId());
                if (parent.getChildren() == null) {
                    parent.setChildren(new ArrayList<>());
                }
                parent.getChildren().add(m);
            }
        }
        return roots;
    }
}
