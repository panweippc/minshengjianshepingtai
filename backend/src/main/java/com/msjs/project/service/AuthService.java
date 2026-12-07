package com.msjs.project.service;

import com.msjs.project.common.LoginUser;
import com.msjs.project.dto.ChangePasswordDTO;
import com.msjs.project.dto.LoginDTO;
import com.msjs.project.dto.ProfileUpdateDTO;
import com.msjs.project.vo.CaptchaVO;
import com.msjs.project.vo.LoginVO;
import com.msjs.project.vo.UserInfoVO;

/**
 * 登录鉴权服务
 */
public interface AuthService {

    /** 生成登录验证码（图片 Base64，验证码存入 Redis） */
    CaptchaVO generateCaptcha();

    /** 账号密码登录，成功签发令牌 */
    LoginVO login(LoginDTO dto, String ip);

    /** 退出登录，销毁令牌 */
    void logout(String token);

    /** 依据令牌获取登录用户（含刷新有效期） */
    LoginUser getLoginUser(String token);

    /** 当前登录用户完整信息（权限、菜单树） */
    UserInfoVO currentUserInfo();

    /** 修改当前登录用户个人资料 */
    void updateProfile(ProfileUpdateDTO dto);

    /** 修改当前登录用户登录密码（校验原密码、复杂度与历史密码） */
    void changePassword(ChangePasswordDTO dto);

    /** 生成 TOTP 绑定密钥（返回密钥与 otpauth 地址，不落库） */
    com.msjs.project.vo.TotpSetupVO setupTotp();

    /** 校验动态口令后启用 TOTP 双因素 */
    void enableTotp(String code);

    /** 关闭 TOTP 双因素（需校验登录密码与动态口令） */
    void disableTotp(String password, String code);

    /** 强制指定用户全部会话下线（改密、重置密码、停用、删除时调用） */
    void evictUserTokens(Long userId);
}
