/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<{}, {}, any>
  export default component
}

// 全局属性类型声明：时间统一只展示年月日
declare module '@vue/runtime-core' {
  interface ComponentCustomProperties {
    $formatDate: (value: unknown, fallback?: string) => string
    $formatDateCell: (row: unknown, column: unknown, cellValue: unknown) => string
  }
}
