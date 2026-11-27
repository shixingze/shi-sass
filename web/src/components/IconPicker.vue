<script setup lang="ts">
import { Input, Popover, Radio } from 'ant-design-vue'
import { CloseCircleFilled, DownOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { computed, onMounted, ref, shallowRef, watch, type Component } from 'vue'
import { loadIconLibrary } from '@/utils/icon-library'

/**
 * 图标选择器:数据里存的是图标组件名(例如 SettingOutlined),和 @ant-design/icons-vue 的导出名一致。
 * 图标库整包很大,由 utils/icon-library 统一按需加载(和侧栏共用同一份缓存/chunk)。
 */
const props = defineProps<{ modelValue?: string | null }>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const STYLES = [
  { value: 'Outlined', label: '线框' },
  { value: 'Filled', label: '实底' },
  { value: 'TwoTone', label: '双色' },
] as const

const open = ref(false)
const keyword = ref('')
const style = ref<string>('Outlined')
const icons = shallowRef<Record<string, Component>>({})
const loading = ref(false)

async function loadIcons() {
  if (loading.value || Object.keys(icons.value).length) return
  loading.value = true
  try {
    icons.value = await loadIconLibrary()
  } finally {
    loading.value = false
  }
}

onMounted(loadIcons)
watch(open, (value) => value && loadIcons())

const current = computed(() => (props.modelValue ?? '').trim())
const currentIcons = computed(() => icons.value[current.value])

const names = computed(() => {
  const text = keyword.value.trim().toLowerCase()
  return Object.keys(icons.value)
    .filter((name) => name.endsWith(style.value) && (!text || name.toLowerCase().includes(text)))
    .sort((a, b) => a.localeCompare(b))
})

function choose(name: string) {
  emit('update:modelValue', name)
  open.value = false
  keyword.value = ''
}
</script>

<template>
  <Popover
    v-model:open="open"
    trigger="click"
    placement="bottomLeft"
    :overlay-style="{ width: '376px' }"
    :overlay-inner-style="{ padding: '12px' }"
  >
    <template #content>
      <div class="shi-icon-panel">
        <div class="shi-icon-panel__head">
          <Radio.Group v-model:value="style" size="small" button-style="solid">
            <Radio.Button v-for="item in STYLES" :key="item.value" :value="item.value">{{ item.label }}</Radio.Button>
          </Radio.Group>
          <Input v-model:value="keyword" size="small" allow-clear placeholder="搜索,例如 user" class="shi-icon-panel__search">
            <template #prefix><SearchOutlined class="shi-icon-panel__search-icon" /></template>
          </Input>
        </div>
        <div class="shi-icon-panel__grid">
          <button
            v-for="name in names"
            :key="name"
            type="button"
            class="shi-icon-cell"
            :class="{ 'is-active': name === current }"
            :title="name"
            :aria-label="name"
            @click="choose(name)"
          >
            <component :is="icons[name]" />
          </button>
        </div>
        <p v-if="!names.length" class="shi-icon-panel__empty">{{ loading ? '图标加载中…' : '没有匹配的图标' }}</p>
        <p v-else class="shi-icon-panel__count">共 {{ names.length }} 个,点图标即可选中</p>
      </div>
    </template>

    <Input :value="current" readonly placeholder="点击选择图标" class="shi-icon-trigger" data-testid="icon-trigger">
      <template #prefix>
        <component :is="currentIcons" v-if="currentIcons" />
        <SearchOutlined v-else class="shi-icon-trigger__muted" />
      </template>
      <template #suffix>
        <CloseCircleFilled v-if="current" class="shi-icon-trigger__clear" title="清除" @click.stop="choose('')" />
        <DownOutlined v-else class="shi-icon-trigger__muted" />
      </template>
    </Input>
  </Popover>
</template>

<style>
/* 下拉面板会被 teleport 到 body,所以这里用不带 scoped 的全局样式(统一 shi-icon- 前缀) */
.shi-icon-panel__head {
  display: flex;
  gap: 8px;
  align-items: center;
}
.shi-icon-panel__search {
  flex: 1;
}
.shi-icon-panel__search-icon {
  color: var(--shi-text-muted, #8c8c8c);
}
.shi-icon-panel__grid {
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  gap: 4px;
  max-height: 216px;
  margin-top: 10px;
  overflow-y: auto;
}
.shi-icon-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 34px;
  padding: 0;
  font-size: 16px;
  color: var(--shi-text, inherit);
  cursor: pointer;
  background: transparent;
  border: 0;
  border-radius: var(--shi-radius);
}
.shi-icon-cell:hover {
  color: var(--shi-primary, #1677ff);
  background: var(--shi-tint, rgba(0, 0, 0, 0.05));
}
.shi-icon-cell.is-active {
  color: #fff;
  background: var(--shi-primary, #1677ff);
}
.shi-icon-panel__empty,
.shi-icon-panel__count {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--shi-text-muted, #8c8c8c);
}
.shi-icon-trigger {
  width: 100%;
}
.shi-icon-trigger__muted {
  color: var(--shi-text-muted, #8c8c8c);
}
.shi-icon-trigger__clear {
  color: var(--shi-text-muted, #8c8c8c);
  cursor: pointer;
}
.shi-icon-trigger__clear:hover {
  color: var(--shi-danger, #ff4d4f);
}
</style>
