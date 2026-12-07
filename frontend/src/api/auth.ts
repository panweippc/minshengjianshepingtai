import { get, post, put } from './request'
import type {
  CaptchaVO,
  ChangePasswordDTO,
  LoginDTO,
  LoginVO,
  ProfileUpdateDTO,
  TotpDTO,
  TotpSetupVO,
  UserInfoVO
} from '@/types/system'
import type { Result } from '@/types/common'

/** 获取登录验证码 */
export function getCaptcha() {
  return get<Result<CaptchaVO>>('/api/auth/captcha')
}

/** 登录 */
export function login(data: LoginDTO) {
  return post<Result<LoginVO>>('/api/auth/login', data)
}

/** 登出 */
export function logout() {
  return post<Result<void>>('/api/auth/logout')
}

/** 获取当前用户信息（含菜单树） */
export function getUserInfo() {
  return get<Result<UserInfoVO>>('/api/auth/info')
}

/** 修改个人资料 */
export function updateProfile(data: ProfileUpdateDTO) {
  return put<Result<void>>('/api/auth/profile', data)
}

/** 修改登录密码 */
export function changePassword(data: ChangePasswordDTO) {
  return put<Result<void>>('/api/auth/password', data)
}

/** 生成动态口令绑定密钥 */
export function setupTotp() {
  return get<Result<TotpSetupVO>>('/api/auth/totp/setup')
}

/** 启用动态口令 */
export function enableTotp(data: TotpDTO) {
  return post<Result<void>>('/api/auth/totp/enable', data)
}

/** 关闭动态口令 */
export function disableTotp(data: TotpDTO) {
  return post<Result<void>>('/api/auth/totp/disable', data)
}
