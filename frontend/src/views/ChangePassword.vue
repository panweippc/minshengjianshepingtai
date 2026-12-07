<template>
  <div class="change-pwd-page">
    <el-card class="change-pwd-card" shadow="never">
      <h2 class="card-title">修改登录密码</h2>
      <p class="card-tip">首次登录、密码过期或被管理员重置后，需先修改密码才能继续使用系统。</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="handleSubmit">
        <el-form-item prop="oldPassword">
          <el-input
            v-model="form.oldPassword"
            type="password"
            placeholder="请输入原密码"
            show-password
            autocomplete="current-password"
          />
        </el-form-item>
        <el-form-item prop="newPassword">
          <el-input
            v-model="form.newPassword"
            type="password"
            placeholder="请输入新密码（8-32 位，含大小写字母、数字、特殊字符中至少三类）"
            show-password
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item prop="confirmPassword">
          <el-input
            v-model="form.confirmPassword"
            type="password"
            placeholder="请再次输入新密码"
            show-password
            autocomplete="new-password"
          />
        </el-form-item>
        <el-button class="submit-btn" type="primary" :loading="loading" @click="handleSubmit">
          确认修改
        </el-button>
        <el-button class="logout-btn" link @click="handleLogout">退出登录</el-button>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { changePassword } from '@/api/auth'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const store = useUserStore()
const formRef = ref<FormInstance>()
const loading = ref(false)

const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

/** 密码策略校验：长度与四类字符中至少三类 */
const validateNewPassword = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (!value) {
    callback(new Error('请输入新密码'))
    return
  }
  if (value.length < 8 || value.length > 32) {
    callback(new Error('密码长度须为 8-32 位'))
    return
  }
  const kinds = [/[A-Z]/, /[a-z]/, /[0-9]/, /[^A-Za-z0-9]/].filter((p) => p.test(value)).length
  if (kinds < 3) {
    callback(new Error('密码须包含大写字母、小写字母、数字、特殊字符中的至少三类'))
    return
  }
  callback()
}

const validateConfirm = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (value !== form.newPassword) {
    callback(new Error('两次输入的新密码不一致'))
    return
  }
  callback()
}

const rules: FormRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [{ validator: validateNewPassword, trigger: 'blur' }],
  confirmPassword: [{ validator: validateConfirm, trigger: 'blur' }]
}

const handleSubmit = async () => {
  if (loading.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    await changePassword({
      oldPassword: form.oldPassword,
      newPassword: form.newPassword
    })
    ElMessage.success('密码修改成功，请使用新密码重新登录')
    await store.logout()
    router.replace('/login')
  } catch {
    // 统一拦截器已提示错误信息
  } finally {
    loading.value = false
  }
}

const handleLogout = async () => {
  await store.logout()
  router.replace('/login')
}
</script>

<style scoped>
.change-pwd-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(160deg, #eaf2fa 0%, #d9e8f7 100%);
}

.change-pwd-card {
  width: 460px;
  padding: 18px 28px 28px;
  border-radius: 14px;
}

.card-title {
  margin: 0 0 10px;
  font-size: 20px;
  color: #17324a;
}

.card-tip {
  margin: 0 0 22px;
  font-size: 13px;
  line-height: 1.6;
  color: #6b8299;
}

.submit-btn {
  width: 100%;
  margin-top: 8px;
}

.logout-btn {
  display: block;
  margin: 12px auto 0;
}
</style>
