<script setup lang="ts">
import { computed, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { Drawer, Slider, Switch } from 'ant-design-vue'
import { useThemeStore, THEME_PRESETS } from '@/stores/theme'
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

function onHeaderBgChange(e: Event) {
  const value = (e.target as HTMLInputElement).value
  theme.setPrefs({ headerBg: value })
}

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
      </div>

      <!-- ==================== 左侧菜单 Tab ==================== -->
      <div v-show="activeTab === 'menu'" class="shi-theme-panel">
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

/* ========== 恢复默认按钮 ========== */
.shi-theme-reset {
  padding: 4px 16px;
  height: 30px;
  border-radius: 6px;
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
  border-radius: 6px;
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
</style>
