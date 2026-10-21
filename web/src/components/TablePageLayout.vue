<script setup lang="ts">
/**
 * 列表页统一结构(全站规范,样式见 style/shi.css 的「列表页」一节):
 *
 *   ┌ 顶部卡片:搜索区 ─────────────────────────────┐
 *   │  关键字 / 部门 / 状态 …        查询  重置      │
 *   └───────────────────────────────────────────────┘
 *   ┌ 底部卡片:表格区 ─────────────────────────────┐
 *   │ 操作区(左上角)                      工具栏(右上角) │
 *   ├───────────────────────────────────────────────┤
 *   │ 表格(通过默认插槽传入)                          │
 *   │                                      分页(底部) │
 *   └───────────────────────────────────────────────┘
 *
 * 插槽:
 * - search:搜索表单,放在顶部卡片里(没有搜索条件时可以不放,顶部卡片自动隐藏)
 * - actions:表格左上角的操作区,例如「新增」「批量删除」
 * - extra:表格右上角的工具栏,例如刷新、导出
 * - 默认插槽:表格本体,分页用 utils/table.ts 的 tablePagination 生成
 */
defineProps<{
  /** 表格区左侧标题,一般可省略:操作按钮本身已经说明了这是什么页 */
  title?: string
}>()
</script>

<template>
  <div class="shi-page">
    <section v-if="$slots.search" class="shi-page__card shi-page__search">
      <slot name="search" />
    </section>

    <section class="shi-page__card shi-page__table">
      <header v-if="title || $slots.actions || $slots.extra" class="shi-page__head">
        <div class="shi-page__actions">
          <span v-if="title" class="shi-page__title">{{ title }}</span>
          <slot name="actions" />
        </div>
        <div class="shi-page__extra">
          <slot name="extra" />
        </div>
      </header>
      <div class="shi-page__body">
        <slot />
      </div>
    </section>
  </div>
</template>
