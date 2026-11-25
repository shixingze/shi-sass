<script setup lang="ts">
/**
 * 流程设计器。
 *
 * 设计原则:设计器只是契约的编辑器。
 * - 画布状态 = 一份 FlowDocument,不做第二份"渲染模型";
 * - 节点/连线位置直接写进 JSON(x/y),所以导出后在任何实现里都能还原;
 * - 保存不强制校验(允许半成品草稿),发布才校验——这是专业设计器该有的顺序;
 * - 不依赖任何图编辑库:HTML 节点 + SVG 连线 + 自己实现拖拽/连线/缩放,嵌入成本最低。
 */
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Alert, Button, Empty, Input, InputNumber, Result, Select, Space, Switch, Tag, message,
} from 'ant-design-vue'
import { api, ApiError, ErrorCodes } from '@/api'
import type { WorkflowDefinition } from '@/api'
import { reportError } from '@/utils/report'
import {
  NODE_META,
  PALETTE,
  newNodeId,
  newNodeIdForEdge,
  nodeMeta,
  nodeSize,
  parseFlow,
  validateFlow,
  type FlowDocument,
  type FlowEdgeModel,
  type FlowNodeModel,
  type FlowVariableModel,
} from '../flow'

const route = useRoute()
const router = useRouter()

const STAGE_WIDTH = 2600
const STAGE_HEIGHT = 1600
const MIN_SCALE = 0.4
const MAX_SCALE = 1.8

const closed = ref(false)
const closedMessage = ref('')
const loading = ref(false)
const saving = ref(false)
const publishing = ref(false)
const dirty = ref(false)
const definition = ref<WorkflowDefinition | null>(null)
const options = ref<WorkflowDefinition[]>([])
const doc = ref<FlowDocument>(parseFlow(null))
const issues = ref<string[]>([])

const currentId = ref<string>(String(route.query.id ?? ''))
const selected = ref<{ kind: 'node' | 'edge'; id: string } | null>(null)
const activeTab = ref<'node' | 'vars' | 'json'>('node')
const jsonText = ref('')

const scale = ref(1)
const pan = ref({ x: 40, y: 40 })

const canvasRef = ref<HTMLElement | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)

type DragState =
  | { mode: 'pan'; startX: number; startY: number; panX: number; panY: number }
  | { mode: 'node'; id: string; offsetX: number; offsetY: number }
  | { mode: 'connect'; sourceId: string; x: number; y: number }
  | null

const drag = ref<DragState>(null)

const undoStack = ref<string[]>([])
const redoStack = ref<string[]>([])

const selectedNode = computed<FlowNodeModel | null>(() =>
  selected.value?.kind === 'node' ? doc.value.nodes.find((node) => node.id === selected.value?.id) ?? null : null,
)
const selectedEdge = computed<FlowEdgeModel | null>(() =>
  selected.value?.kind === 'edge' ? doc.value.edges.find((edge) => edge.id === selected.value?.id) ?? null : null,
)

const stageStyle = computed(() => ({
  width: `${STAGE_WIDTH}px`,
  height: `${STAGE_HEIGHT}px`,
  transform: `translate(${pan.value.x}px, ${pan.value.y}px) scale(${scale.value})`,
  transformOrigin: '0 0',
}))

const previewIssues = computed(() => issues.value)

async function loadOptions() {
  try {
    options.value = await api.workflow.definitions.options()
  } catch (error) {
    if (error instanceof ApiError && error.code === ErrorCodes.MODULE_CLOSED) {
      closed.value = true
      closedMessage.value = error.message
      return
    }
    reportError(error)
  }
}

async function load(id: string) {
  if (!id) {
    definition.value = null
    doc.value = parseFlow(null)
    dirty.value = false
    return
  }
  loading.value = true
  try {
    const detail = await api.workflow.definitions.get(id)
    definition.value = detail.definition
    doc.value = parseFlow(detail.flowJson, detail.definition.key, detail.definition.name)
    issues.value = detail.issues.map((issue) => issue.message)
    selected.value = null
    dirty.value = false
    undoStack.value = []
    redoStack.value = []
    jsonText.value = JSON.stringify(doc.value, null, 2)
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

function switchDefinition(value: unknown) {
  const next = value === undefined || value === null ? '' : String(value)
  currentId.value = next
  void router.replace({ path: '/plugin-workflow/designer', query: next ? { id: next } : {} })
  void load(next)
}

watch(doc, () => {
  dirty.value = true
}, { deep: true })

// ============================ 历史 ============================

function snapshot() {
  undoStack.value.push(JSON.stringify(doc.value))
  if (undoStack.value.length > 80) undoStack.value.shift()
  redoStack.value = []
}

function undo() {
  const last = undoStack.value.pop()
  if (!last) return
  redoStack.value.push(JSON.stringify(doc.value))
  doc.value = JSON.parse(last) as FlowDocument
}

function redo() {
  const next = redoStack.value.pop()
  if (!next) return
  undoStack.value.push(JSON.stringify(doc.value))
  doc.value = JSON.parse(next) as FlowDocument
}

// ============================ 坐标 ============================

function toWorld(clientX: number, clientY: number) {
  const rect = canvasRef.value?.getBoundingClientRect()
  const left = rect?.left ?? 0
  const top = rect?.top ?? 0
  return {
    x: (clientX - left - pan.value.x) / scale.value,
    y: (clientY - top - pan.value.y) / scale.value,
  }
}

function anchorRight(node: FlowNodeModel) {
  const size = nodeSize(node)
  return { x: node.x + size.w, y: node.y + size.h / 2 }
}

function anchorLeft(node: FlowNodeModel) {
  const size = nodeSize(node)
  return { x: node.x, y: node.y + size.h / 2 }
}

function edgePath(edge: FlowEdgeModel) {
  const source = doc.value.nodes.find((node) => node.id === edge.source)
  const target = doc.value.nodes.find((node) => node.id === edge.target)
  if (!source || !target) return ''
  const from = anchorRight(source)
  const to = anchorLeft(target)
  const gap = Math.max(Math.abs(to.x - from.x) / 2, 50)
  return `M ${from.x} ${from.y} C ${from.x + gap} ${from.y}, ${to.x - gap} ${to.y}, ${to.x} ${to.y}`
}

const connectPreview = computed(() => {
  const state = drag.value
  if (!state || state.mode !== 'connect') return ''
  const source = doc.value.nodes.find((node) => node.id === state.sourceId)
  if (!source) return ''
  const from = anchorRight(source)
  return `M ${from.x} ${from.y} L ${state.x} ${state.y}`
})

function typeLabel(type: string): string {
  return NODE_META[type as keyof typeof NODE_META]?.label ?? type
}

function edgeIsDefault(edge: FlowEdgeModel): boolean {
  return Boolean(edge.props.isDefault)
}

// ============================ 交互 ============================

function startPan(event: PointerEvent) {
  const target = event.target as Element | null
  if (target?.closest('.wf-node') || target?.closest('.wf-port') || target?.closest('.wf-edge')) return
  selected.value = null
  drag.value = { mode: 'pan', startX: event.clientX, startY: event.clientY, panX: pan.value.x, panY: pan.value.y }
  canvasRef.value?.setPointerCapture(event.pointerId)
}

function startNodeDrag(node: FlowNodeModel, event: PointerEvent) {
  if (event.button !== 0) return
  event.stopPropagation()
  snapshot()
  selected.value = { kind: 'node', id: node.id }
  activeTab.value = 'node'
  const point = toWorld(event.clientX, event.clientY)
  drag.value = { mode: 'node', id: node.id, offsetX: point.x - node.x, offsetY: point.y - node.y }
  canvasRef.value?.setPointerCapture(event.pointerId)
}

function startConnect(node: FlowNodeModel, event: PointerEvent) {
  event.stopPropagation()
  selected.value = { kind: 'node', id: node.id }
  const point = toWorld(event.clientX, event.clientY)
  drag.value = { mode: 'connect', sourceId: node.id, x: point.x, y: point.y }
  canvasRef.value?.setPointerCapture(event.pointerId)
}

function onPointerMove(event: PointerEvent) {
  const state = drag.value
  if (!state) return
  if (state.mode === 'pan') {
    pan.value = {
      x: state.panX + (event.clientX - state.startX),
      y: state.panY + (event.clientY - state.startY),
    }
    return
  }
  if (state.mode === 'node') {
    const node = doc.value.nodes.find((item) => item.id === state.id)
    if (!node) return
    const point = toWorld(event.clientX, event.clientY)
    node.x = Math.round(point.x - state.offsetX)
    node.y = Math.round(point.y - state.offsetY)
    return
  }
  const point = toWorld(event.clientX, event.clientY)
  drag.value = { ...state, x: point.x, y: point.y }
}

function onPointerUp(event: PointerEvent) {
  const state = drag.value
  drag.value = null
  if (!state || state.mode !== 'connect') return
  const point = toWorld(event.clientX, event.clientY)
  const target = [...doc.value.nodes].reverse().find((node) => {
    const size = nodeSize(node)
    return point.x >= node.x && point.x <= node.x + size.w && point.y >= node.y && point.y <= node.y + size.h
  })
  if (!target || target.id === state.sourceId) return
  const exists = doc.value.edges.some((edge) => edge.source === state.sourceId && edge.target === target.id)
  if (exists) {
    message.info('这两条节点之间已经有连线了')
    return
  }
  snapshot()
  doc.value.edges.push({
    id: newNodeIdForEdge(doc.value.edges),
    source: state.sourceId,
    target: target.id,
    name: '',
    props: {},
  })
  selected.value = { kind: 'edge', id: doc.value.edges[doc.value.edges.length - 1].id }
  activeTab.value = 'node'
}

function onWheel(event: WheelEvent) {
  const rect = canvasRef.value?.getBoundingClientRect()
  if (!rect) return
  const px = event.clientX - rect.left
  const py = event.clientY - rect.top
  const next = Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale.value * (event.deltaY > 0 ? 0.9 : 1.1)))
  pan.value = {
    x: px - (px - pan.value.x) * (next / scale.value),
    y: py - (py - pan.value.y) * (next / scale.value),
  }
  scale.value = next
}

function zoom(delta: number) {
  const next = Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale.value + delta))
  scale.value = next
}

function resetView() {
  scale.value = 1
  pan.value = { x: 40, y: 40 }
}

function onDrop(event: DragEvent) {
  event.preventDefault()
  const type = event.dataTransfer?.getData('text/plain')
  if (!type) return
  const point = toWorld(event.clientX, event.clientY)
  addNode(type, point.x, point.y)
}

function addNode(type: string, worldX?: number, worldY?: number) {
  const meta = nodeMeta(type)
  const point = worldX !== undefined && worldY !== undefined
    ? { x: worldX, y: worldY }
    : {
        x: (canvasRef.value?.clientWidth ?? 600) / 2 - pan.value.x + 80,
        y: (canvasRef.value?.clientHeight ?? 400) / 2 - pan.value.y + 40,
      }
  snapshot()
  const node: FlowNodeModel = {
    id: newNodeId(doc.value.nodes),
    type,
    name: meta.label,
    x: Math.round(point.x - meta.width / 2),
    y: Math.round(point.y - meta.height / 2),
    props: defaultProps(type),
  }
  doc.value.nodes.push(node)
  selected.value = { kind: 'node', id: node.id }
  activeTab.value = 'node'
}

function defaultProps(type: string): Record<string, unknown> {
  if (type === 'userTask') return { assignee: 'starter', dueInHours: 24 }
  if (type === 'serviceTask') return { action: '' }
  return {}
}

function deleteSelection() {
  const current = selected.value
  if (!current) return
  snapshot()
  if (current.kind === 'node') {
    doc.value.nodes = doc.value.nodes.filter((node) => node.id !== current.id)
    doc.value.edges = doc.value.edges.filter((edge) => edge.source !== current.id && edge.target !== current.id)
  } else {
    doc.value.edges = doc.value.edges.filter((edge) => edge.id !== current.id)
  }
  selected.value = null
}

function selectEdge(edge: FlowEdgeModel, event: MouseEvent) {
  event.stopPropagation()
  selected.value = { kind: 'edge', id: edge.id }
  activeTab.value = 'node'
}

function onKeydown(event: KeyboardEvent) {
  const target = event.target as HTMLElement | null
  if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) return
  if (event.key === 'Delete' || event.key === 'Backspace') {
    event.preventDefault()
    deleteSelection()
  }
  if (event.key === 'Escape') {
    drag.value = null
  }
}

// ============================ 属性编辑 ============================

function updateNodeName(value: string) {
  if (!selectedNode.value) return
  selectedNode.value.name = value
}

function updateProp(key: string, value: unknown) {
  if (!selectedNode.value) return
  selectedNode.value.props[key] = value
}

function propStr(node: FlowNodeModel | null, key: string): string {
  if (!node) return ''
  return String(node.props[key] ?? '')
}

function propNum(node: FlowNodeModel | null, key: string): number {
  if (!node) return 0
  return Number(node.props[key] ?? 0)
}

function assigneeType(node: FlowNodeModel | null): string {
  const value = propStr(node, 'assignee')
  if (!value) return 'starter'
  const index = value.indexOf(':')
  return index > 0 ? value.slice(0, index) : value
}

function assigneeValue(node: FlowNodeModel | null): string {
  const value = propStr(node, 'assignee')
  const index = value.indexOf(':')
  return index > 0 ? value.slice(index + 1) : ''
}

function setAssigneeType(value: unknown) {
  if (!selectedNode.value) return
  const type = value === undefined || value === null ? 'starter' : String(value)
  selectedNode.value.props.assignee =
    type === 'starter' || type === 'all' ? type : `${type}:${assigneeValue(selectedNode.value)}`
}

function setAssigneeValue(value: string) {
  if (!selectedNode.value) return
  const type = assigneeType(selectedNode.value)
  selectedNode.value.props.assignee = type === 'starter' || type === 'all' ? type : `${type}:${value}`
}

function bizAction(node: FlowNodeModel | null, action: string): string {
  const actions = node?.props.bizActions
  if (!actions || typeof actions !== 'object') return ''
  return String((actions as Record<string, unknown>)[action] ?? '')
}

function setBizAction(action: string, value: string) {
  if (!selectedNode.value) return
  const raw = selectedNode.value.props.bizActions
  const map: Record<string, unknown> = raw && typeof raw === 'object' ? { ...(raw as Record<string, unknown>) } : {}
  map[action] = value
  selectedNode.value.props.bizActions = map
}

function updateEdgeName(value: string) {
  if (selectedEdge.value) selectedEdge.value.name = value
}

function updateEdgeCondition(value: string) {
  if (selectedEdge.value) selectedEdge.value.props.condition = value
}

function updateEdgeDefault(value: unknown) {
  if (selectedEdge.value) selectedEdge.value.props.isDefault = Boolean(value)
}

// ============================ 变量与 JSON ============================

function addVariable() {
  snapshot()
  doc.value.variables.push({ key: `var${doc.value.variables.length + 1}`, name: '', type: 'string', required: false })
}

function removeVariable(index: number) {
  snapshot()
  doc.value.variables.splice(index, 1)
}

function updateVariable(index: number, field: keyof FlowVariableModel, value: unknown) {
  const variable = doc.value.variables[index]
  if (!variable) return
  if (field === 'required') {
    variable.required = Boolean(value)
    return
  }
  Object.assign(variable, { [field]: value })
}

function refreshJson() {
  jsonText.value = JSON.stringify(doc.value, null, 2)
}

function applyJson() {
  try {
    const parsed = parseFlow(jsonText.value, doc.value.key, doc.value.name)
    snapshot()
    doc.value = parsed
    message.success('JSON 已应用')
    issues.value = validateFlow(parsed)
  } catch (error) {
    message.error(`JSON 解析失败:${error instanceof Error ? error.message : String(error)}`)
  }
}

// ============================ 校验 / 保存 / 发布 ============================

function runValidate() {
  issues.value = validateFlow(doc.value)
  if (issues.value.length === 0) {
    message.success('校验通过,可以发布')
  } else {
    message.warning(`发现 ${issues.value.length} 个问题`)
  }
}

async function save(silent = false): Promise<boolean> {
  if (!currentId.value) {
    message.warning('请先选择或新建一个流程')
    return false
  }
  saving.value = true
  try {
    const updated = await api.workflow.definitions.save(currentId.value, {
      name: doc.value.name,
      category: definition.value?.category ?? undefined,
      flowJson: JSON.stringify(doc.value, null, 2),
    })
    definition.value = updated
    dirty.value = false
    issues.value = validateFlow(doc.value)
    if (!silent) message.success('草稿已保存')
    return true
  } catch (error) {
    reportError(error)
    return false
  } finally {
    saving.value = false
  }
}

async function publish() {
  if (dirty.value) {
    const saved = await save(true)
    if (!saved) return
  }
  publishing.value = true
  try {
    const updated = await api.workflow.definitions.publish(currentId.value)
    definition.value = updated
    message.success(`已发布 v${updated.publishedVersion}`)
  } catch (error) {
    reportError(error)
  } finally {
    publishing.value = false
  }
}

function autoLayout() {
  snapshot()
  const layers = new Map<string, number>()
  const start = doc.value.nodes.find((node) => node.type === 'start')
  if (start) {
    const queue: Array<{ id: string; layer: number }> = [{ id: start.id, layer: 0 }]
    while (queue.length > 0) {
      const item = queue.shift() as { id: string; layer: number }
      if (layers.has(item.id)) continue
      layers.set(item.id, item.layer)
      doc.value.edges
        .filter((edge) => edge.source === item.id)
        .forEach((edge) => queue.push({ id: edge.target, layer: item.layer + 1 }))
    }
  }
  const maxLayer = Math.max(0, ...Array.from(layers.values()))
  doc.value.nodes.forEach((node) => {
    if (!layers.has(node.id)) layers.set(node.id, maxLayer + 1)
  })
  const counters = new Map<number, number>()
  doc.value.nodes.forEach((node) => {
    const layer = layers.get(node.id) ?? 0
    const index = counters.get(layer) ?? 0
    counters.set(layer, index + 1)
    node.x = 80 + layer * 240
    node.y = 80 + index * 130
  })
}

function exportJson() {
  const blob = new Blob([JSON.stringify(doc.value, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${doc.value.key || 'flow'}.json`
  link.click()
  URL.revokeObjectURL(url)
}

function pickFile() {
  fileInput.value?.click()
}

async function importFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    const text = await file.text()
    const parsed = parseFlow(text, doc.value.key, doc.value.name)
    snapshot()
    doc.value = parsed
    message.success('已导入流程 JSON')
  } catch (error) {
    message.error(`导入失败:${error instanceof Error ? error.message : String(error)}`)
  } finally {
    input.value = ''
  }
}

onMounted(() => {
  void loadOptions()
  void load(currentId.value)
  window.addEventListener('keydown', onKeydown)
})

onUnmounted(() => {
  window.removeEventListener('keydown', onKeydown)
})

watch(activeTab, (tab) => {
  if (tab === 'json') refreshJson()
})
</script>

<template>
  <Result
    v-if="closed"
    status="warning"
    title="该模块已关闭"
    :sub-title="closedMessage || '请求的模块未安装或已下线,请联系管理员'"
  />

  <div v-else class="wf-designer">
    <header class="wf-designer__toolbar">
      <Space :size="8" wrap>
        <Select
          :value="currentId"
          style="width: 220px"
          placeholder="选择流程"
          :options="options.map((item) => ({ value: item.id, label: `${item.name} (${item.key})` }))"
          @update:value="switchDefinition"
        />
        <Tag v-if="definition" :color="definition.status === 1 ? 'success' : 'default'">
          {{ definition.status === 1 ? `已发布 v${definition.publishedVersion}` : '草稿' }}
        </Tag>
        <span v-if="dirty" class="wf-designer__dirty">未保存</span>
      </Space>

      <Space :size="8" wrap>
        <Button size="small" :disabled="undoStack.length === 0" @click="undo">撤销</Button>
        <Button size="small" :disabled="redoStack.length === 0" @click="redo">重做</Button>
        <Button size="small" @click="zoom(0.1)">放大</Button>
        <Button size="small" @click="zoom(-0.1)">缩小</Button>
        <Button size="small" @click="resetView">100%</Button>
        <Button size="small" @click="autoLayout">整理布局</Button>
        <Button size="small" @click="exportJson">导出</Button>
        <Button size="small" @click="pickFile">导入</Button>
        <Button size="small" @click="runValidate">校验</Button>
        <Button type="primary" size="small" :loading="saving" @click="save()">保存草稿</Button>
        <Button type="primary" size="small" :loading="publishing" @click="publish">发布</Button>
      </Space>
    </header>

    <div class="wf-designer__body">
      <aside class="wf-designer__palette">
        <div class="wf-designer__palette-title">节点</div>
        <button
          v-for="item in PALETTE"
          :key="item.type"
          class="wf-palette-item"
          draggable="true"
          type="button"
          @dragstart="(event) => event.dataTransfer?.setData('text/plain', item.type)"
          @click="addNode(item.type)"
        >
          <span class="wf-palette-item__dot" :style="{ background: NODE_META[item.type].color }" />
          <span class="wf-palette-item__text">
            <strong>{{ item.label }}</strong>
            <small>{{ item.hint }}</small>
          </span>
        </button>
        <div class="wf-designer__palette-tip">
          拖到画布,或直接点击添加。<br />
          从节点右侧圆点拖出即可连线。
        </div>
      </aside>

      <main
        ref="canvasRef"
        class="wf-designer__canvas"
        @pointerdown="startPan"
        @pointermove="onPointerMove"
        @pointerup="onPointerUp"
        @wheel.prevent="onWheel"
        @dragover.prevent
        @drop="onDrop"
      >
        <div class="wf-stage" :style="stageStyle">
          <svg class="wf-stage__edges" :width="STAGE_WIDTH" :height="STAGE_HEIGHT">
            <defs>
              <marker id="wf-d-arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto">
                <path d="M0,0 L8,4 L0,8 z" fill="var(--shi-text-muted)" />
              </marker>
            </defs>
            <g v-for="edge in doc.edges" :key="edge.id">
              <path
                :d="edgePath(edge)"
                class="wf-edge"
                :class="{ 'is-selected': selected?.kind === 'edge' && selected.id === edge.id }"
                marker-end="url(#wf-d-arrow)"
                @pointerdown="selectEdge(edge, $event)"
              />
              <text
                v-if="edge.name"
                :x="(doc.nodes.find((node) => node.id === edge.source)?.x ?? 0) + 190"
                :y="(doc.nodes.find((node) => node.id === edge.source)?.y ?? 0) + 18"
                class="wf-edge__label"
              >
                {{ edge.name }}
              </text>
            </g>
            <path v-if="connectPreview" :d="connectPreview" class="wf-edge is-preview" />
          </svg>

          <div
            v-for="node in doc.nodes"
            :key="node.id"
            class="wf-node"
            :class="[
              `shape-${nodeMeta(node.type).shape}`,
              { 'is-selected': selected?.kind === 'node' && selected.id === node.id },
            ]"
            :style="{
              left: `${node.x}px`,
              top: `${node.y}px`,
              width: `${nodeSize(node).w}px`,
              height: `${nodeSize(node).h}px`,
              '--node-color': nodeMeta(node.type).color,
            }"
            @pointerdown="startNodeDrag(node, $event)"
          >
            <span class="wf-node__icon">{{ nodeMeta(node.type).icon }}</span>
            <span class="wf-node__name">{{ node.name }}</span>
            <span
              v-if="node.type !== 'end'"
              class="wf-port"
              title="拖出连线"
              @pointerdown="startConnect(node, $event)"
            />
          </div>
        </div>

        <div v-if="!doc.nodes.length" class="wf-designer__empty">
          <Empty description="从左侧拖入开始节点" />
        </div>

        <div v-if="previewIssues.length" class="wf-designer__issues">
          <Alert type="warning" show-icon :message="`校验发现 ${previewIssues.length} 个问题`">
            <template #description>
              <ul>
                <li v-for="(issue, index) in previewIssues.slice(0, 6)" :key="index">{{ issue }}</li>
                <li v-if="previewIssues.length > 6">…还有 {{ previewIssues.length - 6 }} 条</li>
              </ul>
            </template>
          </Alert>
        </div>
      </main>

      <aside class="wf-designer__panel">
        <div class="wf-designer__tabs">
          <button type="button" :class="{ 'is-active': activeTab === 'node' }" @click="activeTab = 'node'">属性</button>
          <button type="button" :class="{ 'is-active': activeTab === 'vars' }" @click="activeTab = 'vars'">变量</button>
          <button type="button" :class="{ 'is-active': activeTab === 'json' }" @click="activeTab = 'json'">JSON</button>
        </div>

        <div v-if="activeTab === 'node'" class="wf-designer__panel-body">
          <template v-if="selectedNode">
            <label class="wf-field">
              <span>节点名称</span>
              <Input :value="selectedNode.name" :maxlength="64" @update:value="updateNodeName" />
            </label>
            <label class="wf-field">
              <span>类型</span>
              <div><Tag :color="nodeMeta(selectedNode.type).color">{{ typeLabel(selectedNode.type) }}</Tag></div>
            </label>

            <template v-if="selectedNode.type === 'userTask'">
              <label class="wf-field">
                <span>办理人类型</span>
                <Select
                  :value="assigneeType(selectedNode)"
                  :options="[
                    { value: 'starter', label: '发起人' },
                    { value: 'all', label: '所有人(候选人池)' },
                    { value: 'user', label: '指定用户' },
                    { value: 'role', label: '角色' },
                    { value: 'dept', label: '部门' },
                    { value: 'expression', label: '表达式(SpEL)' },
                  ]"
                  @update:value="setAssigneeType"
                />
              </label>
              <label
                v-if="['user', 'role', 'dept', 'expression'].includes(assigneeType(selectedNode))"
                class="wf-field"
              >
                <span>办理人值</span>
                <Input
                  :value="assigneeValue(selectedNode)"
                  placeholder="user:1001 / role:manager / 表达式"
                  @update:value="setAssigneeValue"
                />
              </label>
              <label class="wf-field">
                <span>表单标识 formKey</span>
                <Input :value="propStr(selectedNode, 'formKey')" placeholder="业务页面据此渲染表单" @update:value="(value) => updateProp('formKey', value)" />
              </label>
              <label class="wf-field">
                <span>超时(小时)</span>
                <InputNumber :value="propNum(selectedNode, 'dueInHours')" :min="0" :max="720" style="width: 100%" @update:value="(value) => updateProp('dueInHours', value)" />
              </label>
              <label class="wf-field">
                <span>业务回调 onEnter(onComplete / onReject 同理)</span>
                <Input
                  :value="bizAction(selectedNode, 'onEnter')"
                  placeholder="bean#method"
                  @update:value="(value) => setBizAction('onEnter', value)"
                />
              </label>
              <label class="wf-field">
                <span>业务回调 onComplete</span>
                <Input
                  :value="bizAction(selectedNode, 'onComplete')"
                  placeholder="bean#method"
                  @update:value="(value) => setBizAction('onComplete', value)"
                />
              </label>
              <label class="wf-field">
                <span>业务回调 onReject</span>
                <Input
                  :value="bizAction(selectedNode, 'onReject')"
                  placeholder="bean#method"
                  @update:value="(value) => setBizAction('onReject', value)"
                />
              </label>
            </template>

            <template v-else-if="selectedNode.type === 'serviceTask'">
              <label class="wf-field">
                <span>执行方法 action</span>
                <Input
                  :value="propStr(selectedNode, 'action')"
                  placeholder="bean#method,例如 leaveBizHandler#archive"
                  @update:value="(value) => updateProp('action', value)"
                />
              </label>
            </template>

            <template v-else-if="selectedNode.type === 'end'">
              <label class="wf-field">
                <span>结束时回调 onEnter</span>
                <Input
                  :value="bizAction(selectedNode, 'onEnter')"
                  placeholder="bean#method,例如 leaveBizHandler#handle"
                  @update:value="(value) => setBizAction('onEnter', value)"
                />
              </label>
            </template>

            <Button danger size="small" block @click="deleteSelection">删除节点</Button>
          </template>

          <template v-else-if="selectedEdge">
            <label class="wf-field">
              <span>连线名称</span>
              <Input :value="selectedEdge.name" :maxlength="64" placeholder="例如 金额 > 1000" @update:value="updateEdgeName" />
            </label>
            <label class="wf-field">
              <span>条件表达式(排他网关)</span>
              <Input
                :value="String(selectedEdge.props.condition ?? '')"
                placeholder="vars.amount > 1000"
                @update:value="updateEdgeCondition"
              />
            </label>
            <label class="wf-field wf-field--inline">
              <span>默认分支</span>
              <Switch :checked="edgeIsDefault(selectedEdge)" @update:checked="updateEdgeDefault" />
            </label>
            <Button danger size="small" block @click="deleteSelection">删除连线</Button>
          </template>

          <Empty v-else description="选中一个节点或连线" />

          <div class="wf-designer__process">
            <div class="wf-designer__palette-title">流程信息</div>
            <label class="wf-field">
              <span>流程名称</span>
              <Input v-model:value="doc.name" :maxlength="128" />
            </label>
            <label class="wf-field">
              <span>描述</span>
              <Input v-model:value="doc.description" :maxlength="255" />
            </label>
          </div>
        </div>

        <div v-else-if="activeTab === 'vars'" class="wf-designer__panel-body">
          <p class="wf-designer__hint">变量是给发起表单与条件表达式用的说明书,引擎按名字读写。</p>
          <div v-for="(variable, index) in doc.variables" :key="index" class="wf-var">
            <Input :value="variable.key" placeholder="key" @update:value="(value) => updateVariable(index, 'key', value)" />
            <Input :value="variable.name" placeholder="名称" @update:value="(value) => updateVariable(index, 'name', value)" />
            <Select
              :value="variable.type"
              :options="[
                { value: 'string', label: '文本' },
                { value: 'number', label: '数字' },
                { value: 'boolean', label: '布尔' },
                { value: 'date', label: '日期' },
                { value: 'object', label: '对象' },
              ]"
              style="width: 90px"
              @update:value="(value) => updateVariable(index, 'type', value)"
            />
            <label class="wf-var__required">
              <Switch :checked="variable.required" size="small" @update:checked="(value) => updateVariable(index, 'required', value)" />
              必填
            </label>
            <a class="wf-danger" @click="removeVariable(index)">删除</a>
          </div>
          <Button size="small" block @click="addVariable">新增变量</Button>
        </div>

        <div v-else class="wf-designer__panel-body">
          <p class="wf-designer__hint">这里就是落库的契约。可以整段复制给别的项目,或粘一份别人的流程进来。</p>
          <Input.TextArea v-model:value="jsonText" :rows="22" class="wf-json" />
          <Space :size="8">
            <Button size="small" @click="refreshJson">重新读取</Button>
            <Button size="small" type="primary" @click="applyJson">应用 JSON</Button>
          </Space>
        </div>
      </aside>
    </div>

    <input ref="fileInput" type="file" accept="application/json" class="wf-hidden-input" @change="importFile" />
  </div>
</template>

<style scoped>
.wf-designer {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 148px);
  min-height: 520px;
  border: 1px solid var(--shi-border);
  border-radius: 8px;
  overflow: hidden;
  background: var(--shi-surface);
}

.wf-designer__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 8px 12px;
  border-bottom: 1px solid var(--shi-border);
  background: var(--shi-surface-2);
}

.wf-designer__dirty {
  font-size: 12px;
  color: #fa8c16;
}

.wf-designer__body {
  flex: 1;
  display: flex;
  min-height: 0;
}

.wf-designer__palette {
  width: 190px;
  padding: 12px;
  border-right: 1px solid var(--shi-border);
  background: var(--shi-surface-2);
  overflow: auto;
}

.wf-designer__palette-title {
  font-size: 12px;
  color: var(--shi-text-muted);
  margin-bottom: 8px;
}

.wf-palette-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  margin-bottom: 6px;
  padding: 7px 8px;
  border: 1px solid var(--shi-border);
  border-radius: 7px;
  background: var(--shi-surface);
  cursor: grab;
  text-align: left;
  font: inherit;
  color: var(--shi-text);
}

.wf-palette-item:hover {
  border-color: var(--shi-primary);
  background: var(--shi-tint);
}

.wf-palette-item__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}

.wf-palette-item__text {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.wf-palette-item__text small {
  font-size: 11px;
  color: var(--shi-text-muted);
}

.wf-designer__palette-tip {
  margin-top: 10px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--shi-text-muted);
}

.wf-designer__canvas {
  position: relative;
  flex: 1;
  overflow: hidden;
  background-color: var(--shi-content-bg);
  background-image: radial-gradient(circle, var(--shi-divider-strong) 1px, transparent 1px);
  background-size: 16px 16px;
  touch-action: none;
  cursor: grab;
}

.wf-stage {
  position: absolute;
  will-change: transform;
}

.wf-stage__edges {
  position: absolute;
  inset: 0;
  overflow: visible;
}

.wf-edge {
  fill: none;
  stroke: var(--shi-text-muted);
  stroke-width: 1.5;
  cursor: pointer;
  pointer-events: stroke;
}

.wf-edge:hover {
  stroke: var(--shi-primary);
}

.wf-edge.is-selected {
  stroke: var(--shi-primary);
  stroke-width: 2;
}

.wf-edge.is-preview {
  stroke-dasharray: 6 4;
  stroke: var(--shi-primary);
  pointer-events: none;
}

.wf-edge__label {
  font-size: 11px;
  fill: var(--shi-text-muted);
}

.wf-node {
  position: absolute;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 12px;
  box-sizing: border-box;
  border: 1px solid var(--shi-border);
  background: var(--shi-surface);
  color: var(--shi-text);
  box-shadow: var(--shi-shadow-sm);
  cursor: move;
  user-select: none;
  font-size: 13px;
}

.shape-rect {
  border-radius: 8px;
  border-left: 3px solid var(--node-color);
}

.shape-pill {
  border-radius: 22px;
  background: color-mix(in srgb, var(--node-color) 12%, var(--shi-surface));
  border-color: color-mix(in srgb, var(--node-color) 40%, var(--shi-border));
  justify-content: center;
}

.shape-diamond {
  border-radius: 6px;
  transform: rotate(45deg);
  padding: 0;
  justify-content: center;
}

.shape-diamond .wf-node__name {
  transform: rotate(-45deg);
  font-size: 11px;
  text-align: center;
}

.shape-diamond .wf-node__icon {
  display: none;
}

.shape-diamond .wf-port {
  transform: rotate(-45deg);
}

.wf-node.is-selected {
  border-color: var(--shi-primary);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--shi-primary) 20%, transparent);
  z-index: 2;
}

.wf-node__icon {
  color: var(--node-color);
  font-weight: 600;
  flex: none;
}

.wf-node__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wf-port {
  position: absolute;
  right: -7px;
  top: 50%;
  width: 12px;
  height: 12px;
  margin-top: -6px;
  border-radius: 50%;
  border: 2px solid var(--shi-surface);
  background: var(--shi-primary);
  cursor: crosshair;
}

.wf-port:hover {
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--shi-primary) 25%, transparent);
}

.wf-designer__empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.wf-designer__issues {
  position: absolute;
  left: 12px;
  bottom: 12px;
  max-width: 420px;
  max-height: 160px;
  overflow: auto;
  font-size: 12px;
}

.wf-designer__panel {
  width: 300px;
  border-left: 1px solid var(--shi-border);
  background: var(--shi-surface);
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.wf-designer__tabs {
  display: flex;
  border-bottom: 1px solid var(--shi-border);
}

.wf-designer__tabs button {
  flex: 1;
  padding: 9px 0;
  border: 0;
  background: transparent;
  cursor: pointer;
  color: var(--shi-text-secondary);
  font: inherit;
  font-size: 13px;
}

.wf-designer__tabs button.is-active {
  color: var(--shi-primary);
  box-shadow: inset 0 -2px 0 var(--shi-primary);
  font-weight: 600;
}

.wf-designer__panel-body {
  padding: 12px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.wf-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--shi-text-secondary);
}

.wf-field--inline {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
}

.wf-designer__process {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--shi-divider-strong);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.wf-var {
  display: grid;
  grid-template-columns: 1fr 1fr auto auto auto;
  gap: 6px;
  align-items: center;
}

.wf-var__required {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--shi-text-muted);
  white-space: nowrap;
}

.wf-designer__hint {
  font-size: 12px;
  color: var(--shi-text-muted);
  margin: 0 0 4px;
  line-height: 1.6;
}

.wf-json {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}

.wf-danger {
  color: #ff4d4f;
}

.wf-hidden-input {
  display: none;
}
</style>
