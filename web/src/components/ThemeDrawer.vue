<script setup lang="ts">
import { computed, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { Drawer, Slider, Switch } from 'ant-design-vue'
import { useThemeStore, THEME_PRESETS, defaultMenuColors } from '@/stores/theme'
import type { MenuField, MenuPrefs } from '@/stores/theme'
import { useTabsStore } from '@/stores/tabs'

const theme = useThemeStore()
const tabsStore = useTabsStore()

// 必须用 storeToRefs:直接解构会丢掉响应性,setPrefs 整体替换 prefs 后色板的选中态不会更新
const { prefs } = storeToRefs(theme)
const activeTab = ref('theme')

function applyTheme(key: typeof THEME_PRESETS[number]['key']) {
  theme.setPrefs({ themeKey: key })
}

function onCollapsed(v: any) {
  theme.setPrefs({ defaultCollapsed: v })
}

function onDark(v: any) {
  theme.setMode(v ? 'dark' : 'light')
}

function onPersistTabs(v: any) {
  tabsStore.setPersist(v)
}

function onHeaderHeight(v: any) {
  theme.setPrefs({ headerHeight: v })
}

function onContentPadding(v: any) {
  theme.setPrefs({ contentPadding: v })
}

function onRadius(v: number | [number, number]) {
  // antd Slider 的单值回调类型是 number | [number, number],这里只可能拿到单值
  theme.setPrefs({ radius: Array.isArray(v) ? v[0] : v })
}

function onHeaderBgChange(e: Event) {
  const value = (e.target as HTMLInputElement).value
  theme.setPrefs({ headerBg: value })
}

/* ==================== 左侧菜单颜色组 ==================== */

/** 侧栏每个可配置颜色的标题与用途说明 */
const MENU_FIELDS: { key: MenuField; label: string; desc: string }[] = [
  { key: 'bg', label: '菜单背景', desc: '侧栏整体底色' },
  { key: 'text', label: '菜单文字', desc: '未选中菜单项的常规文字色' },
  { key: 'textHover', label: '悬浮文字', desc: '悬停时文字色;侧栏标题(logo)也用这个色' },
  { key: 'hoverBg', label: '悬浮背景', desc: '鼠标经过菜单项时的底色' },
  { key: 'activeBg', label: '选中背景', desc: '当前页面所在菜单项的底色' },
  { key: 'activeText', label: '选中文字', desc: '选中项文字色,浅底请改成深色' },
  { key: 'border', label: '侧栏分隔线', desc: '侧栏右边线与 logo、折叠按钮的分隔线' },
]

/** 跟随默认时各字段的实际色(由主题色 + 昼夜派生,随它们一起变) */
const menuAuto = computed(() => defaultMenuColors(prefs.value.mode, theme.preset.primary))

function menuColor(key: MenuField): string {
  return prefs.value.menu[key] ?? menuAuto.value[key]
}

function isCustom(key: MenuField): boolean {
  return prefs.value.menu[key] != null
}

function patchMenu(key: MenuField, value: string | null) {
  theme.setMenu({ [key]: value } as Partial<MenuPrefs>)
}

function onMenuColor(key: MenuField, e: Event) {
  patchMenu(key, (e.target as HTMLInputElement).value)
}

/** 单个字段恢复自动:清空覆盖值即回到跟随默认 */
function resetMenuField(key: MenuField) {
  patchMenu(key, null)
}

/** 整套预设:auto = 全部跟随默认(底部清空自定义),light/dark = 显式写入该模式的默认值 */
function applyMenuPreset(kind: 'auto' | 'light' | 'dark') {
  if (kind === 'auto') {
    theme.resetMenu()
    return
  }
  theme.setMenu({ ...defaultMenuColors(kind, theme.preset.primary) })
}

const customCount = computed(() => MENU_FIELDS.filter((f) => isCustom(f.key)).length)

/** 相对亮度,用于给"选中背景 + 选中文字"算对比度,提醒配反了的情况 */
function relLuminance(hex: string): number {
  const h = hex.replace('#', '')
  const v = [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16) / 255)
  const lin = v.map((c) => (c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4)))
  return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]
}

/** 选中态对比度低于这个值就提示:2.0 是"几乎看不清"的界线。
 *  不设 3.0 是因为默认主色(如绿 #42b883)配白字只有 2.5:1,本来就是这套设计的取舍,不该天天报警。 */
const MIN_ACTIVE_CONTRAST = 2

const activeContrast = computed(() => {
  const a = relLuminance(menuColor('activeBg'))
  const b = relLuminance(menuColor('activeText'))
  const [hi, lo] = a >= b ? [a, b] : [b, a]
  return (hi + 0.05) / (lo + 0.05)
})

const headerHeightMarks = computed(() => ({
  40: '40',
  48: '48',
  56: '56',
  64: '64',
}))

const contentPaddingMarks = computed(() => ({
  8: '8',
  16: '16',
  24: '24',
  32: '32',
  48: '48',
}))

const radiusMarks = computed(() => ({
  0: '0',
  4: '4',
  8: '8',
  12: '12',
  16: '16',
}))

function reset() {
  theme.reset()
}
</script>

<template>
  <Drawer
    v-model:open="theme.drawerOpen"
    :mask="false"
    :closable="true"
    title="主题样式配置"
    placement="right"
    :width="420"
    :z-index="998"
    class="shi-theme-drawer"
  >
    <div class="shi-theme-drawer__body">
      <!-- Tab 切换 -->
      <div class="shi-theme-drawer__tabs">
        <button
          type="button"
          class="shi-theme-tab"
          :class="{ 'is-active': activeTab === 'theme' }"
          @click="activeTab = 'theme'"
        >
          主题
        </button>
        <button
          type="button"
          class="shi-theme-tab"
          :class="{ 'is-active': activeTab === 'menu' }"
          @click="activeTab = 'menu'"
        >
          左侧菜单
        </button>
        <button
          type="button"
          class="shi-theme-tab"
          :class="{ 'is-active': activeTab === 'header' }"
          @click="activeTab = 'header'"
        >
          顶部Topbar
        </button>
      </div>

      <!-- ==================== 主题 Tab ==================== -->
      <div v-show="activeTab === 'theme'" class="shi-theme-panel">
        <div class="shi-theme-section">
          <div class="shi-theme-section__label">主题颜色</div>
          <div class="shi-theme-colors">
            <button
              v-for="preset in THEME_PRESETS"
              :key="preset.key"
              type="button"
              class="shi-color-swatch"
              :class="{ 'is-active': prefs.themeKey === preset.key }"
              :style="{ background: preset.primary }"
              :title="preset.name"
              :aria-label="preset.name"
              :aria-pressed="prefs.themeKey === preset.key"
              @click="applyTheme(preset.key)"
            >
              <span v-if="prefs.themeKey === preset.key" class="shi-color-swatch__check">✓</span>
            </button>
          </div>
          <div class="shi-theme-current">
            当前: <strong>{{ THEME_PRESETS.find(t => t.key === prefs.themeKey)?.name }}</strong>
          </div>
        </div>

        <div class="shi-theme-section">
          <div class="shi-theme-row">
            <div class="shi-theme-row__label">
              <div class="shi-theme-row__title">夜间模式</div>
              <div class="shi-theme-row__desc">深色底 + 浅色字,弱光环境下更省眼</div>
            </div>
            <Switch :checked="theme.isDark" size="small" data-testid="theme-dark-switch" @change="onDark" />
          </div>
        </div>

        <!-- 全局圆角 -->
        <div class="shi-theme-section">
          <div class="shi-theme-row__label">
            <div class="shi-theme-row__title">全局圆角</div>
            <div class="shi-theme-row__value">{{ prefs.radius }} px(0 = 直角,6 = antd 默认)</div>
          </div>
          <!-- 三档实样:按钮走基准、卡片走大、标签走小,滑块一动就能看出差别 -->
          <div class="shi-radius-preview">
            <span
              class="shi-radius-preview__shape"
              :style="{ borderRadius: theme.radius.base + 'px' }"
            >
              按钮
            </span>
            <span
              class="shi-radius-preview__shape is-card"
              :style="{ borderRadius: theme.radius.lg + 'px' }"
            >
              卡片
            </span>
            <span
              class="shi-radius-preview__shape is-tag"
              :style="{ borderRadius: theme.radius.sm + 'px' }"
            >
              标签
            </span>
          </div>
          <Slider
            :value="prefs.radius"
            :min="0"
            :max="16"
            :step="1"
            :marks="radiusMarks"
            @change="onRadius"
          />
        </div>
      </div>

      <!-- ==================== 左侧菜单 Tab ==================== -->
      <div v-show="activeTab === 'menu'" class="shi-theme-panel">
        <!-- 颜色组:预设 + 实时预览 -->
        <div class="shi-theme-section">
          <div class="shi-theme-section__label">颜色组</div>
          <div class="shi-theme-presets">
            <button
              type="button"
              class="shi-theme-preset"
              :class="{ 'is-active': customCount === 0 }"
              @click="applyMenuPreset('auto')"
            >
              跟随默认
            </button>
            <button type="button" class="shi-theme-preset" @click="applyMenuPreset('light')">
              浅色侧栏
            </button>
            <button type="button" class="shi-theme-preset" @click="applyMenuPreset('dark')">
              深色侧栏
            </button>
          </div>

          <!-- 预览:直接用当前生效的色值上色,配色改坏了能当场看出来 -->
          <div
            class="shi-menu-preview"
            :style="{ background: menuColor('bg'), borderColor: menuColor('border') }"
          >
            <div class="shi-menu-preview__item" :style="{ color: menuColor('text') }">普通菜单项</div>
            <div
              class="shi-menu-preview__item"
              :style="{ background: menuColor('hoverBg'), color: menuColor('textHover') }"
            >
              悬浮状态
            </div>
            <div
              class="shi-menu-preview__item"
              :style="{ background: menuColor('activeBg'), color: menuColor('activeText') }"
            >
              选中状态
            </div>
          </div>

          <div class="shi-theme-current">
            已自定义 <strong>{{ customCount }}</strong> 项,
            未自定义的项随主题色与昼夜自动变化
          </div>
        </div>

        <!-- 7 个颜色项 -->
        <div class="shi-theme-section">
          <div
            v-for="field in MENU_FIELDS"
            :key="field.key"
            class="shi-theme-color-row"
          >
            <div class="shi-theme-row__label">
              <div class="shi-theme-row__title">{{ field.label }}</div>
              <div class="shi-theme-row__desc">{{ field.desc }}</div>
            </div>
            <div class="shi-color-picker">
              <span class="shi-color-picker__chip" :style="{ background: menuColor(field.key) }" />
              <input
                type="color"
                class="shi-color-picker__native"
                :value="menuColor(field.key)"
                :aria-label="field.label"
                @input="onMenuColor(field.key, $event)"
              />
              <span class="shi-color-picker__hex">{{ menuColor(field.key) }}</span>
              <button
                v-if="isCustom(field.key)"
                type="button"
                class="shi-color-picker__reset"
                :title="`${field.label}恢复默认`"
                @click="resetMenuField(field.key)"
              >
                ↺
              </button>
            </div>
          </div>

          <div v-if="activeContrast < MIN_ACTIVE_CONTRAST" class="shi-theme-warn">
            选中态对比度只有 {{ activeContrast.toFixed(1) }}:1,基本看不清。深色底配浅色字,浅色底配深色字。
          </div>
          <button
            v-if="customCount > 0"
            type="button"
            class="shi-theme-linkbtn"
            @click="theme.resetMenu()"
          >
            全部恢复默认
          </button>
        </div>

        <div class="shi-theme-section">
          <div class="shi-theme-row">
            <div class="shi-theme-row__label">
              <div class="shi-theme-row__title">默认折叠侧栏</div>
              <div class="shi-theme-row__desc">进入页面时侧栏保持收起状态</div>
            </div>
            <Switch
              :checked="prefs.defaultCollapsed"
              size="small"
              @change="onCollapsed"
            />
          </div>
        </div>
      </div>

      <!-- ==================== 顶部Topbar Tab ==================== -->
      <div v-show="activeTab === 'header'" class="shi-theme-panel">
        <!-- 顶栏背景颜色 -->
        <div class="shi-theme-section">
          <div class="shi-theme-row">
            <div class="shi-theme-row__label">
              <div class="shi-theme-row__title">顶栏背景颜色</div>
              <div class="shi-theme-row__desc">设置顶部 Topbar 的背景色</div>
            </div>
            <div class="shi-color-picker">
              <span
                class="shi-color-picker__chip"
                :style="{ background: prefs.headerBg }"
              />
              <input
                type="color"
                class="shi-color-picker__native"
                :value="prefs.headerBg"
                @input="onHeaderBgChange"
              />
              <span class="shi-color-picker__hex">{{ prefs.headerBg }}</span>
            </div>
          </div>
        </div>

        <!-- 顶栏高度 -->
        <div class="shi-theme-section">
          <div class="shi-theme-row__label">
            <div class="shi-theme-row__title">顶栏高度</div>
            <div class="shi-theme-row__value">{{ prefs.headerHeight }} px</div>
          </div>
          <Slider
            :value="prefs.headerHeight"
            :min="40"
            :max="64"
            :step="4"
            :marks="headerHeightMarks"
            @change="onHeaderHeight"
          />
        </div>

        <!-- 内容区域内边距 -->
        <div class="shi-theme-section">
          <div class="shi-theme-row__label">
            <div class="shi-theme-row__title">内容区内边距</div>
            <div class="shi-theme-row__value">{{ prefs.contentPadding }} px</div>
          </div>
          <Slider
            :value="prefs.contentPadding"
            :min="8"
            :max="48"
            :step="4"
            :marks="contentPaddingMarks"
            @change="onContentPadding"
          />
        </div>

        <!-- 标签页持久化 -->
        <div class="shi-theme-section">
          <div class="shi-theme-row">
            <div class="shi-theme-row__label">
              <div class="shi-theme-row__title">标签页持久化</div>
              <div class="shi-theme-row__desc">刷新后保留已打开的标签页</div>
            </div>
            <Switch
              :checked="tabsStore.persist"
              size="small"
              @change="onPersistTabs"
            />
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <button type="button" class="shi-theme-reset" @click="reset">恢复默认</button>
    </template>
  </Drawer>
</template>

<style scoped>
/* ========== Drawer 外壳 ========== */
.shi-theme-drawer :deep(.ant-drawer-header) {
  border-bottom: 1px solid var(--shi-divider);
  padding: 14px 20px;
}
.shi-theme-drawer :deep(.ant-drawer-title) {
  font-size: 15px;
  font-weight: 600;
  color: var(--shi-text);
}
.shi-theme-drawer :deep(.ant-drawer-body) {
  padding: 0;
}
.shi-theme-drawer :deep(.ant-drawer-footer) {
  border-top: 1px solid var(--shi-divider);
  padding: 10px 16px;
  display: flex;
  justify-content: flex-end;
}

/* ========== Tab 切换按钮 ========== */
.shi-theme-drawer__body {
  display: flex;
  flex-direction: column;
  height: 100%;
}
.shi-theme-drawer__tabs {
  display: flex;
  border-bottom: 1px solid var(--shi-divider);
  background: var(--shi-surface-2);
  padding: 0 12px;
  gap: 0;
}
.shi-theme-tab {
  padding: 10px 14px;
  border: none;
  background: transparent;
  color: var(--shi-text-secondary);
  font-size: 13px;
  cursor: pointer;
  border-bottom: 2px solid transparent;
  margin-bottom: -1px;
  transition: color 0.18s ease, border-color 0.18s ease;
  white-space: nowrap;
}
.shi-theme-tab:hover {
  color: var(--shi-text);
}
.shi-theme-tab.is-active {
  color: var(--shi-primary);
  border-bottom-color: var(--shi-primary);
  font-weight: 500;
}

/* ========== Tab 内容面板 ========== */
.shi-theme-panel {
  flex: 1;
  overflow-y: auto;
}

/* ========== 配置区块 ========== */
.shi-theme-section {
  padding: 16px 20px;
  border-bottom: 1px solid var(--shi-divider);
}
.shi-theme-section:last-child {
  border-bottom: none;
}
.shi-theme-section__label {
  font-size: 13px;
  font-weight: 500;
  color: var(--shi-text);
  margin-bottom: 10px;
}

/* ========== 颜色色板 ========== */
.shi-theme-colors {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.shi-color-swatch {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 2px solid transparent;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
  color: #fff;
}
.shi-color-swatch:hover {
  transform: scale(1.1);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.2);
}
.shi-color-swatch.is-active {
  border-color: var(--shi-surface);
  box-shadow: 0 0 0 2px var(--shi-primary), 0 2px 8px rgba(0, 0, 0, 0.2);
}
.shi-color-swatch__check {
  font-size: 14px;
  font-weight: 700;
  line-height: 1;
}
.shi-theme-current {
  margin-top: 10px;
  font-size: 12px;
  color: var(--shi-text-muted);
}
.shi-theme-current strong {
  color: var(--shi-text);
}

/* ========== 开关行 ========== */
.shi-theme-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.shi-theme-row__label { flex: 1; }
.shi-theme-row__title {
  font-size: 14px;
  font-weight: 500;
  color: var(--shi-text);
  line-height: 1.4;
}
.shi-theme-row__desc {
  font-size: 12px;
  color: var(--shi-text-muted);
  margin-top: 2px;
  line-height: 1.4;
}
.shi-theme-row__value {
  font-size: 12px;
  color: var(--shi-text-secondary);
  margin-top: 2px;
}

/* ========== 滑块 ========== */
:deep(.ant-slider) {
  margin: 6px 0 24px;
}
:deep(.ant-slider-mark-text) {
  font-size: 11px;
  color: var(--shi-text-muted);
}

/* ========== 全局圆角预览 ========== */
/* 三个实样分别对应 base / lg / sm 三档,滑块一动立刻能看出差别 */
.shi-radius-preview {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 4px 0 10px;
}
.shi-radius-preview__shape {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 34px;
  padding: 0 14px;
  border: 1px solid var(--shi-border);
  background: var(--shi-surface-2);
  color: var(--shi-text-secondary);
  font-size: 12px;
  transition: border-radius 0.18s ease;
}
.shi-radius-preview__shape.is-card {
  height: 44px;
  background: var(--shi-surface);
  box-shadow: var(--shi-shadow-sm);
  color: var(--shi-text);
}
.shi-radius-preview__shape.is-tag {
  height: 24px;
  padding: 0 8px;
  border-color: transparent;
  background: var(--shi-tint);
  color: var(--shi-primary);
}

/* ========== 恢复默认按钮 ========== */
.shi-theme-reset {
  padding: 4px 16px;
  height: 30px;
  border-radius: var(--shi-radius);
  border: 1px solid var(--shi-border);
  background: var(--shi-surface);
  color: var(--shi-text-secondary);
  font-size: 13px;
  cursor: pointer;
  transition: border-color 0.18s ease, color 0.18s ease;
}
.shi-theme-reset:hover {
  border-color: var(--shi-primary);
  color: var(--shi-primary);
}

/* ========== 颜色选择器(input[type=color] 包装) ========== */
.shi-color-picker {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.shi-color-picker__chip {
  width: 24px;
  height: 24px;
  border-radius: var(--shi-radius);
  border: 1px solid var(--shi-border);
  cursor: pointer;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.4);
}
/* native color input 完全覆盖在色块 chip 上 */
.shi-color-picker__native {
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 24px;
  height: 24px;
  border: none;
  padding: 0;
  background: transparent;
  cursor: pointer;
  opacity: 0;
}
.shi-color-picker__native:hover,
.shi-color-picker__native:focus,
.shi-color-picker:hover .shi-color-picker__native,
.shi-color-picker:focus-within .shi-color-picker__native {
  opacity: 1;
}
.shi-color-picker__hex {
  font-size: 12px;
  color: var(--shi-text-secondary);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

/* ========== 左侧菜单颜色组 ========== */
/* 预设按钮:三档一键套色,「跟随默认」清空全部自定义 */
.shi-theme-presets {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}
.shi-theme-preset {
  flex: 1;
  height: 30px;
  border-radius: var(--shi-radius);
  border: 1px solid var(--shi-border);
  background: var(--shi-surface);
  color: var(--shi-text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.18s ease, color 0.18s ease, background-color 0.18s ease;
}
.shi-theme-preset:hover {
  border-color: var(--shi-primary);
  color: var(--shi-primary);
}
.shi-theme-preset.is-active {
  border-color: var(--shi-primary);
  color: var(--shi-primary);
  background: var(--shi-tint);
}

/* 实时预览:一块假侧栏,三种态并排,配色改坏了当场能看出来 */
.shi-menu-preview {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px;
  border: 1px solid transparent;
  border-radius: var(--shi-radius-lg);
  transition: background-color 0.18s ease, border-color 0.18s ease;
}
.shi-menu-preview__item {
  height: 34px;
  line-height: 34px;
  padding: 0 12px;
  border-radius: var(--shi-radius);
  font-size: 13px;
  /* 文字色由 inline style 注入,这里只给底色过渡,避免切换预设时闪一下 */
  transition: background-color 0.18s ease, color 0.18s ease;
}

/* 颜色项:左侧标题 + 右侧色板/hex/恢复按钮 */
.shi-theme-color-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 6px 0;
}
/* 恢复自动:只在有自定义值时才出现,避免 7 行里挂 7 个没用的图标 */
.shi-color-picker__reset {
  width: 20px;
  height: 20px;
  padding: 0;
  border: none;
  border-radius: var(--shi-radius-sm);
  background: transparent;
  color: var(--shi-text-muted);
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
}
.shi-color-picker__reset:hover {
  color: var(--shi-primary);
  background: var(--shi-surface-hover);
}

/* 对比度偏低的提醒:底色用暖黄,文字走主题正文色,昼夜两套都能读 */
.shi-theme-warn {
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: var(--shi-radius);
  border-left: 2px solid #f59e0b;
  background: color-mix(in srgb, #f59e0b 12%, transparent);
  color: var(--shi-text);
  font-size: 12px;
  line-height: 1.5;
}

.shi-theme-linkbtn {
  margin-top: 10px;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--shi-primary);
  font-size: 12px;
  cursor: pointer;
}
.shi-theme-linkbtn:hover {
  text-decoration: underline;
}
</style>
